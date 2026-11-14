//! Kho TỆP ĐÃ TẢI của app — thư mục `zfamily/downloads/` nằm TRONG app:
//!
//! ```text
//! <thư-mục-dữ-liệu-app>/zfamily/downloads/
//!     images/   ảnh gốc (JPG, PNG, HEIC…)
//!     videos/   video
//!     files/    mọi tệp khác (kể cả mp3/m4a gửi dưới dạng TỆP)
//!     .tmp/     phần tải dở `<loại>-<id>.part` (tải tiếp được khi mất mạng)
//!     index.json  danh sách đã tải (để chạm lần sau là MỞ, không tải lại)
//! ```
//!
//! QUY TẮC CỨNG: **tin nhắn thoại (voice) KHÔNG BAO GIỜ tải được** — thoại chỉ nghe trong app.
//! Chặn ở 2 tầng: `Msg::downloadables()` không bao giờ trả thoại, và `source_path()` từ chối đường `/api/chat/voice/…`.
//! Tệp âm thanh người dùng gửi dưới dạng TỆP (mp3, m4a, wav…) là `k:"file"` nên vẫn tải được.
//!
//! Module này chỉ dùng thư viện chuẩn + serde → chạy được trong `dev/harness` để kiểm thử.

use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use std::sync::Mutex;

/// Loại đính kèm theo cách máy chủ gọi: `img` | `video` | `file`
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Kind {
    Image,
    Video,
    File,
}

impl Kind {
    pub fn from_att(k: &str) -> Option<Kind> {
        match k {
            "img" => Some(Kind::Image),
            "video" => Some(Kind::Video),
            "file" => Some(Kind::File),
            _ => None,
        }
    }
    /// Tên thư mục con trong `zfamily/downloads/`
    pub fn dir(self) -> &'static str {
        match self {
            Kind::Image => "images",
            Kind::Video => "videos",
            Kind::File => "files",
        }
    }
    pub fn label(self) -> &'static str {
        match self {
            Kind::Image => "Ảnh",
            Kind::Video => "Video",
            Kind::File => "Tệp",
        }
    }
}

/// Một món đã tải về, ghi trong `index.json`
#[derive(Serialize, Deserialize, Clone, Debug, Default, PartialEq)]
pub struct Entry {
    /// `img:<id>` · `video:<id>` · `file:<id>`
    pub key: String,
    /// `img` | `video` | `file`
    pub k: String,
    pub id: String,
    pub name: String,
    pub size: u64,
    pub mime: String,
    /// Đường tương đối so với thư mục `downloads/` (luôn dùng `/`)
    pub rel: String,
    pub saved_at: i64,
    /// Rỗng = chưa xuất; có chữ = đã chép ra thư mục Tải xuống của máy (ghi đường hiển thị)
    #[serde(default)]
    pub exported: String,
}

impl Entry {
    pub fn kind(&self) -> Kind {
        Kind::from_att(&self.k).unwrap_or(Kind::File)
    }
}

struct Store {
    root: PathBuf,
    items: Vec<Entry>,
}

static STORE: Mutex<Option<Store>> = Mutex::new(None);

pub fn key_of(k: &str, id: &str) -> String {
    format!("{}:{}", k, id)
}

// ───────────────────────────── khởi tạo / chỉ mục ─────────────────────────────

/// Đặt gốc `…/zfamily/downloads` (tạo thư mục, nạp chỉ mục, bỏ món đã mất tệp, dọn phần tải dở quá 3 ngày).
pub fn init(root: PathBuf) -> std::io::Result<()> {
    for d in ["images", "videos", "files", ".tmp"] {
        std::fs::create_dir_all(root.join(d))?;
    }
    let mut items: Vec<Entry> = std::fs::read_to_string(root.join("index.json"))
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default();
    let before = items.len();
    items.retain(|e| valid_rel(&e.rel) && root.join(&e.rel).is_file());
    sweep_parts(&root.join(".tmp"), 3 * 86_400);
    let dirty = items.len() != before;
    *STORE.lock().unwrap() = Some(Store { root, items });
    if dirty {
        save();
    }
    Ok(())
}

pub fn ready() -> bool {
    STORE.lock().unwrap().is_some()
}

/// `rel` phải nằm trong 3 thư mục con và không chứa `..` (chống thoát khỏi kho)
fn valid_rel(rel: &str) -> bool {
    !rel.contains("..") && !rel.starts_with('/') && (rel.starts_with("images/") || rel.starts_with("videos/") || rel.starts_with("files/"))
}

