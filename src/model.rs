//! Kiểu dữ liệu khớp JSON của máy chủ. Mọi trường đều tuỳ chọn (#[serde(default)]) và các trường
//! hình dạng không chắc chắn để ở dạng `Value` — để máy chủ thêm/bớt trường không làm app vỡ.
use serde::{Deserialize, Deserializer};
use serde_json::Value;

/// Chuỗi nhưng chấp nhận `null`
fn nz<'de, D: Deserializer<'de>>(d: D) -> Result<String, D::Error> {
    Ok(Option::<String>::deserialize(d)?.unwrap_or_default())
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct LastMsg {
    #[serde(deserialize_with = "nz")]
    pub text: String,
    pub has_image: bool,
    pub has_file: bool,
    pub has_video: bool,
    pub att_count: i64,
    pub has_voice: bool,
    /// Tin vị trí (server v49.88): `{kind:"pin"|"live", lat, lon, …}`
    pub location: Option<Value>,
    pub call: Option<Value>,
    pub group_call: Option<Value>,
    #[serde(deserialize_with = "nz")]
    pub from: String,
    pub time: i64,
    pub deleted: bool,
    pub official_title: Option<String>,
    /// Tin hệ thống (đổi tên nhóm, thêm/xoá thành viên…): `{kind, target?, targets?, name?, …}`
    pub system: Option<Value>,
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct Conv {
    #[serde(deserialize_with = "nz")]
    pub id: String,
    #[serde(rename = "type", deserialize_with = "nz")]
    pub kind: String,
    pub name: Option<String>,
    pub members: Vec<String>,
    pub last_message: Option<LastMsg>,
    pub last_activity: i64,
    pub unread_count: i64,
    pub pinned_at: i64,
    pub marked_unread: bool,
    pub avatar_url: Option<String>,
    pub perms: Option<Value>,
    /// Chủ nhóm / phó nhóm / cài đặt nhóm / danh sách bị chặn — máy chủ (`enrichConv`) chỉ điền cho nhóm
    pub owner: Option<String>,
    pub admins: Option<Vec<String>>,
    pub settings: Option<Value>,
    pub banned: Option<Vec<String>>,
    /// v42 — panel Thông tin: biệt danh `{user: tên}` · tin đã ghim `[{id, by, time}]` · nền chung `{kind, preset?, v, by}` ·
    /// tuỳ chọn riêng `{mutedUntil, hideSeen, …}` · tin tự huỷ `{seconds, since}` · AI trong nhóm `{enabled, muted}` · AI bị chặn vĩnh viễn
    pub nicknames: Option<Value>,
    pub pinned: Option<Vec<Value>>,
    pub theme: Option<Value>,
    pub prefs: Option<Value>,
    pub disappear: Option<Value>,
    pub ai: Option<Value>,
    pub ai_blocked: bool,
}

impl Conv {
    /// Quyền của CHÍNH MÌNH trong đoạn chat này (`perms.editInfo|send|add|admin|owner`)
    pub fn perm(&self, key: &str) -> bool {
        self.perms.as_ref().and_then(|p| p.get(key)).and_then(|v| v.as_bool()).unwrap_or(false)
    }

    /// Vai trò của `user` trong nhóm: "owner" · "admin" · "" (thành viên thường)
    pub fn role_of(&self, user: &str) -> &'static str {
        if self.owner.as_deref() == Some(user) {
            "owner"
        } else if self.admins.as_ref().map(|a| a.iter().any(|x| x == user)).unwrap_or(false) {
            "admin"
        } else {
            ""
        }
    }

    /// Biệt danh của `user` trong đoạn chat này (chung cho mọi người), rỗng = chưa đặt
    pub fn nickname_of(&self, user: &str) -> Option<String> {
        self.nicknames.as_ref().and_then(|n| n.get(user)).and_then(|v| v.as_str()).filter(|s| !s.is_empty()).map(|s| s.to_string())
    }

    /// Mình đang tắt thông báo đoạn này đến mốc nào (ms): 0 = không tắt · -1 = cho đến khi bật lại
    pub fn muted_until(&self) -> i64 {
        self.prefs.as_ref().and_then(|p| p.get("mutedUntil")).and_then(|v| v.as_i64()).unwrap_or(0)
    }

    /// Đang tắt thông báo ở thời điểm `now_ms` không
    pub fn is_muted(&self, now_ms: i64) -> bool {
        let m = self.muted_until();
        m == -1 || m > now_ms
    }

    /// Số giây tin nhắn tự huỷ (0 = tắt)
    pub fn disappear_secs(&self) -> i64 {
        self.disappear.as_ref().and_then(|d| d.get("seconds")).and_then(|v| v.as_i64()).unwrap_or(0)
    }

    /// Nền chung dạng màu sẵn có → khoá (midnight, ocean…); nền ảnh / không có nền → None
    pub fn theme_preset(&self) -> Option<String> {
        let t = self.theme.as_ref()?;
        if t.get("kind").and_then(|v| v.as_str()) != Some("preset") {
            return None;
        }
        t.get("preset").and_then(|v| v.as_str()).map(|s| s.to_string())
    }

    /// Nền chung là ảnh tải lên
    pub fn theme_is_image(&self) -> bool {
        self.theme.as_ref().and_then(|t| t.get("kind")).and_then(|v| v.as_str()) == Some("image")
    }

    /// AI đang ở trong nhóm
    pub fn ai_enabled(&self) -> bool {
        self.ai.as_ref().and_then(|a| a.get("enabled")).and_then(|v| v.as_bool()).unwrap_or(false)
    }

    /// Có được phép gửi tin không (đoạn "zFamily ✓" chỉ đọc; nhóm có thể hạn chế quyền)
    pub fn can_send(&self) -> bool {
        if self.kind == "official" {
            return false;
        }
        self.perms
            .as_ref()
            .and_then(|p| p.get("send"))
            .and_then(|v| v.as_bool())
            .unwrap_or(true)
    }
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct Msg {
    #[serde(deserialize_with = "nz")]
    pub id: String,
    #[serde(deserialize_with = "nz")]
    pub conversation_id: String,
    #[serde(deserialize_with = "nz")]
    pub from: String,
    #[serde(deserialize_with = "nz")]
    pub text: String,
    pub time: i64,
    pub image_id: Option<String>,
    pub file: Option<Value>,
    pub voice: Option<Value>,
    pub atts: Option<Value>,
    pub call: Option<Value>,
    pub group_call: Option<Value>,
    pub system: Option<Value>,
    pub deleted: bool,
    /// Tin vị trí (server v49.88): ghim `{kind:"pin", lat, lon, acc}` hoặc trực tiếp `{kind:"live", …, expiresAt, endedAt}`
    pub location: Option<Value>,
    /// Ảnh xem-một-lần đã bị mở/xoá — máy chủ đặt `expired: true`
    pub expired: bool,
    /// Ảnh xem-một-lần (chưa mở): KHÔNG cho tải xuống (máy chủ cũng xoá ngay sau lần xem đầu)
    pub view_once: bool,
    pub edited_at: Option<i64>,
    pub reply_to: Option<Value>,
    /// v44 (P3 phần 11): tin này là lời trả lời 1 Story — `{id, owner, type}` (ảnh chụp nhanh do máy chủ lưu)
    pub story_reply: Option<Value>,
    /// v44 (P3 phần 12): tin này là lời trả lời 1 Ghi chú — `{id, owner, text, music?{title, artist}}`
    pub status_reply: Option<Value>,
    pub reactions: Option<Value>,
}

/// Một món của tin nhắn có thể tải xuống (ảnh gốc · video · tệp)
#[derive(Clone, Debug, PartialEq)]
pub struct DlItem {
    /// `img` | `video` | `file`
    pub k: String,
    pub id: String,
    pub name: String,
    pub size: u64,
    pub mime: String,
}

impl Msg {
    /// Khung trích dẫn (1–2 dòng) khi tin là lời trả lời Story / Ghi chú — `None` nếu không phải. `me` = username đang dùng app,
    /// `name` đổi username → tên hiển thị. Câu chữ nằm ở `quote.rs` (có test).
    pub fn story_note_quote(&self, me: &str, name: &dyn Fn(&str) -> String) -> Option<String> {
        use crate::quote::{self, Target};
        let sv = |v: &Value, key: &str| v.get(key).and_then(|x| x.as_str()).unwrap_or("").to_string();
        if let Some(sr) = &self.story_reply {
            let owner = sv(sr, "owner");
            if owner.is_empty() {
                return None;
            }
            let head = quote::head(Target::Story, &self.from, &owner, me, name);
            return Some(quote::compose(head, Some(quote::story_body(&sv(sr, "type")))));
        }
        if let Some(sr) = &self.status_reply {
            let owner = sv(sr, "owner");
            if owner.is_empty() {
                return None;
            }
            let head = quote::head(Target::Note, &self.from, &owner, me, name);
            let (title, artist) = match sr.get("music") {
                Some(m) => (sv(m, "title"), sv(m, "artist")),
                None => (String::new(), String::new()),
            };
            return Some(quote::compose(head, quote::note_body(&sv(sr, "text"), &title, &artist)));
        }
        None
    }

    /// Các món có thể tải xuống. **KHÔNG BAO GIỜ gồm tin nhắn thoại** (`voice` bị bỏ qua hoàn toàn);
    /// tin đã thu hồi và ảnh xem-một-lần cũng không có món nào. Tệp âm thanh gửi dạng TỆP (mp3…) vẫn tính.
    pub fn downloadables(&self) -> Vec<DlItem> {
        if self.deleted || self.view_once {
            return Vec::new();
        }
        let sv = |v: &Value, key: &str| v.get(key).and_then(|x| x.as_str()).unwrap_or("").to_string();
        let mut out: Vec<DlItem> = Vec::new();
        if let Some(a) = self.atts.as_ref().and_then(|a| a.as_array()) {
            for it in a {
                let k = sv(it, "k");
                let id = sv(it, "id");
                if id.is_empty() || !matches!(k.as_str(), "img" | "video" | "file") {
                    continue;
                }
                out.push(DlItem { k, id, name: sv(it, "name"), size: it.get("size").and_then(|x| x.as_u64()).unwrap_or(0), mime: sv(it, "mime") });
            }
        }
        if out.is_empty() {
            if let Some(id) = self.image_id.as_ref().filter(|s| !s.is_empty() && !self.expired) {
                out.push(DlItem { k: "img".into(), id: id.clone(), name: String::new(), size: 0, mime: String::new() });
            }
            if let Some(f) = &self.file {
                let id = sv(f, "id");
                if !id.is_empty() {
                    out.push(DlItem { k: "file".into(), id, name: sv(f, "name"), size: f.get("size").and_then(|x| x.as_u64()).unwrap_or(0), mime: sv(f, "mime") });
                }
            }
        }
        out
    }

    /// Id các ảnh của tin (ảnh đơn `imageId` hoặc các món k:"img" trong `atts`)
    pub fn image_ids(&self) -> Vec<String> {
        let mut v: Vec<String> = Vec::new();
        if let Some(a) = self.atts.as_ref().and_then(|a| a.as_array()) {
            for it in a {
                if it.get("k").and_then(|x| x.as_str()) == Some("img") {
                    if let Some(id) = it.get("id").and_then(|x| x.as_str()) {
                        if !id.is_empty() {
                            v.push(id.to_string());
                        }
                    }
                }
            }
        }
        if v.is_empty() {
            if let Some(id) = self.image_id.as_ref().filter(|s| !s.is_empty()) {
                v.push(id.clone());
            }
        }
        v
    }

    /// Nhãn cho phần đính kèm KHÔNG phải ảnh (ảnh được vẽ thẳng trong bong bóng)
    pub fn attachment_label(&self) -> String {
        if let Some(v) = &self.voice {
            let d = v.get("duration").and_then(|x| x.as_f64()).unwrap_or(0.0);
            return format!("Tin nhắn thoại {}", crate::fmt::duration(d));
        }
        if let Some(a) = self.atts.as_ref().and_then(|a| a.as_array()) {
            if !a.is_empty() {
                let kind = |k: &str| a.iter().filter(|x| x.get("k").and_then(|y| y.as_str()) == Some(k)).count();
                let mut parts: Vec<String> = Vec::new();
                if kind("video") > 0 {
                    parts.push(format!("{} video", kind("video")));
                }
                if kind("file") > 0 {
                    parts.push(format!("{} tệp", kind("file")));
                }
                return parts.join(" · ");
            }
        }
        if self.image_id.is_some() {
            return String::new();
        }
        if let Some(f) = &self.file {
            let n = f.get("name").and_then(|x| x.as_str()).unwrap_or("tệp");
            return format!("Tệp: {}", n);
        }
        if let Some(l) = &self.location {
            return location_label(l);
        }
        if self.call.is_some() || self.group_call.is_some() {
            return "Cuộc gọi".into();
        }
        String::new()
    }

    /// "👍 2  ❤ 1" từ bản đồ {user: emoji}
    pub fn reactions_text(&self) -> String {
        let Some(obj) = self.reactions.as_ref().and_then(|r| r.as_object()) else { return String::new() };
        let mut counts: Vec<(String, usize)> = Vec::new();
        for e in obj.values().filter_map(|v| v.as_str()) {
            match counts.iter_mut().find(|(k, _)| k == e) {
                Some((_, n)) => *n += 1,
                None => counts.push((e.to_string(), 1)),
            }
        }
        counts
            .iter()
            .map(|(e, n)| if *n > 1 { format!("{} {}", e, n) } else { e.clone() })
            .collect::<Vec<_>>()
            .join("  ")
    }
}

// ───────────── Story (xem Server/Story/story.js + story-store.js của máy chủ) ─────────────

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct StoryPost {
    #[serde(deserialize_with = "nz")]
    pub id: String,
    /// "image" | "gif" | "video"
    #[serde(rename = "type", deserialize_with = "nz")]
    pub kind: String,
    /// Đường `/api/story/media/<id>` — máy chủ trả thẳng (story không có `?w=` thu nhỏ như ảnh chat)
    #[serde(deserialize_with = "nz")]
    pub image: String,
    #[serde(deserialize_with = "nz")]
    pub caption: String,
    pub created_at: i64,
    pub my_reaction: Option<String>,
    /// Chỉ có ở story của chính mình: {mode:"friends"|"custom"|"all", users:[…]}
    pub audience: Option<Value>,
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct StoryFeedPerson {
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub avatar: String,
    pub stories: Vec<StoryPost>,
    pub muted: bool,
    pub all_seen: bool,
}

/// 1 dòng trong "Ai đã xem" (`/api/story/viewers?id=`) — chỉ chủ story gọi được
#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct StoryViewerRow {
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub avatar: String,
    pub seen_at: i64,
    pub reaction: Option<String>,
}

/// Giá trị `presence` của máy chủ có thể là chuỗi hoặc object — chấp nhận cả hai dạng
pub fn is_online(v: &Value) -> bool {
    if let Some(s) = v.as_str() {
        return s == "online";
    }
    for k in ["status", "state", "effective"] {
        if let Some(s) = v.get(k).and_then(|x| x.as_str()) {
            return s == "online";
        }
    }
    false
}

// ───────────── Feed (xem Server/Feed/feed.js + feed-store.js của máy chủ) ─────────────

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct FeedMedia {
    /// `/api/feed/media/<pid>/<i>` — byte của ảnh/GIF/video (không có `?w=` thu nhỏ; ảnh đã được máy chủ nén ≤ 1280 px)
    #[serde(deserialize_with = "nz")]
    pub url: String,
    /// "image" | "gif" | "video"
    #[serde(rename = "type", deserialize_with = "nz")]
    pub kind: String,
    pub w: i64,
    pub h: i64,
}

/// Bài gốc được nhúng trong bài chia sẻ (`unavailable: true` nếu đã xoá / không có quyền xem)
#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct FeedShared {
    pub unavailable: bool,
    #[serde(deserialize_with = "nz")]
    pub id: String,
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub text: String,
    pub media: Vec<FeedMedia>,
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct FeedReactions {
    pub total: i64,
    /// tối đa 3 cảm xúc phổ biến nhất
    pub top: Vec<String>,
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct FeedPost {
    #[serde(deserialize_with = "nz")]
    pub id: String,
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub text: String,
    pub media: Vec<FeedMedia>,
    /// "all" | "friends" | "me"
    #[serde(deserialize_with = "nz")]
    pub audience: String,
    pub created_at: i64,
    pub edited_at: i64,
    pub shared: Option<FeedShared>,
    pub reactions: FeedReactions,
    #[serde(deserialize_with = "nz")]
    pub my_reaction: String,
    pub comments: i64,
    pub shares: i64,
    pub saved: bool,
    pub can_edit: bool,
    pub can_delete: bool,
}

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct FeedComment {
    #[serde(deserialize_with = "nz")]
    pub id: String,
    #[serde(deserialize_with = "nz")]
    pub pid: String,
    /// "" = bình luận gốc; còn lại = id bình luận gốc mà nó trả lời (chỉ 1 cấp)
    #[serde(deserialize_with = "nz")]
    pub parent: String,
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub text: String,
    pub created_at: i64,
    pub likes: i64,
    pub liked: bool,
    pub replies: i64,
    pub can_delete: bool,
}

// ───────────── Bạn bè (xem Server/Friends/friends.js) ─────────────

/// 1 người trong danh sách bạn / lời mời / gợi ý / kết quả tìm kiếm. Không phải trường nào cũng có ở mọi danh sách.
#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct Person {
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub avatar: String,
    /// danh sách bạn: ms lúc thành bạn
    pub since: i64,
    /// gợi ý: số bạn chung
    pub mutual: i64,
    /// tìm kiếm: "none" | "friends" | "pending_outgoing" | "pending_incoming"
    #[serde(deserialize_with = "nz")]
    pub status: String,
}

// ───────────── Hồ sơ (xem Server/Profile/profile.js) ─────────────

#[derive(Deserialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase", default)]
pub struct Profile {
    #[serde(deserialize_with = "nz")]
    pub user: String,
    #[serde(deserialize_with = "nz")]
    pub avatar: String,
    #[serde(deserialize_with = "nz")]
    pub banner: String,
    /// "#rrggbb" — dùng khi không có ảnh banner
    #[serde(deserialize_with = "nz")]
    pub banner_color: String,
    #[serde(deserialize_with = "nz")]
    pub bio: String,
    #[serde(deserialize_with = "nz")]
    pub display_name: String,
    #[serde(deserialize_with = "nz")]
    pub pronouns: String,
    pub presence: Option<Value>,
    pub is_me: bool,
    /// "none" | "friends" | "pending_out" | "pending_in"
    #[serde(deserialize_with = "nz")]
    pub relation: String,
    pub blocked_by_me: bool,
    pub blocked_me: bool,
    /// tin tự huỷ (ghi chú) `{text, …}` — chỉ lấy chữ để hiển thị
    pub status: Option<Value>,
    pub stories: Vec<StoryPost>,
}

/// Nhãn cho tin vị trí. App chưa vẽ bản đồ (cần tải ô bản đồ + MapLibre) nên chỉ báo loại + toạ độ; xem bản đồ / vị trí trực tiếp trên web.
pub fn location_label(l: &Value) -> String {
    let live = l.get("kind").and_then(|x| x.as_str()) == Some("live");
    if live {
        let ended = l.get("endedAt").and_then(|x| x.as_i64()).unwrap_or(0) > 0;
        return if ended { "📍 Chia sẻ vị trí trực tiếp (đã kết thúc)".into() } else { "📍 Đang chia sẻ vị trí trực tiếp (xem trên web)".into() };
    }
    match (l.get("lat").and_then(|x| x.as_f64()), l.get("lon").and_then(|x| x.as_f64())) {
        (Some(la), Some(lo)) => format!("📍 Vị trí · {:.5}, {:.5}", la, lo),
        _ => "📍 Vị trí".into(),
    }
}
