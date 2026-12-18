//! Máy trạng thái đồng bộ: gom danh sách đoạn chat, dòng tin từng đoạn, đoạn đang mở, và quyết định
//! Kotlin phải tải lại gì khi có sự kiện SSE hoặc khi nối lại (SSE không phát lại sự kiện bị lỡ — API.md mục 2).

use std::collections::HashMap;

use crate::chatlist::ChatList;
use crate::timeline::Timeline;
use crate::types::{Conversation, Effect, Event, Message};

/// Số tin tải mỗi trang khi mở đoạn / cuộn lên.
pub const PAGE: u32 = 50;

pub struct Sync {
    me: String,
    pub list: ChatList,
    timelines: HashMap<String, Timeline>,
    open: Option<String>,
    /// SSE đang nối? Khi đứt thì danh sách có thể cũ.
    connected: bool,
    /// danh sách chưa tải lần nào / đã cũ → tải lại ở lần nối tới
    list_stale: bool,
}

impl Sync {
    pub fn new(me: &str) -> Self {
        Sync {
            me: me.to_string(),
            list: ChatList::new(),
            timelines: HashMap::new(),
            open: None,
            connected: false,
            list_stale: true,
        }
    }

    pub fn me(&self) -> &str {
        &self.me
    }

    pub fn is_connected(&self) -> bool {
        self.connected
    }

    pub fn open_conversation(&self) -> Option<&str> {
        self.open.as_deref()
    }

    pub fn timeline(&self, cid: &str) -> Option<&Timeline> {
        self.timelines.get(cid)
    }

    fn tl(&mut self, cid: &str) -> &mut Timeline {
        self.timelines.entry(cid.to_string()).or_default()
    }

    /// SSE vừa nối (lần đầu hoặc nối lại). Có thể đã lỡ sự kiện → tải lại danh sách và đoạn đang mở.
    pub fn on_connected(&mut self) -> Vec<Effect> {
        self.connected = true;
        let mut fx = Vec::new();
        if self.list_stale {
            fx.push(Effect::RefetchConversations);
            self.list_stale = false;
        }
        // luôn tải lại: lần nối đầu list_stale đã true, các lần sau là nối lại sau khi đứt
        if !fx.contains(&Effect::RefetchConversations) {
            fx.push(Effect::RefetchConversations);
        }
        if let Some(cid) = self.open.clone() {
            fx.push(Effect::RefetchMessages { conversation_id: cid });
        }
        fx
    }

    pub fn on_disconnected(&mut self) {
        self.connected = false;
        self.list_stale = true;
    }

    /// Người dùng mở một đoạn. Có sẵn cache thì giao diện vẽ ngay, và vẫn tải trang mới nhất để cập nhật.
    pub fn open(&mut self, cid: &str) -> Vec<Effect> {
        self.open = Some(cid.to_string());
        self.tl(cid);
        let mut fx = vec![Effect::RefetchMessages { conversation_id: cid.to_string() }];
        if self.list.on_seen(cid, &self.me.clone(), &self.me.clone()) {
            fx.push(Effect::ChatListChanged);
        }
        fx
    }

    pub fn close(&mut self) {
        self.open = None;
    }

    /// Kết quả `GET /api/conversations`.
    pub fn on_conversations(&mut self, list: Vec<Conversation>) -> Vec<Effect> {
        self.list.replace_all(list);
        self.list_stale = false;
        vec![Effect::ChatListChanged]
    }

    /// Kết quả `GET /api/chat/messages?limit=…`. `older` = trang cuộn lên (có `before`).
    pub fn on_messages_page(&mut self, cid: &str, page: Vec<Message>, has_more: bool, older: bool) -> Vec<Effect> {
        let t = self.tl(cid);
        if !older {
            t.reconcile_tail(&page);
        }
        t.merge_page(page, has_more, older);
        vec![Effect::TimelineChanged { conversation_id: cid.to_string() }]
    }