fn sweep_parts(dir: &Path, max_age_secs: u64) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for e in rd.flatten() {
        let old = e
            .metadata()
            .and_then(|m| m.modified())
            .ok()
            .and_then(|t| t.elapsed().ok())
            .map(|d| d.as_secs() > max_age_secs)
            .unwrap_or(false);
        if old {
            let _ = std::fs::remove_file(e.path());
        }
    }
}

fn save() {
    let g = STORE.lock().unwrap();
    let Some(s) = g.as_ref() else { return };
    let f = s.root.join("index.json");
    let tmp = s.root.join("index.json.tmp");
    if std::fs::write(&tmp, serde_json::to_string(&s.items).unwrap_or_default()).is_ok() {
        let _ = std::fs::rename(tmp, f); // ghi nguyên tử
    }
}

// ───────────────────────────── truy vấn ─────────────────────────────

/// Món đã tải của `(k, id)` — tự bỏ khỏi chỉ mục nếu tệp đã bị xoá bên ngoài
pub fn find(k: &str, id: &str) -> Option<Entry> {
    let key = key_of(k, id);
    let found = {
        let g = STORE.lock().unwrap();
        let s = g.as_ref()?;
        s.items.iter().find(|e| e.key == key).cloned().map(|e| {
            let ok = s.root.join(&e.rel).is_file();
            (e, ok)
        })
    };
    match found {
        Some((e, true)) => Some(e),
        Some((_, false)) => {
            drop_entry(&key);
            None
        }
        None => None,
    }
}

pub fn abs_path(e: &Entry) -> Option<PathBuf> {
    let g = STORE.lock().unwrap();
    let s = g.as_ref()?;
    valid_rel(&e.rel).then(|| s.root.join(&e.rel))
}

/// Mới nhất trước
pub fn list() -> Vec<Entry> {
    let g = STORE.lock().unwrap();
    let mut v = g.as_ref().map(|s| s.items.clone()).unwrap_or_default();
    v.sort_by(|a, b| b.saved_at.cmp(&a.saved_at));
    v
}

/// Tổng dung lượng các món đã tải (byte, theo chỉ mục)
pub fn total_bytes() -> u64 {
    let g = STORE.lock().unwrap();
    g.as_ref().map(|s| s.items.iter().map(|e| e.size).sum()).unwrap_or(0)
}

// ───────────────────────────── tải về ─────────────────────────────

/// Tệp tạm của phần đang tải (tải tiếp được nếu mất mạng giữa chừng)
pub fn part_path(k: &str, id: &str) -> Option<PathBuf> {
    let g = STORE.lock().unwrap();
    let s = g.as_ref()?;
    let safe: String = id.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_').take(64).collect();
    if safe.is_empty() {
        return None;
    }
    Some(s.root.join(".tmp").join(format!("{}-{}.part", k, safe)))
}

/// Đường máy chủ để tải món `(k, id)`. TỪ CHỐI thoại. `id` chỉ nhận chữ/số/`-`/`_`.
pub fn source_path(k: &str, id: &str) -> Result<String, String> {
    if id.is_empty() || !id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_') {
        return Err("Mã tệp không hợp lệ".into());
    }
    match k {
        "img" => Ok(format!("/api/chat/image-thumb/{}?orig=1", id)), // byte GỐC (không thu nhỏ / không đổi định dạng)
        "video" => Ok(format!("/api/chat/video/{}", id)),
        "file" => Ok(format!("/api/chat/file/{}", id)),
        "voice" => Err(VOICE_MSG.into()),
        _ => Err("Loại tệp này không tải xuống được".into()),
    }
}

pub const VOICE_MSG: &str = "Tin nhắn thoại không thể tải xuống";

/// Kiểm tra 1 đường máy chủ có được phép lưu thành tệp không (dùng ở mọi điểm vào tải)
pub fn check_source(path: &str) -> Result<(), String> {
    let p = path.split('?').next().unwrap_or("");
    if p.starts_with("/api/chat/voice/") {
        return Err(VOICE_MSG.into());
    }
    if p.starts_with("/api/chat/image-thumb/") || p.starts_with("/api/chat/video/") || p.starts_with("/api/chat/file/") {
        Ok(())
    } else {
        Err("Địa chỉ này không phải tệp tải xuống".into())
    }
}

