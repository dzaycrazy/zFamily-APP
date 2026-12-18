//! Parser luồng `text/event-stream` kiểu server zFamily (xem API.md mục 2).
//!
//! Server chỉ gửi: dòng chú thích bắt đầu bằng ':' (đệm 2 KB đầu + `:hb` mỗi 15 giây) và các khung
//! `data: <json>` kết thúc bằng một dòng trống. Parser này cũng xử lý đủ chuẩn SSE: nhiều dòng `data:`
//! ghép bằng '\n', CRLF, khung bị cắt ở bất kỳ byte nào (kể cả giữa một ký tự UTF-8), trường lạ bị bỏ qua.

#[derive(Default)]
pub struct SseParser {
    buf: Vec<u8>,
    data: Vec<String>,
    has_data: bool,
    /// đã thấy ký tự '\r' ở cuối lần đưa vào trước (để "\r" + "\n" ở hai mảnh không thành hai dòng)
    pending_cr: bool,
}

/// Chặn khung khổng lồ (server không bao giờ gửi): quá ngưỡng thì bỏ khung đang dựng.
pub const MAX_FRAME: usize = 4 * 1024 * 1024;

impl SseParser {
    pub fn new() -> Self {
        Self::default()
    }

    /// Đưa thêm byte; trả về các khung `data` đã hoàn chỉnh (mỗi phần tử là payload của một sự kiện).
    pub fn feed(&mut self, bytes: &[u8]) -> Vec<String> {
        let mut out = Vec::new();
        for &b in bytes {
            if self.pending_cr {
                self.pending_cr = false;
                if b == b'\n' {
                    continue; // phần LF của CRLF đã được tính ở CR
                }
            }
            match b {
                b'\r' => {
                    self.pending_cr = true;
                    self.end_line(&mut out);
                }
                b'\n' => self.end_line(&mut out),
                _ => {
                    self.buf.push(b);
                    if self.buf.len() > MAX_FRAME {
                        self.buf.clear();
                        self.data.clear();
                        self.has_data = false;
                    }
                }
            }
        }
        out
    }

    fn end_line(&mut self, out: &mut Vec<String>) {
        let line = std::mem::take(&mut self.buf);
        if line.is_empty() {
            // dòng trống = hết khung
            if self.has_data {
                out.push(self.data.join("\n"));
            }
            self.data.clear();
            self.has_data = false;
            return;
        }
        if line[0] == b':' {
            return; // chú thích / nhịp tim
        }
        let (name, value) = match line.iter().position(|&c| c == b':') {
            Some(i) => {
                let mut v = &line[i + 1..];
                if v.first() == Some(&b' ') {
                    v = &v[1..];
                }
                (&line[..i], v)
            }
            None => (&line[..], &line[0..0]),
        };
        if name == b"data" {
            self.data.push(String::from_utf8_lossy(value).into_owned());
            self.has_data = true;
        }
        // event / id / retry: server zFamily không dùng, bỏ qua
    }
}

/// Phát hiện kết nối "chết lặng": server gửi `:hb` mỗi 15 giây, nên 35 giây không có byte nào = đứt.
pub struct Watchdog {
    last: i64,
    pub stall_ms: i64,
}

impl Watchdog {
    pub fn new(now_ms: i64) -> Self {
        Watchdog { last: now_ms, stall_ms: 35_000 }
    }
    pub fn on_bytes(&mut self, now_ms: i64) {
        self.last = now_ms;
    }
    pub fn stalled(&self, now_ms: i64) -> bool {
        now_ms - self.last >= self.stall_ms
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn all(chunks: &[&[u8]]) -> Vec<String> {
        let mut p = SseParser::new();
        chunks.iter().flat_map(|c| p.feed(c)).collect()
    }

    #[test]
    fn server_preamble_then_events() {
        let mut stream = Vec::new();
        stream.extend_from_slice(b"\n:");
        stream.extend(std::iter::repeat(b' ').take(2048));
        stream.extend_from_slice(b"\n\n:hb\n\ndata: {\"type\":\"message\"}\n\n:hb\n\ndata: {\"type\":\"seen\"}\n\n");
        assert_eq!(all(&[&stream]), vec!["{\"type\":\"message\"}", "{\"type\":\"seen\"}"]);
    }

    #[test]
    fn split_at_every_byte() {
        let s = "data: {\"t\":\"xin chào 😀\"}\n\n:hb\n\ndata: b\n\n".as_bytes();
        for cut in 0..=s.len() {
            let r = all(&[&s[..cut], &s[cut..]]);
            assert_eq!(r, vec!["{\"t\":\"xin chào 😀\"}", "b"], "cut={cut}");
        }
        let one_by_one: Vec<&[u8]> = s.chunks(1).collect();
        assert_eq!(all(&one_by_one).len(), 2);
    }

    #[test]
    fn crlf_and_split_crlf() {
        assert_eq!(all(&[b"data: a\r\n\r\ndata: b\r\n\r\n"]), vec!["a", "b"]);
        assert_eq!(all(&[b"data: a\r", b"\n\r", b"\ndata: b\n\n"]), vec!["a", "b"]);
        assert_eq!(all(&[b"data: a\r\rdata: b\r\r"]), vec!["a", "b"]);
    }

    #[test]
    fn multiline_and_fields() {
        assert_eq!(all(&[b"event: x\nid: 5\ndata: l1\ndata: l2\n\n"]), vec!["l1\nl2"]);
        assert_eq!(all(&[b"data:nosp\n\n"]), vec!["nosp"]);
        assert_eq!(all(&[b"data\n\n"]), vec![""]);
        assert!(all(&[b"retry: 10\n\n:c\n\n"]).is_empty());
    }

    #[test]
    fn incomplete_frame_waits() {
        let mut p = SseParser::new();
        assert!(p.feed(b"data: abc").is_empty());
        assert!(p.feed(b"\n").is_empty());
        assert_eq!(p.feed(b"\n"), vec!["abc"]);
    }

    #[test]
    fn oversize_frame_dropped_and_recovers() {
        let mut p = SseParser::new();
        let big = vec![b'x'; MAX_FRAME + 10];
        assert!(p.feed(&big).is_empty());
        assert_eq!(p.feed(b"\ndata: ok\n\n"), vec!["ok"]);
    }

    #[test]
    fn watchdog() {
        let mut w = Watchdog::new(1_000);
        assert!(!w.stalled(35_999));
        assert!(w.stalled(36_000));
        w.on_bytes(30_000);
        assert!(!w.stalled(64_999));
        assert!(w.stalled(65_000));
    }
}
