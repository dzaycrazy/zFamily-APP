//! Client HTTPS của zFamily — NƠI DUY NHẤT app chạm tới mạng.
//! • Chỉ https:// (ureq `https_only(true)` + kiểm tra BASE_URL lúc khởi tạo).
//! • Phiên đăng nhập = cookie `zf_session` do máy chủ cấp; app tự giữ và gửi lại (không có WebView).
//! • Cookie CHỈ được gửi tới đúng BASE_URL — URL tuyệt đối trỏ chỗ khác bị từ chối.

use crate::blob::{self, Blob};
use crate::config;
use serde_json::Value;
use std::io::{Read, Write};
use std::path::Path;
use std::sync::Mutex;
use std::time::Duration;

const COOKIE_NAME: &str = "zf_session";

pub use crate::apierr::ApiErr;

pub struct Reply {
    pub status: u16,
    pub json: Value,
    pub set_cookies: Vec<String>,
}

/// Kết quả `download_to`
pub struct Fetched {
    /// Tên tệp do máy chủ gợi ý (Content-Disposition), nếu có
    pub filename: Option<String>,
}

pub struct Api {
    base: String,
    agent: ureq::Agent,
    /// Tải ảnh/tệp lớn: chờ lâu hơn (máy chủ có thể mất vài chục giây để chuyển HEIC/TIFF trước khi trả byte đầu tiên)
    blob_agent: ureq::Agent,
    stream_agent: ureq::Agent,
    /// Tải LÊN tệp lớn: mỗi lần ghi/đọc chờ tới 90 giây (mạng di động chập chờn)
    up_agent: ureq::Agent,
    token: Mutex<Option<String>>,
}

/// Máy chủ trả lỗi dạng JSON `{ok:false, message}` (vd. 415 "chưa cài sharp") → lấy đúng thông điệp để báo cho người dùng
fn server_msg(resp: ureq::Response, fallback: &str) -> String {
    let mut s = String::new();
    let _ = resp.into_reader().take(8192).read_to_string(&mut s);
    serde_json::from_str::<Value>(&s)
        .ok()
        .and_then(|j| j.get("message").and_then(|m| m.as_str()).map(|m| m.trim().to_string()))
        .filter(|m| !m.is_empty())
        .unwrap_or_else(|| fallback.to_string())
}

fn build_agent(read_timeout: Duration) -> ureq::Agent {
    ureq::AgentBuilder::new()
        .https_only(true)
        .timeout_connect(Duration::from_secs(12))
        .timeout_read(read_timeout)
        .timeout_write(Duration::from_secs(20))
        .user_agent(config::USER_AGENT)
        .build()
}

impl Api {
    pub fn new() -> Api {
        let base = config::BASE_URL.trim_end_matches('/').to_string();
        assert!(base.starts_with("https://"), "BASE_URL phải bắt đầu bằng https://");
        Api {
            base,
            agent: build_agent(Duration::from_secs(25)),
            blob_agent: build_agent(Duration::from_secs(120)),
            // SSE: máy chủ gửi nhịp ":hb" mỗi 15 giây → quá 50 giây im lặng coi như đứt, nối lại
            stream_agent: build_agent(Duration::from_secs(50)),
            up_agent: ureq::AgentBuilder::new()
                .https_only(true)
                .timeout_connect(Duration::from_secs(12))
                .timeout_read(Duration::from_secs(90))
                .timeout_write(Duration::from_secs(90))
                .user_agent(config::USER_AGENT)
                .build(),
            token: Mutex::new(None),
        }
    }

    pub fn set_token(&self, t: Option<String>) {
        *self.token.lock().unwrap() = t;
    }
    pub fn token(&self) -> Option<String> {
        self.token.lock().unwrap().clone()
    }

    /// Địa chỉ đầy đủ (https) của 1 đường dẫn máy chủ — để đưa cho bộ phát Java
    pub fn abs_url(&self, path: &str) -> String {
        if path.starts_with('/') {
            format!("{}{}", self.base, path)
        } else {
            path.to_string()
        }
    }

    pub fn base_url(&self) -> String {
        self.base.clone()
    }

    /// Giá trị header Cookie (`zf_session=…`) để bộ phát Java / màn gọi gửi tới ĐÚNG máy chủ zFamily
    pub fn cookie_header(&self) -> String {
        self.token().map(|t| format!("{}={}", COOKIE_NAME, t)).unwrap_or_default()
    }