/// Chuyển phần tải xong vào đúng thư mục (tên không trùng) và ghi chỉ mục
pub fn finish(k: &str, id: &str, name: &str, mime: &str, part: &Path) -> Result<Entry, String> {
    let kind = Kind::from_att(k).ok_or("Loại tệp này không tải xuống được")?;
    let size = std::fs::metadata(part).map_err(|e| e.to_string())?.len();
    if size == 0 {
        let _ = std::fs::remove_file(part);
        return Err("Tệp tải về bị rỗng".into());
    }
    let (root, dir) = {
        let g = STORE.lock().unwrap();
        let s = g.as_ref().ok_or("Kho tệp chưa sẵn sàng")?;
        (s.root.clone(), s.root.join(kind.dir()))
    };
    let _ = std::fs::create_dir_all(&dir);
    let fname = display_name(kind, id, name, mime);
    let dest = unique_path(&dir, &fname);
    if std::fs::rename(part, &dest).is_err() {
        // khác ổ đĩa (hiếm) → chép rồi xoá
        std::fs::copy(part, &dest).map_err(|e| format!("Không lưu được tệp: {}", e))?;
        let _ = std::fs::remove_file(part);
    }
    let final_name = dest.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or(fname);
    let rel = format!("{}/{}", kind.dir(), final_name);
    debug_assert!(dest.starts_with(&root));
    let entry = Entry {
        key: key_of(k, id),
        k: k.to_string(),
        id: id.to_string(),
        name: final_name,
        size,
        mime: mime.to_string(),
        rel,
        saved_at: crate::fmt::now_ms(),
        exported: String::new(),
    };
    {
        let mut g = STORE.lock().unwrap();
        if let Some(s) = g.as_mut() {
            s.items.retain(|e| e.key != entry.key);
            s.items.push(entry.clone());
        }
    }
    save();
    Ok(entry)
}

fn drop_entry(key: &str) {
    {
        let mut g = STORE.lock().unwrap();
        if let Some(s) = g.as_mut() {
            s.items.retain(|e| e.key != key);
        }
    }
    save();
}

/// Xoá 1 món (cả tệp). Trả `true` nếu có món để xoá.
pub fn remove(key: &str) -> bool {
    let path = {
        let g = STORE.lock().unwrap();
        g.as_ref().and_then(|s| s.items.iter().find(|e| e.key == key).map(|e| s.root.join(&e.rel)))
    };
    let Some(p) = path else { return false };
    let _ = std::fs::remove_file(p);
    drop_entry(key);
    true
}

/// Xoá hết tệp đã tải (không đụng tệp đã xuất ra thư mục Tải xuống của máy). Trả số món đã xoá.
pub fn clear_all() -> usize {
    let keys: Vec<String> = list().into_iter().map(|e| e.key).collect();
    keys.iter().filter(|k| remove(k)).count()
}

pub fn set_exported(key: &str, shown: &str) {
    {
        let mut g = STORE.lock().unwrap();
        if let Some(s) = g.as_mut() {
            if let Some(e) = s.items.iter_mut().find(|e| e.key == key) {
                e.exported = shown.to_string();
            }
        }
    }
    save();
}

/// Xoá phần tải dở của 1 món (khi người dùng huỷ)
pub fn discard_part(k: &str, id: &str) {
    if let Some(p) = part_path(k, id) {
        let _ = std::fs::remove_file(p);
    }
}

// ───────────────────────────── đặt tên ─────────────────────────────

