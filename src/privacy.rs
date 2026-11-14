//! Cài đặt RIÊNG TƯ (P4 · phần 1) — khớp `Server/Prefs/prefs-store.js` (SCHEMA) của máy chủ zfamily-v49_95.
//!
//! Chỉ dùng `std` → test được bằng `rustc --edition 2021 --test src/privacy.rs`.
//! Máy chủ là nơi CHỐT quyền (người khác nhắn / gọi / tìm / thấy trạng thái của mình hay không); app chỉ hiện và đổi giá trị.
//! Việc gọi API (`GET /api/prefs/me`, `POST /api/prefs/set {key,value}`) và hiện bảng chọn là của `app/privacy.rs`.

/// Giá trị 1 cài đặt: bật/tắt hoặc 1 trong vài chữ cố định (máy chủ chỉ nhận đúng các chữ này).
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Val {
    B(bool),
    S(&'static str),
}

/// Thứ tự dòng trong bảng + khoá gửi lên máy chủ.
pub const KEYS: [&str; 7] = ["showActivity", "showSeen", "showTyping", "allowMessages", "allowCalls", "findable", "allowRequests"];

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Privacy {
    pub show_activity: bool,
    pub show_seen: bool,
    pub show_typing: bool,
    /// `everyone` | `friends`
    pub allow_messages: &'static str,
    /// `everyone` | `friends` | `nobody`
    pub allow_calls: &'static str,
    pub findable: bool,
    pub allow_requests: bool,
}

impl Default for Privacy {
    /// Mặc định của máy chủ (`def` trong SCHEMA) — dùng khi chưa tải được hoặc máy chủ thiếu khoá.
    fn default() -> Self {
        Privacy { show_activity: true, show_seen: true, show_typing: true, allow_messages: "everyone", allow_calls: "everyone", findable: true, allow_requests: true }
    }
}

fn who_messages(s: &str) -> &'static str {
    if s == "friends" {
        "friends"
    } else {
        "everyone"
    }
}

fn who_calls(s: &str) -> &'static str {
    match s {
        "friends" => "friends",
        "nobody" => "nobody",
        _ => "everyone",
    }
}

impl Privacy {
    /// Nạp 1 giá trị từ máy chủ. Khoá lạ / sai kiểu → bỏ qua (máy chủ thêm khoá mới không làm app vỡ).
    pub fn set_bool(&mut self, key: &str, v: bool) {
        match key {
            "showActivity" => self.show_activity = v,
            "showSeen" => self.show_seen = v,
            "showTyping" => self.show_typing = v,
            "findable" => self.findable = v,
            "allowRequests" => self.allow_requests = v,
            _ => {}
        }
    }

    pub fn set_str(&mut self, key: &str, v: &str) {
        match key {
            "allowMessages" => self.allow_messages = who_messages(v),
            "allowCalls" => self.allow_calls = who_calls(v),
            _ => {}
        }
    }

    /// Giá trị KẾ TIẾP khi chạm dòng `key` (bật↔tắt; chữ thì xoay vòng). Khoá lạ → `None`.
    pub fn next(&self, key: &str) -> Option<Val> {
        Some(match key {
            "showActivity" => Val::B(!self.show_activity),
            "showSeen" => Val::B(!self.show_seen),
            "showTyping" => Val::B(!self.show_typing),
            "findable" => Val::B(!self.findable),
            "allowRequests" => Val::B(!self.allow_requests),
            "allowMessages" => Val::S(if self.allow_messages == "everyone" { "friends" } else { "everyone" }),
            "allowCalls" => Val::S(match self.allow_calls {
                "everyone" => "friends",
                "friends" => "nobody",
                _ => "everyone",
            }),
            _ => return None,
        })
    }

    /// Áp 1 giá trị đã được máy chủ nhận (dùng khi máy chủ không trả lại cả bảng `prefs`).
    pub fn apply(&mut self, key: &str, v: &Val) {
        match v {
            Val::B(b) => self.set_bool(key, *b),
            Val::S(s) => self.set_str(key, s),
        }
    }

