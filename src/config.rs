//! Cấu hình duy nhất của app. Đổi máy chủ → sửa BASE_URL (BẮT BUỘC https://).

/// Địa chỉ máy chủ. api.rs từ chối chạy nếu không bắt đầu bằng "https://".
pub const BASE_URL: &str = "https://linecess.dzaycrazy.dpdns.org";

/// Khoá "chế độ app" gửi trong header X-ZF-App để máy chủ bỏ qua Turnstile
/// (app native không vẽ được ô Cloudflare). Phải TRÙNG biến môi trường ZF_APP_KEY ở máy chủ.
/// Để rỗng = không gửi (dùng khi máy chủ tắt Turnstile). Xem server-patch/README.md.
/// CI ghi đè lúc build bằng biến môi trường ZF_APP_KEY (secret của GitHub).
pub const APP_KEY: &str = match option_env!("ZF_APP_KEY") {
    Some(k) => k,
    None => "",
};

pub const USER_AGENT: &str = "zFamily-App/2.1 (rust; native)";