    pub fn apply(&mut self, ev: Event) -> Vec<Effect> {
        let mut fx = Vec::new();
        match ev {
            Event::MessageNew(m) => {
                let cid = m.conversation_id.clone();
                let is_open = self.open.as_deref() == Some(cid.as_str());
                if self.timelines.contains_key(&cid) && self.tl(&cid).upsert(m.clone()) {
                    fx.push(Effect::TimelineChanged { conversation_id: cid.clone() });
                }
                match self.list.on_message(&m, &self.me.clone(), is_open) {
                    Some(notify) => {
                        fx.push(Effect::ChatListChanged);
                        if notify {
                            fx.push(Effect::Notify { conversation_id: cid, message_id: m.id });
                        }
                    }
                    // đoạn chưa có trong danh sách (vd. ai đó mở DM mới với mình)
                    None => fx.push(Effect::RefetchConversations),
                }
            }
            Event::MessageUpdate(m) => {
                let cid = m.conversation_id.clone();
                if let Some(t) = self.timelines.get_mut(&cid) {
                    if t.upsert(m.clone()) {
                        fx.push(Effect::TimelineChanged { conversation_id: cid.clone() });
                    }
                }
                // xoá tin cuối → bản xem trước đổi
                if m.deleted {
                    fx.push(Effect::RefetchConversations);
                }
            }
            Event::MessageHidden { conversation_id, id } => {
                if let Some(t) = self.timelines.get_mut(&conversation_id) {
                    if t.remove(&id) {
                        fx.push(Effect::TimelineChanged { conversation_id: conversation_id.clone() });
                    }
                }
                fx.push(Effect::RefetchConversations);
            }
            Event::Seen { conversation_id, user, .. } => {
                if self.list.on_seen(&conversation_id, &user, &self.me.clone()) {
                    fx.push(Effect::ChatListChanged);
                }
                // người khác xem: giao diện cần vẽ lại dấu "đã xem" của dòng tin
                if user != self.me && self.timelines.contains_key(&conversation_id) {
                    fx.push(Effect::TimelineChanged { conversation_id });
                }
            }
            Event::ConversationNew => fx.push(Effect::RefetchConversations),
            Event::ConversationUpdate { conversation_id } => {
                fx.push(Effect::RefetchConversations);
                if self.open.as_deref() == Some(conversation_id.as_str()) {
                    fx.push(Effect::RefetchMessages { conversation_id });
                }
            }
            Event::ConversationRemoved { conversation_id } => {
                self.timelines.remove(&conversation_id);
                if self.open.as_deref() == Some(conversation_id.as_str()) {
                    self.open = None;
                }
                if self.list.remove(&conversation_id) {
                    fx.push(Effect::ChatListChanged);
                }
            }
            Event::Presence { user, status } => fx.push(Effect::PresenceChanged { user, status }),
            Event::Unknown => {}
        }
        fx
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::types::ConvKind;

    fn conv(id: &str, act: i64) -> Conversation {
        Conversation {
            id: id.into(),
            kind: ConvKind::Dm,
            name: id.into(),
            last_text: String::new(),
            last_activity: act,
            unread: 0,
            pinned_at: 0,
            marked_unread: false,
        }
    }
    fn msg(id: &str, cid: &str, from: &str, t: i64) -> Message {
        Message::simple(id, cid, from, id, t)
    }

    #[test]
    fn first_connect_loads_list_and_open_chat() {
        let mut s = Sync::new("alice");
        assert_eq!(s.on_connected(), vec![Effect::RefetchConversations]);
        s.open("c1");
        assert_eq!(
            s.on_connected(),
            vec![Effect::RefetchConversations, Effect::RefetchMessages { conversation_id: "c1".into() }]
        );
    }

    #[test]
    fn reconnect_refetches_because_sse_has_no_replay() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        s.on_connected();
        s.open("c1");
        s.on_disconnected();
        assert!(!s.is_connected());
        let fx = s.on_connected();
        assert!(fx.contains(&Effect::RefetchConversations));
        assert!(fx.contains(&Effect::RefetchMessages { conversation_id: "c1".into() }));
    }

