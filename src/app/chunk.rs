//! Gửi tệp > 90 MB bằng đường chia khối của máy chủ (`upload-part` → `upload-finish` → hỏi `upload-status` tới khi ghép xong).
//! • Mỗi khối 8 MB, gửi lần lượt; khối lỗi → chờ (1,2,4,8,15 s) rồi hỏi lại máy chủ khối nào còn thiếu và chỉ gửi bù khối đó.
//! • Huỷ (`cancel`): báo `upload-cancel` để máy chủ xoá các khối đã nhận.

use super::C;
use crate::api::{enc, ApiErr};
use crate::chunkup;
use serde_json::{json, Value};
use std::io::{Read, Seek, SeekFrom};
use std::path::Path;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant};

/// Tiến độ báo ra ngoài
pub(super) enum Phase {
    /// (đã gửi, tổng) byte
    Sending(u64, u64),
    /// máy chủ đang ghép các khối
    Merging,
}

/// Số lần lỗi liên tiếp (không có khối nào gửi thêm được) trước khi bỏ cuộc
const MAX_FAILS: u32 = 6;
/// Chờ ghép tối đa (1 GB vào kho có thể mất vài phút)
const MERGE_WAIT: Duration = Duration::from_secs(40 * 60);

fn have_parts(core: &C, u: &str) -> Result<Vec<(usize, u64)>, ApiErr> {
    let j = core.api.get(&format!("/api/chat/upload-status?u={}", enc(u)))?;
    Ok(j["parts"]
        .as_array()
        .map(|a| a.iter().filter_map(|p| Some((p["i"].as_u64()? as usize, p["size"].as_u64()?))).collect())
        .unwrap_or_default())
}

/// Gửi 1 tệp lớn. Trả `id` tệp trên máy chủ (dùng trong `attachments:[{k,id}]`).
pub(super) fn upload(core: &C, path: &Path, k: &str, name: &str, mime: &str, len: u64, cancel: &AtomicBool, progress: &mut dyn FnMut(Phase)) -> Result<String, ApiErr> {
    chunkup::check_len(len).map_err(|m| ApiErr::Server(400, m))?;
    let plan = chunkup::plan(len, chunkup::CHUNK);
    let u = chunkup::new_id(name);
    let mut fails = 0u32;
    let stop = |core: &C, u: &str| -> ApiErr {
        let _ = core.api.post(&format!("/api/chat/upload-cancel?u={}", enc(u)), &json!({}));
        ApiErr::Cancelled
    };
    'retry: loop {
        if cancel.load(Ordering::SeqCst) {
            return Err(stop(core, &u));
        }
        let have = match have_parts(core, &u) {
            Ok(h) => h,
            Err(ApiErr::Unauthorized) => return Err(ApiErr::Unauthorized),
            Err(e) => {
                fails += 1;
                if fails > MAX_FAILS {
                    return Err(e);
                }
                std::thread::sleep(Duration::from_secs(chunkup::backoff_secs(fails)));
                continue 'retry;
            }
        };
        let todo = chunkup::missing(&plan, &have);
        let mut sent: u64 = plan.iter().enumerate().filter(|(i, _)| !todo.contains(i)).map(|(_, p)| p.1).sum();
        progress(Phase::Sending(sent, len));
        for i in todo {
            let (off, plen) = plan[i];
            let mut f = std::fs::File::open(path).map_err(|e| ApiErr::Disk(e.to_string()))?;
            f.seek(SeekFrom::Start(off)).map_err(|e| ApiErr::Disk(e.to_string()))?;
            let body = f.take(plen);
            let base = sent;
            let mut last = Instant::now() - Duration::from_secs(1);
            let mut hook = |s: u64| -> bool {
                if cancel.load(Ordering::SeqCst) {
                    return false;
                }
                if last.elapsed() >= Duration::from_millis(300) {
                    last = Instant::now();
                    progress(Phase::Sending(base + s, len));
                }
                true
            };
            let url = format!("/api/chat/upload-part?k={}&u={}&i={}", enc(k), enc(&u), i);
            match core.api.upload(&url, "application/octet-stream", plen, body, &mut hook) {
                Ok(_) => {
                    sent += plen;
                    fails = 0;
                    progress(Phase::Sending(sent, len));
                }
                Err(ApiErr::Unauthorized) => return Err(ApiErr::Unauthorized),
                Err(ApiErr::Server(c, m)) if c == 413 || c == 400 => return Err(ApiErr::Server(c, m)), // vượt giới hạn / khối bị từ chối: thử lại vô ích
                Err(e) => {
                    if cancel.load(Ordering::SeqCst) {
                        return Err(stop(core, &u));
                    }
                    fails += 1;
                    if fails > MAX_FAILS {
                        let _ = core.api.post(&format!("/api/chat/upload-cancel?u={}", enc(&u)), &json!({}));
                        return Err(e);
                    }
                    std::thread::sleep(Duration::from_secs(chunkup::backoff_secs(fails)));
                    continue 'retry; // hỏi lại máy chủ khối nào còn thiếu
                }
            }
        }
        // đủ khối → ghép
        let body = json!({ "k": k, "u": u, "n": plan.len(), "mime": mime, "name": name, "duration": 0 });
        let mut j: Value = match core.api.post("/api/chat/upload-finish", &body) {
            Ok(j) => j,
            Err(ApiErr::Unauthorized) => return Err(ApiErr::Unauthorized),
            Err(ApiErr::Server(400, m)) if m.contains("thiếu") => {
                fails += 1;
                if fails > MAX_FAILS {
                    return Err(ApiErr::Server(400, m));
                }
                continue 'retry; // máy chủ nói còn thiếu khối → gửi bù
            }
            Err(e) => return Err(e),
        };
        progress(Phase::Merging);
        let t0 = Instant::now();
        loop {
            match j["state"].as_str().unwrap_or("") {
                "done" => {
                    return j["id"].as_str().map(|s| s.to_string()).ok_or_else(|| ApiErr::Server(500, "Máy chủ không trả id tệp".into()));
                }
                "err" => return Err(ApiErr::Server(500, j["message"].as_str().filter(|m| !m.is_empty()).unwrap_or("Máy chủ ghép tệp không thành công").to_string())),
                _ => {}
            }
            if cancel.load(Ordering::SeqCst) {
                return Err(ApiErr::Cancelled); // đang ghép: máy chủ không huỷ được, bỏ qua kết quả
            }
            if t0.elapsed() > MERGE_WAIT {
                return Err(ApiErr::Net("máy chủ ghép tệp quá lâu".into()));
            }
            std::thread::sleep(Duration::from_millis(1500));
            match core.api.get(&format!("/api/chat/upload-status?u={}", enc(&u))) {
                Ok(s) => {
                    if s["job"].is_object() {
                        j = s["job"].clone();
                    }
                }
                Err(ApiErr::Unauthorized) => return Err(ApiErr::Unauthorized),
                Err(_) => {} // rớt mạng khi đang chờ ghép → thử hỏi lại
            }
        }
    }
                                     }
