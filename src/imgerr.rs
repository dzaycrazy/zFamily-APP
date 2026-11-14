//! Lý do cụ thể khi không xem được ảnh — hiện thẳng cho người dùng (trong ô ảnh và trong khung xem lớn).

use crate::apierr::ApiErr;
use crate::fmt;

/// Giới hạn tải ảnh để xem: 1 GB
pub const MAX_BYTES: u64 = 1024 * 1024 * 1024;
/// Giới hạn độ phân giải giải mã được trên điện thoại (ảnh RGB 80 MP ≈ 240 MB RAM)
pub const MAX_PIXELS: u64 = 80_000_000;

#[derive(Debug, Clone)]
pub enum ImgErr {
    TooBig(u64),
    TooManyPixels(u32, u32),
    /// Tên định dạng (rỗng = không nhận ra)
    Unsupported(String),
    /// Máy chủ trả về thứ không phải ảnh (trang HTML báo lỗi…)
    NotImage,
    Corrupt,
    NoMemory,
    Gone,
    Forbidden,
    Net,
    Disk,
    Server(u16),
    /// Máy chủ tự giải thích lý do (vd. "Server chưa cài 'heic-convert' nên chưa mở được ảnh HEIC")
    Msg(String),
    Auth,
    Cancelled,
}

impl From<ApiErr> for ImgErr {
    fn from(e: ApiErr) -> Self {
        match e {
            ApiErr::Net(_) => ImgErr::Net,
            ApiErr::Unauthorized => ImgErr::Auth,
            ApiErr::Server(404, _) | ApiErr::Server(410, _) => ImgErr::Gone,
            ApiErr::Server(403, _) => ImgErr::Forbidden,
            // 415/422/503 kèm thông điệp riêng của máy chủ (không phải câu chung chung do app tự điền) → hiện nguyên văn
            ApiErr::Server(c, m) if matches!(c, 415 | 422 | 503) && m != "Không tải được tệp" => ImgErr::Msg(m),
            ApiErr::Server(c, _) => ImgErr::Server(c),
            ApiErr::TooBig(n) => ImgErr::TooBig(n),
            ApiErr::Disk(_) => ImgErr::Disk,
            ApiErr::Cancelled => ImgErr::Cancelled,
        }
    }
}

impl ImgErr {
    pub fn reason(&self) -> String {
        match self {
            ImgErr::TooBig(n) => format!(
                "Ảnh nặng {} — vượt giới hạn xem {} của app",
                fmt::bytes(*n),
                fmt::bytes(MAX_BYTES)
            ),
            ImgErr::TooManyPixels(w, h) => format!(
                "Độ phân giải quá cao ({}×{} px ≈ {} MP) — vượt khả năng giải mã trên điện thoại (tối đa {} MP). Máy chủ cài 'sharp' sẽ tự thu nhỏ ảnh này",
                w,
                h,
                (*w as u64 * *h as u64 + 999_999) / 1_000_000,
                MAX_PIXELS / 1_000_000
            ),
            ImgErr::Unsupported(n) if n.is_empty() => "Định dạng ảnh không nhận ra hoặc chưa được hỗ trợ".into(),
            ImgErr::Unsupported(n) => format!("Định dạng {} chưa được app hỗ trợ (app mở được JPEG, PNG, WebP, GIF, TIFF; HEIC/AVIF do máy chủ chuyển đổi — cần 'sharp' + 'heic-convert' trên máy chủ)", n),
            ImgErr::NotImage => "Máy chủ không trả về ảnh hợp lệ".into(),
            ImgErr::Corrupt => "Tệp ảnh bị hỏng hoặc tải chưa đủ".into(),
            ImgErr::NoMemory => "Không đủ bộ nhớ để mở ảnh này — thử đóng bớt ứng dụng khác".into(),
            ImgErr::Gone => "Ảnh đã bị xoá khỏi máy chủ".into(),
            ImgErr::Forbidden => "Bạn không có quyền xem ảnh này".into(),
            ImgErr::Net => "Mất kết nối khi tải ảnh — chạm để thử lại".into(),
            ImgErr::Disk => "Không ghi được tệp tạm trên máy (hết dung lượng?)".into(),
            ImgErr::Server(c) => format!("Máy chủ báo lỗi {} khi tải ảnh", c),
            ImgErr::Msg(m) => m.clone(),
            ImgErr::Auth => "Phiên đăng nhập đã hết hạn".into(),
            ImgErr::Cancelled => String::new(),
        }
    }

    /// Chữ trong ô ảnh của bong bóng chat. Rỗng = không báo lỗi, chỉ hiện "chạm để xem"
    /// (ảnh quá nặng để TỰ tải xem trước — vẫn xem được khi chạm).
    pub fn tile_note(&self) -> String {
        match self {
            ImgErr::TooBig(_) | ImgErr::Cancelled => String::new(),
            e => e.reason(),
        }
    }
}

pub enum Kind {
    Html,
    Other(&'static str),
}

/// Nhận diện sơ bộ từ vài byte đầu — chỉ để đặt TÊN cho lỗi, không quyết định có giải mã hay không
pub fn sniff(h: &[u8]) -> Option<Kind> {
    let trimmed: Vec<u8> = h.iter().copied().skip_while(|b| b.is_ascii_whitespace()).take(16).collect();
    let low: Vec<u8> = trimmed.iter().map(|b| b.to_ascii_lowercase()).collect();
    if low.starts_with(b"<!doctype html") || low.starts_with(b"<html") || low.starts_with(b"<head") || low.starts_with(b"<body") {
        return Some(Kind::Html);
    }
    if low.starts_with(b"<svg") || low.starts_with(b"<?xml") {
        return Some(Kind::Other("SVG"));
    }
    if h.len() >= 12 && &h[4..8] == b"ftyp" {
        return Some(Kind::Other(match &h[8..12] {
            b"avif" | b"avis" => "AVIF",
            b"heic" | b"heix" | b"hevc" | b"hevx" | b"heim" | b"heis" | b"mif1" | b"msf1" => "HEIC/HEIF",
            _ => "video/HEIF",
        }));
    }
    if h.starts_with(b"II*\0") || h.starts_with(b"MM\0*") {
        return Some(Kind::Other("TIFF"));
    }
    if h.starts_with(b"%PDF") {
        return Some(Kind::Other("PDF"));
    }
    if h.starts_with(b"BM") && h.len() >= 14 {
        return Some(Kind::Other("BMP"));
    }
    None
}
