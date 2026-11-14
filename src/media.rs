//! Chuẩn bị tệp người dùng chọn trước khi tải lên: nhận diện định dạng bằng byte đầu (không tin đuôi tệp / Content-Type)
//! và dựng ảnh xem trước. KHÔNG nén, KHÔNG thu nhỏ, KHÔNG kiểm dung lượng: việc đó do MÁY CHỦ lo (từ server v49.90,
//! `Server/Story/story-prep.js`: xoay EXIF → ≤ 1080 px (Story) / 1280 px (Feed) → JPEG, HEIC/AVIF/TIFF → JPEG; quá giới hạn thì máy chủ
//! trả thông điệp và app hiện nguyên văn). App chỉ gửi tệp gốc.

use image::{DynamicImage, ImageDecoder, ImageReader, Limits};
use slint::{Rgba8Pixel, SharedPixelBuffer};
use std::io::Read;
use std::path::{Path, PathBuf};

const PREVIEW_SIDE: u32 = 720;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Sniffed {
    Jpeg,
    Png,
    Gif,
    Webp,
    Heic,
    Avif,
    Tiff,
    Mp4,
    Mov,
    Webm,
}

impl Sniffed {
    pub fn mime(self) -> &'static str {
        match self {
            Sniffed::Jpeg => "image/jpeg",
            Sniffed::Png => "image/png",
            Sniffed::Gif => "image/gif",
            Sniffed::Webp => "image/webp",
            Sniffed::Heic => "image/heic",
            Sniffed::Avif => "image/avif",
            Sniffed::Tiff => "image/tiff",
            Sniffed::Mp4 => "video/mp4",
            Sniffed::Mov => "video/quicktime",
            Sniffed::Webm => "video/webm",
        }
    }
    pub fn is_video(self) -> bool {
        matches!(self, Sniffed::Mp4 | Sniffed::Mov | Sniffed::Webm)
    }
}

pub fn sniff(h: &[u8]) -> Option<Sniffed> {
    if h.len() < 12 {
        return None;
    }
    if h[0] == 0xFF && h[1] == 0xD8 && h[2] == 0xFF {
        return Some(Sniffed::Jpeg);
    }
    if h.starts_with(&[0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) {
        return Some(Sniffed::Png);
    }
    if h.starts_with(b"GIF87a") || h.starts_with(b"GIF89a") {
        return Some(Sniffed::Gif);
    }
    if &h[0..4] == b"RIFF" && &h[8..12] == b"WEBP" {
        return Some(Sniffed::Webp);
    }
    if h.starts_with(&[0x49, 0x49, 0x2A, 0x00]) || h.starts_with(&[0x4D, 0x4D, 0x00, 0x2A]) {
        return Some(Sniffed::Tiff);
    }
    if &h[4..8] == b"ftyp" {
        return Some(match &h[8..12] {
            b"qt  " => Sniffed::Mov,
            b"heic" | b"heix" | b"hevc" | b"hevx" | b"mif1" | b"msf1" | b"heim" | b"heis" => Sniffed::Heic,
            b"avif" | b"avis" => Sniffed::Avif,
            _ => Sniffed::Mp4,
        });
    }
    if h.starts_with(&[0x1A, 0x45, 0xDF, 0xA3]) {
        return Some(Sniffed::Webm);
    }
    None
}

pub fn head_of(path: &Path) -> Vec<u8> {
    let mut v = vec![0u8; 64];
    let n = std::fs::File::open(path).and_then(|mut f| f.read(&mut v)).unwrap_or(0);
    v.truncate(n);
    v
}

/// Tệp đã nhận diện, sẵn sàng tải lên NGUYÊN BẢN
#[derive(Clone)]
pub struct Prep {
    /// "image" | "gif" | "video"
    pub kind: &'static str,
    pub path: PathBuf,
    pub len: u64,
    /// Xem trước (ảnh / khung đầu GIF). Video, HEIC/AVIF, ảnh quá lớn không dựng được → None (vẫn đăng được, máy chủ xử lý)
    pub preview: Option<SharedPixelBuffer<Rgba8Pixel>>,
}

pub fn load(path: &Path) -> Result<DynamicImage, String> {
    let mut rd = ImageReader::open(path).map_err(|_| "Không mở được tệp ảnh".to_string())?;
    rd = rd.with_guessed_format().map_err(|_| "Không đọc được ảnh".to_string())?;
    let mut lim = Limits::default();
    lim.max_alloc = Some(700 * 1024 * 1024);
    rd.limits(lim);
    let mut dec = rd.into_decoder().map_err(|_| "Ảnh hỏng hoặc định dạng chưa hỗ trợ".to_string())?;
    let orient = dec.orientation().ok();
    let mut img = DynamicImage::from_decoder(dec).map_err(|_| "Ảnh quá lớn hoặc bị hỏng".to_string())?;
    if let Some(o) = orient {
        img.apply_orientation(o);
    }
    Ok(img)
}

fn to_preview(img: &DynamicImage) -> SharedPixelBuffer<Rgba8Pixel> {
    let t = img.thumbnail(PREVIEW_SIDE, PREVIEW_SIDE).to_rgba8();
    SharedPixelBuffer::<Rgba8Pixel>::clone_from_slice(t.as_raw(), t.width(), t.height())
}

/// Nhận diện tệp + dựng ảnh xem trước. Lỗi trả thông điệp tiếng Việt hiện thẳng cho người dùng.
/// Dùng chung cho đăng Story và đăng bài Feed.
pub fn prepare_media(path: &Path) -> Result<Prep, String> {
    let len = std::fs::metadata(path).map(|m| m.len()).map_err(|_| "Không đọc được tệp".to_string())?;
    if len == 0 {
        return Err("Tệp rỗng hoặc không đọc được".into());
    }
    let s = sniff(&head_of(path)).ok_or("Chỉ hỗ trợ ảnh (JPG, PNG, WEBP, HEIC…), GIF hoặc video (MP4, MOV, WEBM)")?;
    let kind = if s.is_video() {
        "video"
    } else if s == Sniffed::Gif {
        "gif"
    } else {
        "image"
    };
    let preview = if s.is_video() || matches!(s, Sniffed::Heic | Sniffed::Avif) {
        None
    } else {
        load(path).ok().map(|img| to_preview(&img))
    };
    Ok(Prep { kind, path: path.to_path_buf(), len, preview })
}

/// Loại đính kèm chat + mime theo byte đầu tệp: ("img" | "video" | "file", mime)
pub fn chat_kind(path: &Path, name: &str) -> (&'static str, String) {
    if let Some(s) = sniff(&head_of(path)) {
        return (if s.is_video() { "video" } else { "img" }, s.mime().to_string());
    }
    let ext = name.rsplit('.').next().unwrap_or("").to_ascii_lowercase();
    let mime = match ext.as_str() {
        "pdf" => "application/pdf",
        "zip" => "application/zip",
        "txt" | "log" => "text/plain",
        "json" => "application/json",
        "mp3" => "audio/mpeg",
        "m4a" => "audio/mp4",
        "wav" => "audio/wav",
        "apk" => "application/vnd.android.package-archive",
        "doc" => "application/msword",
        "docx" => "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" => "application/vnd.ms-excel",
        "xlsx" => "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        _ => "application/octet-stream",
    };
    ("file", mime.to_string())
}
