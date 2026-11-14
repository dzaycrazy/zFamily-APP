//! Upload CHIA KHỐI cho tệp > 90 MB — phần LOGIC THUẦN (không mạng, không giao diện) để kiểm thử được trong `dev/harness`.
//! Lý do: Cloudflare Free từ chối request > 100 MB, nên tệp lớn được cắt thành khối 8 MB gửi lần lượt qua
//! `POST /api/chat/upload-part?k=&u=&i=`; xong gọi `upload-finish`, máy chủ ghép nền. Việc gọi mạng nằm ở `app/chunk.rs`.
//! Giao thức máy chủ: `Server/Chat/chat-upload.js` (khối ≤ 16 MB, ≤ 400 khối, `u` = 16–32 ký tự hex).

use std::collections::hash_map::RandomState;
use std::hash::{BuildHasher, Hasher};

/// Từ ngưỡng này trở lên (byte) thì chia khối; dưới đó gửi 1 request như cũ
pub const SINGLE_MAX: u64 = 90 * 1024 * 1024;
/// Trần 1 tệp của máy chủ
pub const FILE_MAX: u64 = 1024 * 1024 * 1024;
/// Cỡ 1 khối (máy chủ cho tới 16 MB; 8 MB là mức vừa với mạng di động chập chờn)
pub const CHUNK: u64 = 8 * 1024 * 1024;
pub const MAX_PARTS: usize = 400;

/// Cắt `len` byte thành các khối `(vị trí, độ dài)`. Khối cuối có thể ngắn hơn. `len = 0` → rỗng.
pub fn plan(len: u64, chunk: u64) -> Vec<(u64, u64)> {
    let chunk = chunk.max(1);
    let mut v = Vec::with_capacity((len / chunk + 1) as usize);
    let mut off = 0;
    while off < len {
        let l = chunk.min(len - off);
        v.push((off, l));
        off += l;
    }
    v
}

/// Chỉ số các khối còn thiếu / sai cỡ so với `plan`, theo danh sách `(i, size)` máy chủ báo đã có
pub fn missing(plan: &[(u64, u64)], have: &[(usize, u64)]) -> Vec<usize> {
    (0..plan.len()).filter(|i| !have.iter().any(|(j, sz)| j == i && *sz == plan[*i].1)).collect()
}

/// Mã upload 32 ký tự hex (máy chủ yêu cầu 16–32 hex). Không cần mật mã mạnh — chỉ cần không trùng.
pub fn new_id(seed: &str) -> String {
    let mut out = String::with_capacity(32);
    for salt in 0u8..2 {
        let mut h = RandomState::new().build_hasher();
        h.write(seed.as_bytes());
        h.write_u8(salt);
        h.write_u128(std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_nanos()).unwrap_or(0));
        out.push_str(&format!("{:016x}", h.finish()));
    }
    out
}

/// Thời gian chờ giữa các lần thử lại: 1, 2, 4, 8, 15, 15… giây
pub fn backoff_secs(fails: u32) -> u64 {
    (1u64 << fails.min(4)).min(15)
}

/// Kiểm tra trước khi gửi: Err(thông điệp) nếu tệp rỗng / quá 1 GB / cần quá nhiều khối
pub fn check_len(len: u64) -> Result<(), String> {
    if len == 0 {
        return Err("tệp rỗng hoặc không đọc được".into());
    }
    if len > FILE_MAX {
        return Err("vượt quá 1 GB".into());
    }
    if plan(len, CHUNK).len() > MAX_PARTS {
        return Err("tệp cần quá nhiều khối".into());
    }
    Ok(())
}
