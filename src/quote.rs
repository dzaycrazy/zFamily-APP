//! Chữ của khung trích dẫn khi 1 tin nhắn là LỜI TRẢ LỜI Story / Ghi chú (kế hoạch P3 phần 11–12).
//!
//! Máy chủ lưu sẵn ảnh chụp nhanh trong tin: `storyReply {id, owner, type}` · `statusReply {id, owner, text, music?{title, artist}}`
//! (xem `Server/Chat/chat.js` + `replySnapshot` của Story/Status). Web dựng thẻ "X đã trả lời tin của bạn" + hình; app vẽ bản chữ
//! (1–2 dòng phía trên bong bóng, cùng chỗ với trích dẫn thường): dòng đầu là câu "ai trả lời ai", dòng sau là nội dung đã chụp.
//!
//! Chỉ dùng `std` → test bằng `rustc --edition 2021 --test src/quote.rs`. Câu chữ khớp `Languages/vietnam.json` của máy chủ
//! (`chat.storyRepliedToYou/YouTo/To` · `chat.statusRepliedToYou/YouTo/To`).
#![allow(dead_code)]

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Target {
    /// trả lời 1 Story
    Story,
    /// trả lời 1 Ghi chú (status)
    Note,
}

impl Target {
    fn noun(self) -> &'static str {
        match self {
            Target::Story => "tin",
            Target::Note => "ghi chú",
        }
    }
}

/// Dòng đầu: "Bạn đã trả lời tin của An" · "An đã trả lời ghi chú của bạn" · "Bình đã trả lời tin của An".
/// `replier`/`owner` là username; `me` là người đang dùng app; `name` đổi username → tên hiển thị.
pub fn head(target: Target, replier: &str, owner: &str, me: &str, name: &dyn Fn(&str) -> String) -> String {
    let noun = target.noun();
    if !me.is_empty() && replier == me {
        format!("Bạn đã trả lời {} của {}", noun, name(owner))
    } else if !me.is_empty() && owner == me {
        format!("{} đã trả lời {} của bạn", name(replier), noun)
    } else {
        format!("{} đã trả lời {} của {}", name(replier), noun, name(owner))
    }
}

/// Dòng nội dung cho Story: chỉ biết loại phương tiện (ảnh/video) — hình thật nằm trên máy chủ
pub fn story_body(media_type: &str) -> String {
    match media_type {
        "video" => "🎬 Story video".into(),
        _ => "🖼 Story ảnh".into(),
    }
}

fn clip(s: &str, max: usize) -> String {
    let t = s.split_whitespace().collect::<Vec<_>>().join(" ");
    if t.chars().count() > max {
        let mut c: String = t.chars().take(max.saturating_sub(1)).collect();
        c.push('…');
        c
    } else {
        t
    }
}

/// Dòng nội dung cho Ghi chú: chữ của ghi chú (cắt 80 ký tự) và/hoặc "♪ bài · nghệ sĩ". Rỗng cả hai → None.
pub fn note_body(text: &str, music_title: &str, music_artist: &str) -> Option<String> {
    let mut parts: Vec<String> = Vec::new();
    let t = clip(text, 80);
    if !t.is_empty() {
        parts.push(format!("“{}”", t));
    }
    let title = clip(music_title, 60);
    if !title.is_empty() {
        let artist = clip(music_artist, 40);
        parts.push(if artist.is_empty() { format!("♪ {}", title) } else { format!("♪ {} · {}", title, artist) });
    }
    if parts.is_empty() {
        None
    } else {
        Some(parts.join("  "))
    }
}

/// Ghép thành khung trích dẫn 1–2 dòng (xuống dòng bằng `\n`)
pub fn compose(head: String, body: Option<String>) -> String {
    match body {
        Some(b) if !b.is_empty() => format!("{}\n{}", head, b),
        _ => head,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn nm(u: &str) -> String {
        match u {
            "an" => "An".into(),
            "binh" => "Bình".into(),
            "zay" => "Zay".into(),
            x => x.to_string(),
        }
    }

    #[test]
    fn dong_dau_story() {
        assert_eq!(head(Target::Story, "zay", "an", "zay", &nm), "Bạn đã trả lời tin của An");
        assert_eq!(head(Target::Story, "an", "zay", "zay", &nm), "An đã trả lời tin của bạn");
        assert_eq!(head(Target::Story, "binh", "an", "zay", &nm), "Bình đã trả lời tin của An");
    }

    #[test]
    fn dong_dau_ghi_chu() {
        assert_eq!(head(Target::Note, "zay", "an", "zay", &nm), "Bạn đã trả lời ghi chú của An");
        assert_eq!(head(Target::Note, "an", "zay", "zay", &nm), "An đã trả lời ghi chú của bạn");
        assert_eq!(head(Target::Note, "binh", "an", "zay", &nm), "Bình đã trả lời ghi chú của An");
    }

    #[test]
    fn chua_biet_minh_la_ai() {
        // `me` rỗng (chưa đăng nhập xong) → KHÔNG được nhầm "" là người trả lời / chủ tin
        assert_eq!(head(Target::Story, "", "", "", &nm), " đã trả lời tin của ");
        assert_eq!(head(Target::Story, "an", "binh", "", &nm), "An đã trả lời tin của Bình");
    }

    #[test]
    fn noi_dung_story() {
        assert_eq!(story_body("video"), "🎬 Story video");
        assert_eq!(story_body("image"), "🖼 Story ảnh");
        assert_eq!(story_body(""), "🖼 Story ảnh");
    }

    #[test]
    fn noi_dung_ghi_chu() {
        assert_eq!(note_body("hôm nay vui", "", ""), Some("“hôm nay vui”".into()));
        assert_eq!(note_body("", "Lạc trôi", "Sơn Tùng"), Some("♪ Lạc trôi · Sơn Tùng".into()));
        assert_eq!(note_body("", "Lạc trôi", ""), Some("♪ Lạc trôi".into()));
        assert_eq!(note_body("vui", "Bài", "Ai"), Some("“vui”  ♪ Bài · Ai".into()));
        assert_eq!(note_body("", "", "Ai"), None); // chỉ có nghệ sĩ, không có bài → bỏ
        assert_eq!(note_body("   ", "", ""), None);
        // xuống dòng / khoảng trắng thừa gộp lại, chữ dài bị cắt có …
        assert_eq!(note_body("a\n\n  b", "", ""), Some("“a b”".into()));
        let long = "x".repeat(200);
        let b = note_body(&long, "", "").unwrap();
        assert_eq!(b.chars().count(), 80 + 2); // 79 chữ + … + 2 dấu ngoặc
        assert!(b.contains('…'));
    }

    #[test]
    fn ghep() {
        assert_eq!(compose("A".into(), None), "A");
        assert_eq!(compose("A".into(), Some("".into())), "A");
        assert_eq!(compose("A".into(), Some("B".into())), "A\nB");
    }
}