/// Bỏ ký tự cấm của hệ tệp + điều khiển, cắt còn ≤ 120 ký tự nhưng GIỮ đuôi tệp
pub fn sanitize_name(name: &str) -> String {
    let cleaned: String = name
        .chars()
        .map(|c| if c.is_control() || matches!(c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|') { '_' } else { c })
        .collect();
    let cleaned = cleaned.trim().trim_matches('.').trim().to_string();
    if cleaned.is_empty() {
        return String::new();
    }
    let (stem, ext) = split_ext(&cleaned);
    let max_stem = 120usize.saturating_sub(ext.chars().count()).max(8);
    let stem: String = stem.chars().take(max_stem).collect();
    format!("{}{}", stem.trim_end(), ext)
}

/// ("báo cáo.final", ".pdf") — đuôi gồm dấu chấm; không có đuôi hợp lệ → ("tên", "")
pub fn split_ext(name: &str) -> (String, String) {
    match name.rfind('.') {
        Some(i) if i > 0 && name.len() - i <= 11 && !name[i + 1..].contains(' ') && name.len() > i + 1 => (name[..i].to_string(), name[i..].to_string()),
        _ => (name.to_string(), String::new()),
    }
}

pub fn ext_for_mime(mime: &str) -> &'static str {
    match mime.split(';').next().unwrap_or("").trim().to_ascii_lowercase().as_str() {
        "image/jpeg" | "image/jpg" => "jpg",
        "image/png" => "png",
        "image/gif" => "gif",
        "image/webp" => "webp",
        "image/heic" => "heic",
        "image/heif" => "heif",
        "image/avif" => "avif",
        "image/tiff" => "tiff",
        "image/svg+xml" => "svg",
        "video/mp4" => "mp4",
        "video/quicktime" => "mov",
        "video/webm" => "webm",
        "video/x-matroska" => "mkv",
        "audio/mpeg" => "mp3",
        "audio/mp4" | "audio/x-m4a" => "m4a",
        "audio/wav" | "audio/x-wav" => "wav",
        "audio/ogg" => "ogg",
        "application/pdf" => "pdf",
        "application/zip" => "zip",
        "text/plain" => "txt",
        "application/json" => "json",
        "application/vnd.android.package-archive" => "apk",
        _ => "",
    }
}

/// Tên tệp hiển thị: tên gốc đã làm sạch; thiếu tên → `<Loại>-<id 8 ký tự>`; thiếu đuôi mà biết mime → thêm đuôi
pub fn display_name(kind: Kind, id: &str, name: &str, mime: &str) -> String {
    let mut n = sanitize_name(name);
    if n.is_empty() {
        let short: String = id.chars().filter(|c| c.is_ascii_alphanumeric()).take(8).collect();
        n = format!("{}-{}", match kind { Kind::Image => "anh", Kind::Video => "video", Kind::File => "tep" }, short);
    }
    if split_ext(&n).1.is_empty() {
        let e = ext_for_mime(mime);
        if !e.is_empty() {
            n.push('.');
            n.push_str(e);
        }
    }
    n
}

/// `dir/name`, nếu đã có thì `name (2).ext`, `name (3).ext`…
pub fn unique_path(dir: &Path, name: &str) -> PathBuf {
    let first = dir.join(name);
    if !first.exists() {
        return first;
    }
    let (stem, ext) = split_ext(name);
    for n in 2..10_000 {
        let c = dir.join(format!("{} ({}){}", stem, n, ext));
        if !c.exists() {
            return c;
        }
    }
    dir.join(format!("{}-{}{}", stem, crate::fmt::now_ms(), ext))
}

// ───────────────────────────── tiêu đề Content-Disposition ─────────────────────────────

/// Tên tệp từ header `Content-Disposition` (ưu tiên `filename*=UTF-8''…`, rồi `filename="…"`)
pub fn parse_disposition(h: &str) -> Option<String> {
    let lower = h.to_ascii_lowercase();
    if let Some(i) = lower.find("filename*=") {
        let v = h[i + 10..].split(';').next().unwrap_or("").trim().trim_matches('"');
        let v = v.splitn(3, '\'').last().unwrap_or(v); // bỏ "UTF-8''"
        let d = pct_decode(v);
        if !d.trim().is_empty() {
            return Some(d);
        }
    }
    let mut from = 0;
    while let Some(i) = lower[from..].find("filename=") {
        let at = from + i;
        // tránh khớp nhầm phần cuối của "filename*="
        if at > 0 && lower.as_bytes()[at - 1] == b'*' {
            from = at + 9;
            continue;
        }
        let v = h[at + 9..].split(';').next().unwrap_or("").trim().trim_matches('"');
        if !v.is_empty() {
            return Some(v.to_string());
        }
        from = at + 9;
    }
    None
}

fn pct_decode(s: &str) -> String {
    let b = s.as_bytes();
    let mut out = Vec::with_capacity(b.len());
    let mut i = 0;
    while i < b.len() {
        if b[i] == b'%' && i + 2 < b.len() {
            if let Some(v) = s.get(i + 1..i + 3).and_then(|h| u8::from_str_radix(h, 16).ok()) {
                out.push(v);
                i += 3;
                continue;
            }
        }
        out.push(b[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).to_string()
}
