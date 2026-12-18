//! Cắt tin dài giống HỆT `splitText` của server (`src/Server/Chat/chat-split.js`), để app biết trước
//! tin sẽ thành mấy tin và hiện đúng trong lúc chờ. Độ dài đo bằng đơn vị UTF-16 như JavaScript.
//! Khớp với server được kiểm bằng `tests/split_fixtures.rs` (dữ liệu do `tools/gen-android-fixtures.js` sinh từ chính hàm của server).

pub const CHAT_MAX_TEXT: usize = 2000;

fn is_js_space(u: u16) -> bool {
    // JS `\s`: các khoảng trắng Unicode + BOM
    match u {
        0x09..=0x0D | 0x20 | 0xA0 | 0x1680 | 0x2000..=0x200A | 0x2028 | 0x2029 | 0x202F | 0x205F | 0x3000 | 0xFEFF => true,
        _ => false,
    }
}

fn last_index_of(w: &[u16], target: u16, from: usize) -> Option<usize> {
    let end = from.min(w.len().saturating_sub(1));
    if w.is_empty() {
        return None;
    }
    (0..=end).rev().find(|&i| w[i] == target)
}

fn push_part(out: &mut Vec<String>, part: &[u16]) {
    let mut a = 0;
    let mut b = part.len();
    while a < b && is_js_space(part[a]) {
        a += 1;
    }
    while b > a && is_js_space(part[b - 1]) {
        b -= 1;
    }
    if a < b {
        out.push(String::from_utf16_lossy(&part[a..b]));
    }
}

pub fn split_text(text: &str, max: usize) -> Vec<String> {
    let max = max.max(2);
    let s: Vec<u16> = text.encode_utf16().collect();
    if s.len() <= max {
        return vec![text.to_string()];
    }
    let mut out = Vec::new();
    let min_keep = max / 2;
    let mut rest: &[u16] = &s;
    while rest.len() > max {
        let win = &rest[..(max + 1).min(rest.len())];
        let mut at: Option<usize> = None;
        match last_index_of(win, 0x0A, max - 1) {
            Some(nl) if nl >= min_keep => at = Some(nl + 1),
            _ => {
                let sp = last_index_of(win, 0x20, max);
                let tb = last_index_of(win, 0x09, max);
                let best = match (sp, tb) {
                    (Some(a), Some(b)) => Some(a.max(b)),
                    (a, b) => a.or(b),
                };
                if let Some(p) = best {
                    if p >= min_keep {
                        at = Some(p + 1);
                    }
                }
            }
        }
        let at = at.unwrap_or_else(|| {
            let mut a = max;
            if (0xD800..=0xDBFF).contains(&rest[a - 1]) {
                a -= 1;
            }
            a
        });
        push_part(&mut out, &rest[..at]);
        rest = &rest[at..];
    }
    push_part(&mut out, rest);
    if out.is_empty() {
        out.push(String::new());
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn short_is_untouched() {
        assert_eq!(split_text("xin chào", 2000), vec!["xin chào"]);
        assert_eq!(split_text("", 2000), vec![""]);
        let exactly = "a".repeat(2000);
        assert_eq!(split_text(&exactly, 2000), vec![exactly]);
    }

    #[test]
    fn prefers_newline_then_space_then_hard() {
        let t = format!("{}\n{}", "a".repeat(1500), "b".repeat(1000));
        assert_eq!(split_text(&t, 2000), vec!["a".repeat(1500), "b".repeat(1000)]);
        let t = format!("{} {}", "a".repeat(1500), "b".repeat(1000));
        assert_eq!(split_text(&t, 2000), vec!["a".repeat(1500), "b".repeat(1000)]);
        let t = "x".repeat(4500);
        let p = split_text(&t, 2000);
        assert_eq!(p.iter().map(|s| s.len()).collect::<Vec<_>>(), vec![2000, 2000, 500]);
    }

    #[test]
    fn never_splits_surrogate_pair() {
        let t = format!("{}😀{}", "a".repeat(1999), "b".repeat(10));
        let p = split_text(&t, 2000);
        assert_eq!(p.len(), 2);
        assert_eq!(p[0], "a".repeat(1999));
        assert!(p[1].starts_with('😀'));
    }

    #[test]
    fn whitespace_only_parts_dropped() {
        let t = format!("{}{}", "a".repeat(2000), " ".repeat(3000));
        assert_eq!(split_text(&t, 2000), vec!["a".repeat(2000)]);
    }
}
