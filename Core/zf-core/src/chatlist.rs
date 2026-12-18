//! Danh sách đoạn chat: thứ tự, số chưa đọc, cập nhật khi có tin mới — khớp luật của server
//! (`computeConversationsFor` trong chat.js: ghim lên đầu, rồi `lastActivity` giảm dần).

use crate::types::{Conversation, Message};

#[derive(Default, Clone, Debug)]
pub struct ChatList {
    items: Vec<Conversation>,
}

fn order(a: &Conversation, b: &Conversation) -> std::cmp::Ordering {
    ((b.pinned_at != 0) as u8)
        .cmp(&((a.pinned_at != 0) as u8))
        .then(b.last_activity.cmp(&a.last_activity))
        .then(a.id.cmp(&b.id))
}

impl ChatList {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn items(&self) -> &[Conversation] {
        &self.items
    }

    pub fn get(&self, id: &str) -> Option<&Conversation> {
        self.items.iter().find(|c| c.id == id)
    }

    /// Thay toàn bộ bằng kết quả `GET /api/chat/conversations`.
    pub fn replace_all(&mut self, mut list: Vec<Conversation>) {
        list.sort_by(order);
        self.items = list;
    }

    pub fn remove(&mut self, id: &str) -> bool {
        let n = self.items.len();
        self.items.retain(|c| c.id != id);
        self.items.len() != n
    }

    pub fn total_unread(&self) -> u32 {
        self.items.iter().map(|c| c.unread + (c.marked_unread && c.unread == 0) as u32).sum()
    }

    /// Có tin mới. `is_open` = người dùng đang xem đoạn này (coi như đã đọc).
    /// Trả `Some(true)` nếu nên thông báo (tin từ người khác, đoạn không mở), `Some(false)` nếu chỉ cập nhật,
    /// `None` nếu đoạn chưa có trong danh sách (Kotlin cần tải lại danh sách).
    pub fn on_message(&mut self, m: &Message, me: &str, is_open: bool) -> Option<bool> {
        let c = self.items.iter_mut().find(|c| c.id == m.conversation_id)?;
        if m.time >= c.last_activity {
            c.last_activity = m.time;
            c.last_text = if m.deleted { String::new() } else { m.text.clone() };
        }
        let from_other = m.from != me && !m.system;
        let mut notify = false;
        if from_other && !is_open && !m.deleted {
            c.unread += 1;
            notify = true;
        }
        self.items.sort_by(order);
        Some(notify)
    }

    /// Người dùng (hoặc thiết bị khác của họ) đã xem đoạn → hết chưa đọc.
    pub fn on_seen(&mut self, cid: &str, user: &str, me: &str) -> bool {
        if user != me {
            return false;
        }
        match self.items.iter_mut().find(|c| c.id == cid) {
            Some(c) if c.unread != 0 || c.marked_unread => {
                c.unread = 0;
                c.marked_unread = false;
                true
            }
            _ => false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::types::ConvKind;

    fn c(id: &str, act: i64, pin: i64, unread: u32) -> Conversation {
        Conversation {
            id: id.into(),
            kind: ConvKind::Dm,
            name: id.into(),
            last_text: String::new(),
            last_activity: act,
            unread,
            pinned_at: pin,
            marked_unread: false,
        }
    }
    fn ids(l: &ChatList) -> Vec<&str> {
        l.items().iter().map(|c| c.id.as_str()).collect()
    }

    #[test]
    fn pinned_first_then_recent() {
        let mut l = ChatList::new();
        l.replace_all(vec![c("a", 10, 0, 0), c("b", 30, 0, 0), c("p", 5, 99, 0), c("d", 20, 0, 0)]);
        assert_eq!(ids(&l), ["p", "b", "d", "a"]);
    }

    #[test]
    fn new_message_bubbles_up_and_counts() {
        let mut l = ChatList::new();
        l.replace_all(vec![c("a", 10, 0, 0), c("b", 30, 0, 0)]);
        let m = Message::simple("m1", "a", "bob", "chào", 50);
        assert_eq!(l.on_message(&m, "alice", false), Some(true));
        assert_eq!(ids(&l), ["a", "b"]);
        assert_eq!(l.get("a").unwrap().unread, 1);
        assert_eq!(l.get("a").unwrap().last_text, "chào");
        // tin của chính mình: không tăng
        let mine = Message::simple("m2", "a", "alice", "ok", 60);
        assert_eq!(l.on_message(&mine, "alice", false), Some(false));
        assert_eq!(l.get("a").unwrap().unread, 1);
        // đoạn đang mở: không tăng, không thông báo
        let m3 = Message::simple("m3", "a", "bob", "x", 70);
        assert_eq!(l.on_message(&m3, "alice", true), Some(false));
        assert_eq!(l.get("a").unwrap().unread, 1);
        // đoạn lạ
        assert_eq!(l.on_message(&Message::simple("m4", "zzz", "bob", "x", 80), "alice", false), None);
    }

    #[test]
    fn system_and_old_messages() {
        let mut l = ChatList::new();
        l.replace_all(vec![c("a", 100, 0, 0)]);
        let mut sys = Message::simple("s", "a", "bob", "đã gọi", 120);
        sys.system = true;
        assert_eq!(l.on_message(&sys, "alice", false), Some(false));
        assert_eq!(l.get("a").unwrap().unread, 0);
        // tin cũ hơn lastActivity (đến trễ) không làm lùi bản xem trước
        l.on_message(&Message::simple("o", "a", "bob", "cũ", 50), "alice", false);
        assert_eq!(l.get("a").unwrap().last_text, "đã gọi");
    }

    #[test]
    fn seen_clears_only_for_me() {
        let mut l = ChatList::new();
        l.replace_all(vec![c("a", 10, 0, 3)]);
        assert!(!l.on_seen("a", "bob", "alice"));
        assert_eq!(l.total_unread(), 3);
        assert!(l.on_seen("a", "alice", "alice"));
        assert_eq!(l.total_unread(), 0);
        assert!(!l.on_seen("a", "alice", "alice"));
    }

    #[test]
    fn marked_unread_counts_one() {
        let mut l = ChatList::new();
        let mut x = c("a", 10, 0, 0);
        x.marked_unread = true;
        l.replace_all(vec![x]);
        assert_eq!(l.total_unread(), 1);
    }
}