    /// Chữ trên 1 dòng của bảng: "Tên  ·  giá trị".
    pub fn label(&self, key: &str) -> String {
        let onoff = |b: bool| if b { "Bật" } else { "Tắt" };
        let (name, val): (&str, &str) = match key {
            "showActivity" => ("Hiện trạng thái hoạt động", onoff(self.show_activity)),
            "showSeen" => ("Báo “Đã xem”", onoff(self.show_seen)),
            "showTyping" => ("Báo “đang soạn tin”", onoff(self.show_typing)),
            "allowMessages" => ("Ai được nhắn tin", if self.allow_messages == "friends" { "Chỉ bạn bè" } else { "Mọi người" }),
            "allowCalls" => (
                "Ai được gọi cho tôi",
                match self.allow_calls {
                    "friends" => "Chỉ bạn bè",
                    "nobody" => "Không ai",
                    _ => "Mọi người",
                },
            ),
            "findable" => ("Hiện khi người khác tìm / gợi ý", onoff(self.findable)),
            "allowRequests" => ("Nhận lời mời kết bạn", onoff(self.allow_requests)),
            _ => return String::new(),
        };
        format!("{}  ·  {}", name, val)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_khop_may_chu() {
        let p = Privacy::default();
        assert!(p.show_activity && p.show_seen && p.show_typing && p.findable && p.allow_requests);
        assert_eq!(p.allow_messages, "everyone");
        assert_eq!(p.allow_calls, "everyone");
    }

    #[test]
    fn moi_khoa_deu_co_chu_va_gia_tri_ke_tiep() {
        let p = Privacy::default();
        for k in KEYS {
            assert!(!p.label(k).is_empty(), "thiếu chữ cho {}", k);
            assert!(p.next(k).is_some(), "thiếu next cho {}", k);
        }
        assert!(p.next("khongco").is_none());
        assert_eq!(p.label("khongco"), "");
    }

    #[test]
    fn bat_tat() {
        let mut p = Privacy::default();
        assert_eq!(p.next("showSeen"), Some(Val::B(false)));
        p.set_bool("showSeen", false);
        assert_eq!(p.next("showSeen"), Some(Val::B(true)));
        assert_eq!(p.label("showSeen"), "Báo “Đã xem”  ·  Tắt");
    }

    #[test]
    fn apply_khop_set() {
        let mut p = Privacy::default();
        p.apply("findable", &Val::B(false));
        p.apply("allowCalls", &Val::S("nobody"));
        assert!(!p.findable);
        assert_eq!(p.allow_calls, "nobody");
    }

    #[test]
    fn xoay_vong_nguoi_nhan_tin() {
        let mut p = Privacy::default();
        assert_eq!(p.next("allowMessages"), Some(Val::S("friends")));
        p.set_str("allowMessages", "friends");
        assert_eq!(p.label("allowMessages"), "Ai được nhắn tin  ·  Chỉ bạn bè");
        assert_eq!(p.next("allowMessages"), Some(Val::S("everyone")));
    }

    #[test]
    fn xoay_vong_nguoi_goi_du_3_buoc() {
        let mut p = Privacy::default();
        let mut seen = vec![];
        for _ in 0..3 {
            match p.next("allowCalls") {
                Some(Val::S(s)) => {
                    seen.push(s);
                    p.set_str("allowCalls", s);
                }
                _ => panic!("allowCalls phải trả chữ"),
            }
        }
        assert_eq!(seen, vec!["friends", "nobody", "everyone"]);
        assert_eq!(p.label("allowCalls"), "Ai được gọi cho tôi  ·  Mọi người");
    }

    #[test]
    fn gia_tri_la_tu_may_chu_khong_lam_vo_app() {
        let mut p = Privacy::default();
        p.set_str("allowMessages", "hacker");
        p.set_str("allowCalls", "");
        p.set_bool("khoalạ", false);
        p.set_str("khoalạ", "x");
        assert_eq!(p, Privacy::default());
        p.set_str("allowCalls", "nobody");
        assert_eq!(p.label("allowCalls"), "Ai được gọi cho tôi  ·  Không ai");
    }
}