    #[test]
    fn incoming_message_in_closed_chat_notifies_and_counts() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1), conv("c2", 2)]);
        let fx = s.apply(Event::MessageNew(msg("m1", "c1", "bob", 10)));
        assert!(fx.contains(&Effect::ChatListChanged));
        assert!(fx.contains(&Effect::Notify { conversation_id: "c1".into(), message_id: "m1".into() }));
        assert_eq!(s.list.get("c1").unwrap().unread, 1);
        assert_eq!(s.list.items()[0].id, "c1", "đoạn có tin mới lên đầu");
    }

    #[test]
    fn open_chat_receives_without_notify_and_marks_read() {
        let mut s = Sync::new("alice");
        let mut c = conv("c1", 1);
        c.unread = 4;
        s.on_conversations(vec![c]);
        let fx = s.open("c1");
        assert!(fx.contains(&Effect::RefetchMessages { conversation_id: "c1".into() }));
        assert_eq!(s.list.get("c1").unwrap().unread, 0);
        s.on_messages_page("c1", vec![msg("m0", "c1", "bob", 5)], false, false);
        let fx = s.apply(Event::MessageNew(msg("m1", "c1", "bob", 10)));
        assert!(fx.contains(&Effect::TimelineChanged { conversation_id: "c1".into() }));
        assert!(!fx.iter().any(|e| matches!(e, Effect::Notify { .. })));
        assert_eq!(s.timeline("c1").unwrap().len(), 2);
        assert_eq!(s.list.get("c1").unwrap().unread, 0);
    }

    #[test]
    fn unknown_conversation_triggers_list_refetch() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        let fx = s.apply(Event::MessageNew(msg("m1", "new", "bob", 10)));
        assert_eq!(fx, vec![Effect::RefetchConversations]);
    }

    #[test]
    fn echo_of_my_own_message_is_idempotent() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        s.open("c1");
        s.on_messages_page("c1", vec![], false, false);
        // phản hồi HTTP và SSE cùng mang một tin → chỉ một bản
        s.apply(Event::MessageNew(msg("m1", "c1", "alice", 10)));
        s.apply(Event::MessageNew(msg("m1", "c1", "alice", 10)));
        assert_eq!(s.timeline("c1").unwrap().len(), 1);
        assert_eq!(s.list.get("c1").unwrap().unread, 0);
    }

    #[test]
    fn edit_delete_react_replace_by_id() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        s.open("c1");
        s.on_messages_page("c1", vec![msg("m1", "c1", "bob", 10)], false, false);
        let mut e = msg("m1", "c1", "bob", 10);
        e.text = "đã sửa".into();
        s.apply(Event::MessageUpdate(e));
        assert_eq!(s.timeline("c1").unwrap().get("m1").unwrap().text, "đã sửa");
        let mut d = msg("m1", "c1", "bob", 10);
        d.deleted = true;
        let fx = s.apply(Event::MessageUpdate(d));
        assert!(s.timeline("c1").unwrap().get("m1").unwrap().deleted);
        assert!(fx.contains(&Effect::RefetchConversations));
    }

    #[test]
    fn seen_from_other_device_clears_badge() {
        let mut s = Sync::new("alice");
        let mut c = conv("c1", 1);
        c.unread = 2;
        s.on_conversations(vec![c]);
        let fx = s.apply(Event::Seen { conversation_id: "c1".into(), user: "alice".into(), time: 9 });
        assert!(fx.contains(&Effect::ChatListChanged));
        assert_eq!(s.list.get("c1").unwrap().unread, 0);
    }

    #[test]
    fn removed_conversation_closes_it() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        s.open("c1");
        s.apply(Event::ConversationRemoved { conversation_id: "c1".into() });
        assert!(s.open_conversation().is_none());
        assert!(s.list.get("c1").is_none());
        assert!(s.timeline("c1").is_none());
    }

    #[test]
    fn reconnect_page_drops_ghost_messages() {
        let mut s = Sync::new("alice");
        s.on_conversations(vec![conv("c1", 1)]);
        s.open("c1");
        s.on_messages_page("c1", vec![msg("a", "c1", "bob", 10), msg("b", "c1", "bob", 20), msg("c", "c1", "bob", 30)], false, false);
        // trong lúc đứt, bob xoá tin "b"; trang mới nhất chỉ còn a,c
        s.on_messages_page("c1", vec![msg("a", "c1", "bob", 10), msg("c", "c1", "bob", 30)], false, false);
        let ids: Vec<_> = s.timeline("c1").unwrap().messages().iter().map(|m| m.id.clone()).collect();
        assert_eq!(ids, ["a", "c"]);
    }

    #[test]
    fn unknown_event_ignored() {
        let mut s = Sync::new("alice");
        assert!(s.apply(Event::Unknown).is_empty());
    }
}
