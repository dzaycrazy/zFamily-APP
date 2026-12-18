//! Kiểu dữ liệu dùng chung. Chỉ có dữ liệu thuần (không lifetime, không trait object) để sau này
//! UniFFI ánh xạ thẳng sang Kotlin data class.

use std::collections::BTreeMap;

/// Một tin nhắn như server gửi (`/api/chat/messages`, SSE `message`/`message_update`).
/// Kotlin parse JSON rồi điền các trường lõi cần cho sắp xếp/đếm; `raw` giữ nguyên JSON để giao diện
/// vẽ phần còn lại (ảnh, tệp, trả lời, vị trí…) mà lõi không cần biết.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Message {
    pub id: String,
    pub conversation_id: String,
    pub from: String,
    pub text: String,
    pub time: i64,
    pub deleted: bool,
    /// tin hệ thống / cuộc gọi: không tính vào số chưa đọc
    pub system: bool,
    /// user -> emoji
    pub reactions: BTreeMap<String, String>,
    pub raw: String,
}

impl Message {
    pub fn simple(id: &str, cid: &str, from: &str, text: &str, time: i64) -> Self {
        Message {
            id: id.into(),
            conversation_id: cid.into(),
            from: from.into(),
            text: text.into(),
            time,
            deleted: false,
            system: false,
            reactions: BTreeMap::new(),
            raw: String::new(),
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ConvKind {
    Dm,
    Group,
    Ai,
    /// đoạn chính thức của zFamily: chỉ đọc
    Official,
}

impl ConvKind {
    pub fn parse(s: &str) -> Option<ConvKind> {
        match s {
            "dm" => Some(ConvKind::Dm),
            "group" => Some(ConvKind::Group),
            "ai" => Some(ConvKind::Ai),
            "official" => Some(ConvKind::Official),
            _ => None,
        }
    }
    pub fn read_only(self) -> bool {
        self == ConvKind::Official
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Conversation {
    pub id: String,
    pub kind: ConvKind,
    pub name: String,
    pub last_text: String,
    pub last_activity: i64,
    pub unread: u32,
    /// 0 = không ghim; còn lại là thời điểm ghim
    pub pinned_at: i64,
    pub marked_unread: bool,
}

/// Sự kiện thời gian thực đã được Kotlin parse từ một dòng `data: {...}` của SSE.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Event {
    MessageNew(Message),
    /// sửa / xoá / cảm xúc: luôn mang cả tin, thay thế theo `id`
    MessageUpdate(Message),
    MessageHidden { conversation_id: String, id: String },
    Seen { conversation_id: String, user: String, time: i64 },
    ConversationNew,
    ConversationUpdate { conversation_id: String },
    ConversationRemoved { conversation_id: String },
    Presence { user: String, status: String },
    /// `type` lạ: bỏ qua
    Unknown,
}

/// Việc Kotlin phải làm tiếp sau khi lõi xử lý một sự kiện.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Effect {
    RefetchConversations,
    /// tải lại một đoạn (GET /api/chat/messages?conversationId=...&limit=...)
    RefetchMessages { conversation_id: String },
    /// báo cho giao diện: có thay đổi ở danh sách / đoạn này (để vẽ lại)
    ChatListChanged,
    TimelineChanged { conversation_id: String },
    /// tin mới từ người khác trong đoạn không mở: Kotlin có thể rung / hiện thông báo
    Notify { conversation_id: String, message_id: String },
    PresenceChanged { user: String, status: String },
}