    fn url(&self, path: &str) -> Result<String, ApiErr> {
        if path.starts_with('/') {
            Ok(format!("{}{}", self.base, path))
        } else if path.starts_with(&self.base) {
            Ok(path.to_string())
        } else {
            Err(ApiErr::Net("địa chỉ không thuộc máy chủ zFamily".into()))
        }
    }

    fn decorate(&self, req: ureq::Request) -> ureq::Request {
        let mut req = req;
        if let Some(t) = self.token() {
            req = req.set("Cookie", &format!("{}={}", COOKIE_NAME, t));
        }
        if !config::APP_KEY.is_empty() {
            req = req.set("X-ZF-App", config::APP_KEY);
        }
        req
    }

    fn finish(res: Result<ureq::Response, ureq::Error>) -> Result<Reply, ApiErr> {
        let r = match res {
            Ok(r) => r,
            Err(ureq::Error::Status(_, r)) => r, // 4xx/5xx vẫn đọc nội dung (có {message, code})
            Err(ureq::Error::Transport(t)) => return Err(ApiErr::Net(t.to_string())),
        };
        let status = r.status();
        let set_cookies: Vec<String> = r.all("set-cookie").iter().map(|s| s.to_string()).collect();
        let json = r.into_json::<Value>().unwrap_or(Value::Null);
        Ok(Reply { status, json, set_cookies })
    }

    /// Chuyển Reply thành Ok(json) nếu 2xx, ngược lại thành lỗi có nghĩa.
    fn ok(rep: Reply) -> Result<Value, ApiErr> {
        if rep.status == 401 {
            return Err(ApiErr::Unauthorized);
        }
        if (200..300).contains(&rep.status) {
            return Ok(rep.json);
        }
        let msg = rep.json.get("message").and_then(|m| m.as_str()).unwrap_or("Máy chủ báo lỗi").to_string();
        Err(ApiErr::Server(rep.status, msg))
    }

    pub fn get(&self, path: &str) -> Result<Value, ApiErr> {
        let req = self.decorate(self.agent.get(&self.url(path)?));
        Self::ok(Self::finish(req.call())?)
    }

    pub fn post(&self, path: &str, body: &Value) -> Result<Value, ApiErr> {
        let req = self.decorate(self.agent.post(&self.url(path)?));
        Self::ok(Self::finish(req.send_json(body.clone()))?)
    }

    /// POST chậm: AI viết prompt có thể nghĩ lâu hơn 25 giây → dùng agent đọc 120 giây
    pub fn post_slow(&self, path: &str, body: &Value) -> Result<Value, ApiErr> {
        let req = self.decorate(self.blob_agent.post(&self.url(path)?));
        Self::ok(Self::finish(req.send_json(body.clone()))?)
    }

    pub fn delete(&self, path: &str) -> Result<Value, ApiErr> {
        let req = self.decorate(self.agent.delete(&self.url(path)?));
        Self::ok(Self::finish(req.call())?)
    }

    /// Tải LÊN nội dung thô (story / tệp đính kèm chat). `hook(đã_gửi)` trả `false` để huỷ.
    /// `len` phải đúng tổng số byte của `body` (máy chủ kiểm Content-Length để từ chối sớm file quá nặng).
    pub fn upload(&self, path: &str, content_type: &str, len: u64, body: impl Read, hook: &mut dyn FnMut(u64) -> bool) -> Result<Value, ApiErr> {
        let req = self
            .decorate(self.up_agent.post(&self.url(path)?))
            .set("Content-Type", content_type)
            .set("Content-Length", &len.to_string());
        let rd = CountRead { inner: body, sent: 0, hook };
        Self::ok(Self::finish(req.send(rd))?)
    }

    /// Tải nhị phân nhỏ vào RAM (avatar…). Quá `max` byte thì báo lỗi `TooBig` (KHÔNG cắt cụt rồi để bộ giải mã tự lỗi như bản cũ).
    pub fn get_bytes(&self, path: &str, max: u64) -> Result<Vec<u8>, ApiErr> {
        let req = self.decorate(self.agent.get(&self.url(path)?));
        let r = match req.call() {
            Ok(r) => r,
            Err(ureq::Error::Status(401, _)) => return Err(ApiErr::Unauthorized),
            Err(ureq::Error::Status(c, _)) => return Err(ApiErr::Server(c, "Không tải được tệp".into())),
            Err(ureq::Error::Transport(t)) => return Err(ApiErr::Net(t.to_string())),
        };
        let mut buf = Vec::new();
        r.into_reader().take(max + 1).read_to_end(&mut buf).map_err(|e| ApiErr::Net(e.to_string()))?;
        if buf.len() as u64 > max {
            return Err(ApiErr::TooBig(buf.len() as u64));
        }
        Ok(buf)
    }

