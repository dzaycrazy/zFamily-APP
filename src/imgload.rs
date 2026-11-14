//! Giải mã ảnh từ `Blob` (RAM hoặc tệp tạm trên đĩa) thành bộ đệm điểm ảnh cho Slint.
//! Thứ tự an toàn: (1) nhận diện định dạng → (2) chỉ đọc phần đầu để biết kích thước → (3) từ chối nếu quá nhiều điểm ảnh
//! → (4) giải mã có giới hạn bộ nhớ, bọc catch_unwind → (5) thu nhỏ ngay về `side` px. Mọi lỗi trả về `ImgErr` có lý do rõ ràng.

use crate::blob::{Blob, ReadSeek};
use crate::imgerr::{sniff, ImgErr, Kind, MAX_PIXELS};
use image::{ImageError, ImageReader, Limits};
use slint::{Rgba8Pixel, SharedPixelBuffer};

/// Trần bộ nhớ cho riêng bước giải mã (ảnh 80 MP RGB ≈ 240 MB, chừa dư cho định dạng 16-bit/alpha)
const MAX_ALLOC: u64 = 700 * 1024 * 1024;

fn open_reader<'a>(b: &'a Blob) -> Result<ImageReader<Box<dyn ReadSeek + 'a>>, ImgErr> {
    let r = b.open().map_err(|_| ImgErr::Disk)?;
    ImageReader::new(r).with_guessed_format().map_err(|_| ImgErr::Corrupt)
}

fn map_err(e: ImageError, name: &str) -> ImgErr {
    match e {
        ImageError::Limits(_) => ImgErr::NoMemory,
        ImageError::Unsupported(_) => ImgErr::Unsupported(name.to_string()),
        ImageError::IoError(io) if io.kind() == std::io::ErrorKind::UnexpectedEof => ImgErr::Corrupt,
        ImageError::IoError(_) => ImgErr::Disk,
        _ => ImgErr::Corrupt,
    }
}

fn decode_inner(b: &Blob, side: u32) -> Result<SharedPixelBuffer<Rgba8Pixel>, ImgErr> {
    let kind = sniff(&b.head());
    if let Some(Kind::Html) = kind {
        return Err(ImgErr::NotImage);
    }
    let sniffed = match kind {
        Some(Kind::Other(n)) => n.to_string(),
        _ => String::new(),
    };

    let rd = open_reader(b)?;
    let name = match rd.format() {
        Some(f) if sniffed.is_empty() => format!("{:?}", f).to_uppercase(),
        _ => sniffed.clone(),
    };
    if rd.format().is_none() {
        return Err(ImgErr::Unsupported(sniffed));
    }

    // (2) chỉ đọc phần đầu tệp để lấy kích thước — chưa tốn RAM
    let (w, h) = rd.into_dimensions().map_err(|e| map_err(e, &name))?;
    // (3)
    if (w as u64) * (h as u64) > MAX_PIXELS {
        return Err(ImgErr::TooManyPixels(w, h));
    }

    // (4)
    let mut rd = open_reader(b)?;
    let mut lim = Limits::default();
    lim.max_alloc = Some(MAX_ALLOC);
    rd.limits(lim);
    let im = rd.decode().map_err(|e| map_err(e, &name))?;

    // (5)
    let small = im.thumbnail(side, side).to_rgba8();
    drop(im);
    let (tw, th) = small.dimensions();
    Ok(SharedPixelBuffer::<Rgba8Pixel>::clone_from_slice(small.as_raw(), tw, th))
}

/// Giải mã + thu nhỏ về tối đa `side`×`side` px. Bộ giải mã bị panic (tệp hỏng) → báo "ảnh hỏng" thay vì sập app.
pub fn decode_blob(b: &Blob, side: u32) -> Result<SharedPixelBuffer<Rgba8Pixel>, ImgErr> {
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| decode_inner(b, side))) {
        Ok(r) => r,
        Err(_) => Err(ImgErr::Corrupt),
    }
}
