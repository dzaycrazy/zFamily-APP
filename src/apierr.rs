//! Lỗi của lớp mạng — tách riêng khỏi api.rs để các module khác (blob, imgerr) dùng được mà không kéo theo ureq.

#[derive(Debug, Clone)]
pub enum ApiErr {
    /// Mất mạng / TLS lỗi / hết thời gian chờ / tải đứt giữa chừng
    Net(String),
    /// 401 — phiên hết hạn hoặc chưa đăng nhập
    Unauthorized,
    /// Máy chủ trả lỗi kèm thông điệp
    Server(u16, String),
    /// Tệp lớn hơn giới hạn cho phép (số byte máy chủ khai báo hoặc đã nhận được)
    TooBig(u64),
    /// Không ghi được tệp tạm (hết dung lượng, mất quyền…)
    Disk(String),
    /// Người dùng đã đóng/huỷ giữa chừng — không phải lỗi, không cần báo
    Cancelled,
}

impl ApiErr {
    pub fn text(&self) -> String {
        match self {
            ApiErr::Net(_) => "Không kết nối được máy chủ".into(),
            ApiErr::Unauthorized => "Phiên đăng nhập đã hết hạn".into(),
            ApiErr::Server(_, m) => m.clone(),
            ApiErr::TooBig(n) => format!("Tệp quá lớn ({})", crate::fmt::bytes(*n)),
            ApiErr::Disk(_) => "Không ghi được tệp tạm trên máy (hết dung lượng?)".into(),
            ApiErr::Cancelled => "Đã huỷ".into(),
        }
    }
}