    /// Tải tệp lớn (ảnh gốc tới 1 GB): đọc theo khối 64 KB, > 16 MB tự đổ xuống đĩa, từ chối sớm nếu máy chủ khai báo
    /// Content-Length vượt `max`. `hook(đã_nhận, tổng)` trả `false` để huỷ (người dùng đóng khung xem ảnh).
    pub fn get_blob(&self, path: &str, max: u64, hook: &mut dyn FnMut(u64, Option<u64>) -> bool) -> Result<Blob, ApiErr> {
        let req = self.decorate(self.blob_agent.get(&self.url(path)?));
        let r = match req.call() {
            Ok(r) => r,
            Err(ureq::Error::Status(401, _)) => return Err(ApiErr::Unauthorized),
            Err(ureq::Error::Status(c, resp)) => return Err(ApiErr::Server(c, server_msg(resp, "Không tải được tệp"))),
            Err(ureq::Error::Transport(t)) => return Err(ApiErr::Net(t.to_string())),
        };
        let declared = r.header("content-length").and_then(|v| v.trim().parse::<u64>().ok());
        if let Some(n) = declared {
            if n > max {
                return Err(ApiErr::TooBig(n));
            }
        }
        blob::drain(r.into_reader(), declared, max, hook)
    }

    /// Tải 1 tệp về ĐĨA, **tải tiếp được**: nếu `part` đã có dữ liệu thì xin `Range: bytes=<đã có>-`.
    /// • 206 → ghi nối tiếp · 200 (máy chủ không hỗ trợ Range) → ghi lại từ đầu · 416 → bỏ phần cũ, tải lại từ đầu 1 lần.
    /// • `hook(đã_có, tổng)` trả `false` để huỷ → xoá `part` và trả `Cancelled`.
    /// • Lỗi mạng giữa chừng: GIỮ `part` để lần sau tải tiếp. Hết chỗ ghi → `Disk`.
    /// • Từ chối sớm nếu tổng > `max`. Trả tổng số byte + tên tệp máy chủ gợi ý (Content-Disposition).
    pub fn download_to(&self, path: &str, part: &Path, max: u64, hook: &mut dyn FnMut(u64, Option<u64>) -> bool) -> Result<Fetched, ApiErr> {
        let mut resumed = std::fs::metadata(part).map(|m| m.len()).unwrap_or(0);
        let mut restarted = false;
        loop {
            let mut req = self.decorate(self.blob_agent.get(&self.url(path)?));
            if resumed > 0 {
                req = req.set("Range", &format!("bytes={}-", resumed));
            }
            let r = match req.call() {
                Ok(r) => r,
                Err(ureq::Error::Status(416, _)) if resumed > 0 && !restarted => {
                    let _ = std::fs::remove_file(part);
                    resumed = 0;
                    restarted = true;
                    continue;
                }
                Err(ureq::Error::Status(401, _)) => return Err(ApiErr::Unauthorized),
                Err(ureq::Error::Status(c, resp)) => return Err(ApiErr::Server(c, server_msg(resp, "Không tải được tệp"))),
                Err(ureq::Error::Transport(t)) => return Err(ApiErr::Net(t.to_string())),
            };
            let status = r.status();
            let filename = r.header("content-disposition").and_then(crate::downloads::parse_disposition);
            let clen = r.header("content-length").and_then(|v| v.trim().parse::<u64>().ok());
            let append = status == 206 && resumed > 0;
            let base = if append { resumed } else { 0 };
            let total = if status == 206 {
                r.header("content-range").and_then(|v| v.rsplit('/').next().and_then(|t| t.trim().parse::<u64>().ok())).or(clen.map(|c| c + base))
            } else {
                clen
            };
            if let Some(t) = total {
                if t > max {
                    return Err(ApiErr::TooBig(t));
                }
            }
            if let Some(dir) = part.parent() {
                let _ = std::fs::create_dir_all(dir);
            }
            let mut f = std::fs::OpenOptions::new()
                .create(true)
                .write(true)
                .append(append)
                .truncate(!append)
                .open(part)
                .map_err(|e| ApiErr::Disk(e.to_string()))?;
            let mut rd = r.into_reader();
            let mut buf = vec![0u8; 64 * 1024];
            let mut got: u64 = 0;
            loop {
                let n = match rd.read(&mut buf) {
                    Ok(0) => break,
                    Ok(n) => n,
                    Err(e) => return Err(ApiErr::Net(e.to_string())), // giữ part để tải tiếp
                };
                if let Err(e) = f.write_all(&buf[..n]) {
                    return Err(ApiErr::Disk(e.to_string()));
                }
                got += n as u64;
                if base + got > max {
                    let _ = std::fs::remove_file(part);
                    return Err(ApiErr::TooBig(base + got));
                }
                if !hook(base + got, total) {
                    drop(f);
                    let _ = std::fs::remove_file(part);
                    return Err(ApiErr::Cancelled);
                }
            }
            if let Err(e) = f.flush() {
                return Err(ApiErr::Disk(e.to_string()));
            }
            if let Some(t) = total {
                if base + got != t {
                    return Err(ApiErr::Net("tải thiếu dữ liệu".into())); // giữ part
                }
            }
            return Ok(Fetched { filename });
        }
    }

