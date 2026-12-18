//! Dòng tin nhắn của MỘT đoạn chat: gộp trang tải về + sự kiện thời gian thực, không trùng, đúng thứ tự.

use crate::types::Message;

#[derive(Default, Clone, Debug)]
pub struct Timeline {
    /// tăng dần theo (time, id)
    msgs: Vec<Message>,
    /// còn tin cũ hơn trên server (từ `hasMore` của trang cũ nhất đã tải)
    pub has_more_before: bool,
    /// đã tải ít nhất một trang
    pub loaded: bool,
}

impl Timeline {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn messages(&self) -> &[Message] {
        &self.msgs
    }

    pub fn len(&self) -> usize {
        self.msgs.len()
    }

    pub fn is_empty(&self) -> bool {
        self.msgs.is_empty()
    }

    pub fn get(&self, id: &str) -> Option<&Message> {
        self.msgs.iter().find(|m| m.id == id)
    }

    /// `before` cho lần cuộn lên kế tiếp = time của tin cũ nhất đang có
    pub fn oldest_time(&self) -> Option<i64> {
        self.msgs.first().map(|m| m.time)
    }

    fn key(m: &Message) -> (i64, &str) {
        (m.time, m.id.as_str())
    }

    /// Thêm hoặc thay theo `id`. Trả true nếu có gì đổi.
    pub fn upsert(&mut self, m: Message) -> bool {
        if let Some(i) = self.msgs.iter().position(|x| x.id == m.id) {
            if self.msgs[i] == m {
                return false;
            }
            if self.msgs[i].time == m.time {
                self.msgs[i] = m;
                return true;
            }
            self.msgs.remove(i);
        }
        let at = self.msgs.partition_point(|x| Self::key(x) < Self::key(&m));
        self.msgs.insert(at, m);
        true
    }

    /// Gộp một trang tải về. `older` = trang cũ hơn (cuộn lên): giữ `has_more_before` theo trang này.
    /// `!older` = trang mới nhất (mở đoạn / nối lại): chỉ đặt `has_more_before` khi chưa có tin nào trước đó.
    pub fn merge_page(&mut self, page: Vec<Message>, has_more: bool, older: bool) -> bool {
        let first_load = !self.loaded || self.msgs.is_empty();
        let mut changed = false;
        for m in page {
            changed |= self.upsert(m);
        }
        if older || first_load {
            self.has_more_before = has_more;
        }
        self.loaded = true;
        changed
    }

    /// Sau khi nối lại SSE, trang mới nhất thay thế phần đuôi: tin đã bị xoá phía server (không còn trong
    /// trang) và nằm trong khoảng thời gian của trang thì bỏ đi, để không giữ "tin ma".
    pub fn reconcile_tail(&mut self, page: &[Message]) -> bool {
        let Some(lo) = page.iter().map(|m| m.time).min() else { return false };
        let before = self.msgs.len();
        self.msgs.retain(|m| m.time < lo || page.iter().any(|p| p.id == m.id));
        self.msgs.len() != before
    }

    pub fn remove(&mut self, id: &str) -> bool {
        let before = self.msgs.len();
        self.msgs.retain(|m| m.id != id);
        self.msgs.len() != before
    }

    pub fn last(&self) -> Option<&Message> {
        self.msgs.last()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn m(id: &str, t: i64) -> Message {
        Message::simple(id, "c", "a", id, t)
    }
    fn ids(t: &Timeline) -> Vec<&str> {
        t.messages().iter().map(|m| m.id.as_str()).collect()
    }

    #[test]
    fn keeps_order_and_dedupes() {
        let mut t = Timeline::new();
        assert!(t.upsert(m("b", 20)));
        assert!(t.upsert(m("a", 10)));
        assert!(t.upsert(m("c", 30)));
        assert!(!t.upsert(m("b", 20)));
        assert_eq!(ids(&t), ["a", "b", "c"]);
        let mut e = m("b", 20);
        e.text = "sửa".into();
        assert!(t.upsert(e));
        assert_eq!(t.get("b").unwrap().text, "sửa");
        assert_eq!(t.len(), 3);
    }

    #[test]
    fn same_time_ordered_by_id() {
        let mut t = Timeline::new();
        t.upsert(m("z", 5));
        t.upsert(m("y", 5));
        assert_eq!(ids(&t), ["y", "z"]);
    }

    #[test]
    fn paging_up() {
        let mut t = Timeline::new();
        assert!(t.merge_page(vec![m("e", 50), m("f", 60)], true, false));
        assert!(t.has_more_before);
        assert_eq!(t.oldest_time(), Some(50));
        assert!(t.merge_page(vec![m("c", 30), m("d", 40)], true, true));
        assert!(t.merge_page(vec![m("a", 10), m("b", 20)], false, true));
        assert!(!t.has_more_before);
        assert_eq!(ids(&t), ["a", "b", "c", "d", "e", "f"]);
    }

    #[test]
    fn reload_latest_does_not_reset_has_more() {
        let mut t = Timeline::new();
        t.merge_page(vec![m("c", 30)], true, false);
        t.merge_page(vec![m("a", 10)], false, true); // cuộn tới đầu
        assert!(!t.has_more_before);
        t.merge_page(vec![m("c", 30), m("d", 40)], true, false); // tải lại trang mới nhất
        assert!(!t.has_more_before, "không được bật lại has_more khi tải lại đuôi");
    }

    #[test]
    fn reconcile_drops_server_deleted() {
        let mut t = Timeline::new();
        t.merge_page(vec![m("a", 10), m("b", 20), m("c", 30), m("d", 40)], false, false);
        // server giờ chỉ trả trang c,d (đoạn 25..): b không còn nhưng nằm TRƯỚC khoảng → giữ; thêm "x" cũ hơn
        let page = vec![m("c", 30), m("d", 40)];
        assert!(!t.reconcile_tail(&page));
        // một tin nằm trong khoảng mà trang không có → bỏ
        t.upsert(m("ghost", 35));
        assert!(t.reconcile_tail(&page));
        assert_eq!(ids(&t), ["a", "b", "c", "d"]);
    }

    #[test]
    fn time_change_moves_message() {
        let mut t = Timeline::new();
        t.upsert(m("a", 10));
        t.upsert(m("b", 20));
        t.upsert(m("a", 30));
        assert_eq!(ids(&t), ["b", "a"]);
    }
}
