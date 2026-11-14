//! Lưu cục bộ nhỏ gọn: token phiên + giao diện sáng/tối, trong thư mục dữ liệu riêng của app.
use serde::{Deserialize, Serialize};
use std::path::PathBuf;
use std::sync::OnceLock;

static DIR: OnceLock<PathBuf> = OnceLock::new();

pub fn set_dir(p: PathBuf) {
    let _ = std::fs::create_dir_all(&p);
    let _ = DIR.set(p);
}

/// Thư mục dữ liệu riêng của app (None nếu chưa đặt)
pub fn data_dir() -> Option<PathBuf> {
    DIR.get().cloned()
}

#[derive(Serialize, Deserialize, Default, Clone)]
pub struct Saved {
    #[serde(default)]
    pub token: String,
    #[serde(default = "yes")]
    pub dark: bool,
    /// Mô hình / mức nỗ lực AI đã chọn (rỗng = mặc định của máy chủ)
    #[serde(default)]
    pub ai_model: String,
    #[serde(default)]
    pub ai_effort: String,
    /// v44 (P3 phần 18): chỉ tải tệp bằng Wi-Fi
    #[serde(default)]
    pub dl_wifi_only: bool,
    /// v44: trần dung lượng mỗi tệp tải về (MB); 0 = không giới hạn
    #[serde(default)]
    pub dl_cap_mb: u64,
}
fn yes() -> bool {
    true
}

fn file() -> Option<PathBuf> {
    DIR.get().map(|d| d.join("session.json"))
}

pub fn load() -> Saved {
    file()
        .and_then(|f| std::fs::read_to_string(f).ok())
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or(Saved { token: String::new(), dark: true, ai_model: String::new(), ai_effort: String::new(), dl_wifi_only: false, dl_cap_mb: 0 })
}

pub fn save(s: &Saved) {
    if let Some(f) = file() {
        let tmp = f.with_extension("tmp");
        if std::fs::write(&tmp, serde_json::to_string(s).unwrap_or_default()).is_ok() {
            let _ = std::fs::rename(tmp, f); // ghi nguyên tử: không bao giờ để lại file nửa chừng
        }
    }
}