    /// Mở luồng SSE /api/chat/stream — trả về reader để đọc từng dòng.
    pub fn open_stream(&self, path: &str) -> Result<Box<dyn Read + Send + Sync>, ApiErr> {
        let req = self.decorate(self.stream_agent.get(&self.url(path)?)).set("Accept", "text/event-stream");
        match req.call() {
            Ok(r) => Ok(r.into_reader()),
            Err(ureq::Error::Status(401, _)) => Err(ApiErr::Unauthorized),
            Err(ureq::Error::Status(c, _)) => Err(ApiErr::Server(c, "Luồng realtime bị từ chối".into())),
            Err(ureq::Error::Transport(t)) => Err(ApiErr::Net(t.to_string())),
        }
    }

    // ───────────── Đăng nhập ─────────────

    pub fn login(&self, account: &str, password: &str) -> LoginOutcome {
        let body = serde_json::json!({ "account": account, "password": password });
        let req = self.decorate(self.agent.post(&format!("{}/api/login", self.base)));
        let rep = match Self::finish(req.send_json(body)) {
            Ok(r) => r,
            Err(e) => return LoginOutcome::Fail(e.text()),
        };
        let j = &rep.json;
        if rep.status == 200 && j.get("ok").and_then(|v| v.as_bool()) == Some(true) {
            for c in &rep.set_cookies {
                if let Some(rest) = c.strip_prefix(&format!("{}=", COOKIE_NAME)) {
                    let tok = rest.split(';').next().unwrap_or("").trim().to_string();
                    if !tok.is_empty() {
                        return LoginOutcome::Ok(tok);
                    }
                }
            }
            return LoginOutcome::Fail("Máy chủ không cấp phiên đăng nhập".into());
        }
        let code = j.get("code").and_then(|v| v.as_str()).unwrap_or("");
        let msg = j.get("message").and_then(|v| v.as_str()).unwrap_or("").to_string();
        match code {
            "needPasskey" => LoginOutcome::Fail("Tài khoản này bắt buộc xác minh vân tay — bản app chưa hỗ trợ bước này".into()),
            "captchaRequired" | "captchaFailed" => LoginOutcome::Fail("Máy chủ đang bật Turnstile — cần bật chế độ app (xem server-patch/README.md)".into()),
            _ if !msg.is_empty() => LoginOutcome::Fail(msg),
            _ => LoginOutcome::Fail(format!("Đăng nhập thất bại (HTTP {})", rep.status)),
        }
    }
}

/// Bọc reader để báo tiến độ tải lên và cho phép huỷ giữa chừng
struct CountRead<'a, R: Read> {
    inner: R,
    sent: u64,
    hook: &'a mut dyn FnMut(u64) -> bool,
}
impl<R: Read> Read for CountRead<'_, R> {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        let n = self.inner.read(buf)?;
        self.sent += n as u64;
        if !(self.hook)(self.sent) {
            return Err(std::io::Error::new(std::io::ErrorKind::Other, "đã huỷ tải lên"));
        }
        Ok(n)
    }
}

pub enum LoginOutcome {
    Ok(String),
    Fail(String),
}

/// Mã hoá phần trăm cho tham số query (id đoạn chat có thể chứa ':' …)
pub fn enc(s: &str) -> String {
    let mut o = String::with_capacity(s.len() + 8);
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => o.push(b as char),
            _ => o.push_str(&format!("%{:02X}", b)),
        }
    }
    o
}
