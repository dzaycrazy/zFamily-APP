//! Markdown kiểu Discord cho tin nhắn — BỘ PHÂN TÍCH (kế hoạch P3 phần 15). Khớp `Server/Emoji/public/md-render.js` của máy chủ.
//!
//! Chỉ dùng `std` (không phụ thuộc Slint / serde) nên test được ở bất cứ đâu: `rustc --edition 2021 --test src/md.rs`.
//! Việc VẼ vào bong bóng là phần 16–17; module này chỉ trả về cây khối + đoạn chữ có cờ định dạng.
//!
//! Hỗ trợ: `# ## ###` · `-# chữ nhỏ` · `**đậm**` `*nghiêng*` `_nghiêng_` `***đậm nghiêng***` `__gạch chân__` `~~gạch ngang~~` `||ẩn||` ·
//! `` `code` `` / ``` ``code có ` `` ``` · khối ```` ```ngôn-ngữ … ``` ```` · `> trích` (gom dòng liên tiếp) · `>>> trích đến hết tin` ·
//! `- `/`* ` gạch đầu dòng + `1. ` đánh số (thụt 2 dấu cách = cấp con, tối đa cấp 2) · `[chữ](https://…)` · link trần · `<https://…>` · `\*` thoát ký hiệu ·
//! `@tên` (chỉ khi tên nằm trong danh sách `mentions` mà máy chủ đã xác thực).
//! KHÔNG hỗ trợ (cố ý, như web): bảng, HTML, ảnh markdown, `---`.
//!
//! An toàn: link chỉ nhận http/https · đầu vào cắt ở 6000 ký tự · code inline ≤ 500 ký tự · mọi vòng lặp chạy tuyến tính theo độ dài
//! (không đệ quy sâu quá 4 tầng, không regex) → chuỗi độc hại không làm treo app.
#![allow(dead_code)] // phần 16–17 (vẽ vào bong bóng) và 13–14 (@nhắc tên) sẽ dùng các hàm này

/// Một đoạn chữ cùng kiểu định dạng
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Span {
    pub text: String,
    pub bold: bool,
    pub italic: bool,
    pub underline: bool,
    pub strike: bool,
    pub code: bool,
    pub spoiler: bool,
    /// địa chỉ http/https nếu đoạn này là link
    pub link: Option<String>,
    /// tên người được @nhắc (đã có trong danh sách `mentions`)
    pub mention: Option<String>,
}

impl Span {
    fn same_style(&self, o: &Span) -> bool {
        self.bold == o.bold
            && self.italic == o.italic
            && self.underline == o.underline
            && self.strike == o.strike
            && self.code == o.code
            && self.spoiler == o.spoiler
            && self.link == o.link
            && self.mention == o.mention
    }
    /// chữ thường, không định dạng gì
    pub fn is_plain(&self) -> bool {
        !(self.bold || self.italic || self.underline || self.strike || self.code || self.spoiler) && self.link.is_none() && self.mention.is_none()
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct ListItem {
    /// 0..=2
    pub level: u8,
    /// `Some("1.")` nếu đánh số, `None` = gạch đầu dòng
    pub num: Option<String>,
    pub spans: Vec<Span>,
}

#[derive(Clone, Debug, PartialEq)]
pub enum Block {
    /// các dòng của 1 đoạn (mỗi dòng là 1 dãy đoạn chữ)
    Para(Vec<Vec<Span>>),
    /// `# ## ###` → level 1..=3
    Heading { level: u8, spans: Vec<Span> },
    /// `-# chữ nhỏ`
    Sub(Vec<Span>),
    Quote(Vec<Vec<Span>>),
    List(Vec<ListItem>),
    /// khối code (có thể có tên ngôn ngữ, viết thường)
    Code { lang: String, text: String },
}

pub const MAX_INPUT: usize = 6000;
const MAX_INLINE_CODE: usize = 500;
const MAX_DEPTH: u8 = 4;

// ───────────────────────────── định dạng trong 1 dòng ─────────────────────────────

#[derive(Clone, Default)]
struct Style {
    bold: bool,
    italic: bool,
    underline: bool,
    strike: bool,
    spoiler: bool,
    link: Option<String>,
}

struct Ctx<'a> {
    mentions: &'a [String],
}

fn push(out: &mut Vec<Span>, text: &str, st: &Style, code: bool, mention: Option<String>) {
    if text.is_empty() {
        return;
    }
    let s = Span {
        text: text.to_string(),
        bold: st.bold,
        italic: st.italic,
        underline: st.underline,
        strike: st.strike,
        code,
        spoiler: st.spoiler,
        link: st.link.clone(),
        mention,
    };
    if let Some(last) = out.last_mut() {
        if last.same_style(&s) {
            last.text.push_str(&s.text);
            return;
        }
    }
    out.push(s);
}

fn is_word(c: char) -> bool {
    c.is_alphanumeric() || c == '_'
}

fn is_escapable(c: char) -> bool {
    matches!(c, '\\' | '`' | '*' | '_' | '~' | '|' | '>' | '#' | '[' | ']' | '(' | ')' | '<' | '-')
}

fn run_len(cs: &[char], i: usize, ch: char) -> usize {
    let mut n = 0;
    while i + n < cs.len() && cs[i + n] == ch {
        n += 1;
    }
    n
}

fn starts_with_at(cs: &[char], i: usize, pat: &str) -> bool {
    let mut k = i;
    for p in pat.chars() {
        if k >= cs.len() || cs[k] != p {
            return false;
        }
        k += 1;
    }
    true
}

fn http_len(cs: &[char], i: usize) -> Option<usize> {
    if starts_with_at(cs, i, "https://") {
        Some(8)
    } else if starts_with_at(cs, i, "http://") {
        Some(7)
    } else {
        None
    }
}

/// Tìm dấu đóng của `ch` lặp `k` lần (1..=3) bắt đầu tìm từ `from`. Trả về vị trí BẮT ĐẦU dấu đóng.
/// Quy tắc: nội dung không rỗng · ký tự ngay trước dấu đóng không phải khoảng trắng · `\x` bị bỏ qua ·
/// k=1 chỉ nhận cụm đúng 1 ký tự (để `*a **b** c*` không đóng nhầm vào `**`) · k≥2 nhận cụm ≥ k và đóng ở CUỐI cụm (`**a *b***`).
fn find_close(cs: &[char], from: usize, ch: char, k: usize) -> Option<usize> {
    let mut j = from;
    while j < cs.len() {
        let c = cs[j];
        if c == '\\' {
            j += 2;
            continue;
        }
        if c == ch {
            let r = run_len(cs, j, ch);
            let ok_ctx = j > from && !cs[j - 1].is_whitespace();
            if k == 1 {
                if r == 1 && ok_ctx && (ch != '_' || cs.get(j + 1).map_or(true, |n| !is_word(*n))) {
                    return Some(j);
                }
            } else if r >= k && ok_ctx {
                return Some(j + r - k);
            }
            j += r;
            continue;
        }
        j += 1;
    }
    None
}

fn trim_url(cs: &[char], start: usize, mut end: usize) -> usize {
    while end > start && matches!(cs[end - 1], '.' | ',' | ';' | ':' | '!' | '?' | ')' | ']' | '\'' | '"' | '*' | '_' | '~' | '|') {
        end -= 1;
    }
    end
}

fn inline(cs: &[char], st: &Style, cx: &Ctx, depth: u8, out: &mut Vec<Span>) {
    let n = cs.len();
    let mut buf = String::new();
    macro_rules! flush {
        () => {
            if !buf.is_empty() {
                push(out, &buf, st, false, None);
                buf.clear();
            }
        };
    }
    let mut i = 0;
    while i < n {
        let c = cs[i];
        // \ + ký hiệu → ký hiệu nguyên văn
        if c == '\\' && i + 1 < n && is_escapable(cs[i + 1]) {
            buf.push(cs[i + 1]);
            i += 2;
            continue;
        }
        // `code` / ``code``
        if c == '`' {
            let r = run_len(cs, i, '`');
            if r <= 2 {
                let mut j = i + r;
                let mut found = None;
                while j < n && j - (i + r) <= MAX_INLINE_CODE {
                    if cs[j] == '`' {
                        let r2 = run_len(cs, j, '`');
                        if r2 == r {
                            found = Some(j);
                            break;
                        }
                        j += r2;
                        continue;
                    }
                    j += 1;
                }
                if let Some(e) = found.filter(|e| *e > i + r) {
                    flush!();
                    let t: String = cs[i + r..e].iter().collect();
                    push(out, &t, st, true, None);
                    i = e + r;
                    continue;
                }
            }
            for _ in 0..r {
                buf.push('`');
            }
            i += r;
            continue;
        }
        // [chữ](https://…)
        if c == '[' && depth < MAX_DEPTH {
            if let Some(close) = (i + 1..n.min(i + 202)).find(|&j| cs[j] == ']') {
                if close + 1 < n && cs[close + 1] == '(' && close > i + 1 {
                    if let Some(hl) = http_len(cs, close + 2) {
                        let ue = (close + 2..n.min(close + 2 + 502)).find(|&j| cs[j] == ')' || cs[j].is_whitespace());
                        if let Some(ue) = ue.filter(|&e| cs[e] == ')' && e > close + 2 + hl) {
                            flush!();
                            let url: String = cs[close + 2..ue].iter().collect();
                            let mut st2 = st.clone();
                            st2.link = Some(url);
                            inline(&cs[i + 1..close], &st2, cx, depth + 1, out);
                            i = ue + 1;
                            continue;
                        }
                    }
                }
            }
        }
        // <https://…>
        if c == '<' {
            if let Some(hl) = http_len(cs, i + 1) {
                if let Some(e) = (i + 1 + hl..n.min(i + 1 + 502)).find(|&j| cs[j] == '>' || cs[j].is_whitespace() || cs[j] == '<') {
                    if cs[e] == '>' && e > i + 1 + hl {
                        flush!();
                        let url: String = cs[i + 1..e].iter().collect();
                        let mut st2 = st.clone();
                        st2.link = Some(url.clone());
                        push(out, &url, &st2, false, None);
                        i = e + 1;
                        continue;
                    }
                }
            }
        }
        // link trần
        if (c == 'h' || c == 'H') && st.link.is_none() {
            if let Some(hl) = http_len(cs, i) {
                let mut e = i + hl;
                while e < n && !cs[e].is_whitespace() && cs[e] != '<' && cs[e] != '>' && e - i < 500 {
                    e += 1;
                }
                let e = trim_url(cs, i, e);
                if e - i > 8 {
                    flush!();
                    let url: String = cs[i..e].iter().collect();
                    let mut st2 = st.clone();
                    st2.link = Some(url.clone());
                    push(out, &url, &st2, false, None);
                    i = e;
                    continue;
                }
            }
        }
        // ||ẩn||
        if c == '|' && starts_with_at(cs, i, "||") && depth < MAX_DEPTH {
            if let Some(e) = (i + 3..n.saturating_sub(1)).find(|&j| cs[j] == '|' && cs[j + 1] == '|') {
                flush!();
                let mut st2 = st.clone();
                st2.spoiler = true;
                inline(&cs[i + 2..e], &st2, cx, depth + 1, out);
                i = e + 2;
                continue;
            }
        }
        // ~~gạch ngang~~
        if c == '~' && starts_with_at(cs, i, "~~") && depth < MAX_DEPTH && i + 2 < n && !cs[i + 2].is_whitespace() {
            if let Some(e) = find_close(cs, i + 2, '~', 2) {
                flush!();
                let mut st2 = st.clone();
                st2.strike = true;
                inline(&cs[i + 2..e], &st2, cx, depth + 1, out);
                i = e + 2;
                continue;
            }
        }
        // * và _ : nghiêng / đậm / gạch chân
        if (c == '*' || c == '_') && depth < MAX_DEPTH {
            let r = run_len(cs, i, c);
            let k = r.min(3);
            let after_ok = i + k < n && !cs[i + k].is_whitespace() && !(c == '_' && k == 1 && cs[i + k] == '_');
            // `_` nghiêng không được dính giữa chữ (snake_case)
            let before_ok = !(c == '_' && k == 1 && i > 0 && is_word(cs[i - 1]));
            if after_ok && before_ok {
                if let Some(e) = find_close(cs, i + k, c, k) {
                    flush!();
                    let mut st2 = st.clone();
                    match (c, k) {
                        ('*', 1) | ('_', 1) => st2.italic = true,
                        ('*', 2) => st2.bold = true,
                        ('*', _) => {
                            st2.bold = true;
                            st2.italic = true;
                        }
                        ('_', 2) => st2.underline = true,
                        _ => {
                            st2.underline = true;
                            st2.italic = true;
                        }
                    }
                    inline(&cs[i + k..e], &st2, cx, depth + 1, out);
                    i = e + k;
                    continue;
                }
            }
            // không đóng được → in nguyên 1 ký tự rồi thử tiếp (vd `**a*` còn `*a` là nghiêng nếu có đóng)
            buf.push(c);
            i += 1;
            continue;
        }
        // @mention (đứng sau đầu dòng / khoảng trắng / dấu câu — giống regex của máy chủ)
        if c == '@' && !cx.mentions.is_empty() && (i == 0 || cs[i - 1].is_whitespace() || matches!(cs[i - 1], '(' | '.' | ',' | '!' | '?' | ':' | ';' | '>')) {
            let mut e = i + 1;
            while e < n && e - (i + 1) < 20 && (cs[e].is_ascii_alphanumeric() || cs[e] == '_' || cs[e] == '.') {
                e += 1;
            }
            while e > i + 1 && cs[e - 1] == '.' {
                e -= 1; // `\b` cuối: tên kết thúc bằng chữ/số/_ chứ không phải dấu chấm
            }
            if e - (i + 1) >= 3 {
                let name: String = cs[i + 1..e].iter().collect();
                if cx.mentions.iter().any(|m| *m == name) {
                    flush!();
                    let shown: String = cs[i..e].iter().collect();
                    push(out, &shown, st, false, Some(name));
                    i = e;
                    continue;
                }
            }
        }
        buf.push(c);
        i += 1;
    }
    flush!();
}

fn inline_line(line: &str, cx: &Ctx) -> Vec<Span> {
    let cs: Vec<char> = line.chars().collect();
    let mut out = Vec::new();
    inline(&cs, &Style::default(), cx, 0, &mut out);
    out
}

// ───────────────────────────── khối ─────────────────────────────

fn is_lang(s: &str) -> bool {
    !s.is_empty() && s.chars().count() <= 20 && s.chars().all(|c| c.is_alphanumeric() || matches!(c, '_' | '+' | '#' | '.' | '-'))
}

/// `# ` / `## ` / `### ` → (cấp, phần chữ)
fn heading_of(line: &str) -> Option<(u8, &str)> {
    let h = line.chars().take_while(|c| *c == '#').count();
    if !(1..=3).contains(&h) {
        return None;
    }
    let rest = &line[h..];
    let t = rest.trim_start_matches([' ', '\t']);
    if t.len() == rest.len() || t.trim_end().is_empty() {
        return None;
    }
    Some((h as u8, t.trim_end()))
}

fn is_quote_line(l: &str) -> bool {
    l == ">" || l.starts_with("> ") || l.starts_with(">\t")
}

/// `- x` · `* x` · `1. x` · `1) x` (thụt đầu dòng được) → (cấp, số, chữ)
fn list_of(line: &str) -> Option<(u8, Option<String>, &str)> {
    let t = line.trim_start_matches([' ', '\t']);
    let indent: usize = line[..line.len() - t.len()].chars().map(|c| if c == '\t' { 2 } else { 1 }).sum();
    let level = ((indent / 2).min(2)) as u8;
    let (mark, rest): (Option<String>, &str) = if let Some(r) = t.strip_prefix("- ").or_else(|| t.strip_prefix("* ")).or_else(|| t.strip_prefix("-\t")).or_else(|| t.strip_prefix("*\t")) {
        (None, r)
    } else {
        let d = t.chars().take_while(|c| c.is_ascii_digit()).count();
        if d == 0 || d > 9 {
            return None;
        }
        let after = &t[d..];
        let r = after.strip_prefix(". ").or_else(|| after.strip_prefix(") ")).or_else(|| after.strip_prefix(".\t")).or_else(|| after.strip_prefix(")\t"))?;
        (Some(format!("{}.", &t[..d])), r)
    };
    let body = rest.trim();
    if body.is_empty() {
        return None;
    }
    Some((level, mark, body))
}

fn text_blocks(seg: &str, cx: &Ctx, out: &mut Vec<Block>) {
    let lines: Vec<&str> = seg.split('\n').collect();
    let mut para: Vec<Vec<Span>> = Vec::new();
    let mut para_blank: Vec<bool> = Vec::new();
    macro_rules! flush {
        () => {
            while para_blank.last() == Some(&true) {
                para_blank.pop();
                para.pop();
            }
            let skip = para_blank.iter().take_while(|b| **b).count();
            let rest: Vec<Vec<Span>> = para.drain(..).skip(skip).collect();
            para_blank.clear();
            if !rest.is_empty() {
                out.push(Block::Para(rest));
            }
        };
    }
    let mut i = 0;
    while i < lines.len() {
        let line = lines[i];
        if let Some((lv, t)) = heading_of(line) {
            flush!();
            out.push(Block::Heading { level: lv, spans: inline_line(t, cx) });
            i += 1;
            continue;
        }
        if let Some(r) = line.strip_prefix("-#") {
            if r.starts_with(' ') || r.starts_with('\t') {
                let t = r.trim();
                if !t.is_empty() {
                    flush!();
                    out.push(Block::Sub(inline_line(t, cx)));
                    i += 1;
                    continue;
                }
            }
        }
        if let Some(r) = line.strip_prefix(">>>") {
            flush!();
            let first = r.strip_prefix(' ').or_else(|| r.strip_prefix('\t')).unwrap_or(r);
            let mut q = vec![inline_line(first, cx)];
            for l in &lines[i + 1..] {
                q.push(inline_line(l, cx));
            }
            out.push(Block::Quote(q));
            return;
        }
        if is_quote_line(line) {
            flush!();
            let mut q = Vec::new();
            while i < lines.len() && is_quote_line(lines[i]) {
                let l = lines[i];
                let body = l.strip_prefix('>').unwrap_or(l);
                let body = body.strip_prefix(' ').or_else(|| body.strip_prefix('\t')).unwrap_or(body);
                q.push(inline_line(body, cx));
                i += 1;
            }
            out.push(Block::Quote(q));
            continue;
        }
        if list_of(line).is_some() {
            flush!();
            let mut items = Vec::new();
            while i < lines.len() {
                let Some((level, num, body)) = list_of(lines[i]) else { break };
                items.push(ListItem { level, num, spans: inline_line(body, cx) });
                i += 1;
            }
            out.push(Block::List(items));
            continue;
        }
        para_blank.push(line.trim().is_empty());
        para.push(inline_line(line, cx));
        i += 1;
    }
    flush!();
}

/// Phân tích cả tin nhắn thành các khối. `mentions` = danh sách tên mà máy chủ đã xác thực (`msg.mentions`).
pub fn parse(raw: &str, mentions: &[String]) -> Vec<Block> {
    let mut text: String = raw.replace("\r\n", "\n").replace('\r', "\n").replace('\u{1}', "");
    if text.chars().count() > MAX_INPUT {
        text = text.chars().take(MAX_INPUT).collect();
    }
    let cx = Ctx { mentions };
    let mut out = Vec::new();
    let mut pos = 0usize; // byte
    loop {
        let Some(rel) = text[pos..].find("```") else { break };
        let open = pos + rel;
        let after = open + 3;
        // ```ngôn-ngữ\n…```  hoặc  ```…```
        let mut body_start = after;
        let mut lang = String::new();
        if let Some(nl) = text[after..].find('\n') {
            let head = &text[after..after + nl];
            let h = head.trim_end_matches([' ', '\t']);
            if is_lang(h) {
                lang = h.to_lowercase();
                body_start = after + nl + 1;
            }
        }
        let Some(crel) = text[body_start..].find("```") else {
            if !lang.is_empty() {
                // chưa đóng ``` → hiện nguyên chữ
            }
            break;
        };
        let close = body_start + crel;
        if open > pos {
            text_blocks(&text[pos..open], &cx, &mut out);
        }
        let code = text[body_start..close].trim_matches('\n').to_string();
        out.push(Block::Code { lang, text: code });
        pos = close + 3;
    }
    if pos < text.len() {
        text_blocks(&text[pos..], &cx, &mut out);
    }
    out
}

/// Tin chỉ là chữ thường (không có định dạng nào) → có thể vẽ bằng `Text` thường cho nhẹ
pub fn is_plain(blocks: &[Block]) -> bool {
    match blocks {
        [] => true,
        [Block::Para(lines)] => lines.iter().all(|l| l.iter().all(|s| s.is_plain())),
        _ => false,
    }
}

/// Bản chữ thường đã bỏ ký hiệu (dòng xem trước trong danh sách chat, thông báo). Khớp `ZfMd.plain` của web.
pub fn plain(raw: &str) -> String {
    let blocks = parse(raw, &[]);
    let join = |l: &[Span]| -> String { l.iter().map(|s| s.text.as_str()).collect() };
    let mut parts: Vec<String> = Vec::new();
    for b in &blocks {
        match b {
            Block::Para(ls) | Block::Quote(ls) => {
                for l in ls {
                    parts.push(join(l));
                }
            }
            Block::Heading { spans, .. } | Block::Sub(spans) => parts.push(join(spans)),
            Block::List(items) => {
                for it in items {
                    parts.push(format!("{} {}", it.num.clone().unwrap_or_else(|| "•".into()), join(&it.spans)));
                }
            }
            Block::Code { text, .. } => parts.push(text.clone()),
        }
    }
    parts.iter().map(|s| s.trim()).filter(|s| !s.is_empty()).collect::<Vec<_>>().join(" ")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn p(s: &str) -> Vec<Block> {
        parse(s, &[])
    }
    fn first_line(s: &str) -> Vec<Span> {
        match p(s).into_iter().next() {
            Some(Block::Para(mut ls)) => ls.remove(0),
            other => panic!("không phải đoạn: {:?}", other),
        }
    }
    fn texts(v: &[Span]) -> Vec<&str> {
        v.iter().map(|s| s.text.as_str()).collect()
    }

    #[test]
    fn chu_thuong() {
        let b = p("xin chào cả nhà");
        assert!(is_plain(&b));
        assert_eq!(plain("xin chào cả nhà"), "xin chào cả nhà");
        assert!(is_plain(&p("")));
    }

    #[test]
    fn dam_nghieng_gach() {
        let l = first_line("a **đậm** b *nghiêng* c _nghiêng2_ d __gạch__ e ~~xoá~~ f");
        assert_eq!(texts(&l), ["a ", "đậm", " b ", "nghiêng", " c ", "nghiêng2", " d ", "gạch", " e ", "xoá", " f"]);
        assert!(l[1].bold && !l[1].italic);
        assert!(l[3].italic && l[5].italic);
        assert!(l[7].underline);
        assert!(l[9].strike);
        assert!(l[0].is_plain() && l[10].is_plain());
    }

    #[test]
    fn dam_nghieng_chong() {
        let l = first_line("***x***");
        assert_eq!(l.len(), 1);
        assert!(l[0].bold && l[0].italic && l[0].text == "x");
        let l = first_line("**a *b* c**");
        assert_eq!(texts(&l), ["a ", "b", " c"]);
        assert!(l.iter().all(|s| s.bold) && l[1].italic && !l[0].italic);
        let l = first_line("*a **b** c*");
        assert_eq!(texts(&l), ["a ", "b", " c"]);
        assert!(l.iter().all(|s| s.italic) && l[1].bold);
        let l = first_line("**a *b***");
        assert_eq!(texts(&l), ["a ", "b"]);
        assert!(l[1].bold && l[1].italic);
    }

    #[test]
    fn khong_dong_thi_giu_nguyen() {
        assert_eq!(plain("2 * 3 * 4"), "2 * 3 * 4");
        assert_eq!(plain("**chưa đóng"), "**chưa đóng");
        assert_eq!(plain("snake_case_name và file_name_v2"), "snake_case_name và file_name_v2");
        assert_eq!(plain("a ~~ b"), "a ~~ b");
        assert_eq!(plain("5 > 3 và a|b"), "5 > 3 và a|b");
    }

    #[test]
    fn thoat_ky_hieu() {
        let l = first_line(r"\*không nghiêng\* và \`không code\`");
        assert!(l.iter().all(|s| s.is_plain()));
        assert_eq!(plain(r"\*không nghiêng\*"), "*không nghiêng*");
        assert_eq!(plain(r"\\ và \x"), r"\ và \x"); // `\x` không phải ký hiệu → giữ nguyên
    }

    #[test]
    fn code_inline() {
        let l = first_line("chạy `npm i` rồi ``a ` b`` xong");
        assert_eq!(texts(&l), ["chạy ", "npm i", " rồi ", "a ` b", " xong"]);
        assert!(l[1].code && l[3].code);
        // trong code KHÔNG định dạng
        let l = first_line("`**không đậm**`");
        assert_eq!(l.len(), 1);
        assert!(l[0].code && !l[0].bold && l[0].text == "**không đậm**");
        // backtick lẻ
        assert_eq!(plain("a ` b"), "a ` b");
    }

    #[test]
    fn khoi_code() {
        let b = p("trước\n```js\nlet a = 1;\nlet b = **2**;\n```\nsau");
        assert_eq!(b.len(), 3);
        assert_eq!(b[1], Block::Code { lang: "js".into(), text: "let a = 1;\nlet b = **2**;".into() });
        // 1 dòng, không tên ngôn ngữ
        assert_eq!(p("```hello```"), vec![Block::Code { lang: "".into(), text: "hello".into() }]);
        // chưa đóng → chữ thường
        let b = p("```chưa đóng\nabc");
        assert!(matches!(b[0], Block::Para(_)));
        // 2 khối
        assert_eq!(p("```a```\n```b```").iter().filter(|b| matches!(b, Block::Code { .. })).count(), 2);
        // ngôn ngữ viết hoa → thường
        assert!(matches!(&p("```PY\nx\n```")[0], Block::Code { lang, .. } if lang == "py"));
    }

    #[test]
    fn tieu_de_va_chu_nho() {
        let b = p("# Một\n## Hai\n### Ba\n#### Bốn\n#Dính\n-# nhỏ");
        assert!(matches!(&b[0], Block::Heading { level: 1, .. }));
        assert!(matches!(&b[1], Block::Heading { level: 2, .. }));
        assert!(matches!(&b[2], Block::Heading { level: 3, .. }));
        // `####` và `#Dính` KHÔNG phải tiêu đề → gộp thành đoạn
        assert!(matches!(&b[3], Block::Para(ls) if ls.len() == 2));
        assert!(matches!(&b[4], Block::Sub(_)));
        assert_eq!(plain("# Xin **chào**"), "Xin chào");
    }

    #[test]
    fn trich_dan() {
        let b = p("> một\n> hai\nđoạn\n> ba");
        assert!(matches!(&b[0], Block::Quote(q) if q.len() == 2));
        assert!(matches!(&b[1], Block::Para(_)));
        assert!(matches!(&b[2], Block::Quote(q) if q.len() == 1));
        // >>> đến hết tin (kể cả dòng trống và ký hiệu)
        let b = p("trước\n>>> a\nb\n# không phải tiêu đề");
        assert_eq!(b.len(), 2);
        assert!(matches!(&b[1], Block::Quote(q) if q.len() == 3));
        assert_eq!(plain("> trích **đậm**"), "trích đậm");
        assert!(matches!(&p(">")[0], Block::Quote(_)));
        assert!(matches!(&p(">không dấu cách")[0], Block::Para(_)));
    }

    #[test]
    fn danh_sach() {
        let b = p("- a\n* b\n  - con\n    - cháu\n1. một\n2) hai");
        let Block::List(items) = &b[0] else { panic!() };
        assert_eq!(items.len(), 6);
        assert_eq!((items[0].level, items[0].num.clone()), (0, None));
        assert_eq!(items[2].level, 1);
        assert_eq!(items[3].level, 2);
        assert_eq!(items[4].num.as_deref(), Some("1."));
        assert_eq!(items[5].num.as_deref(), Some("2."));
        assert_eq!(plain("- x\n- y"), "• x • y");
        // `-x` / `*x*` KHÔNG phải danh sách
        assert!(matches!(&p("-x")[0], Block::Para(_)));
        assert!(matches!(&p("*x* y")[0], Block::Para(_)));
        assert!(matches!(&p("-")[0], Block::Para(_)));
    }

    #[test]
    fn lien_ket() {
        let l = first_line("xem [trang này](https://zfamily.vn/a?b=1) nhé");
        assert_eq!(texts(&l), ["xem ", "trang này", " nhé"]);
        assert_eq!(l[1].link.as_deref(), Some("https://zfamily.vn/a?b=1"));
        let l = first_line("vào https://zfamily.vn/x, rồi (http://a.bc/d).");
        assert_eq!(l[1].link.as_deref(), Some("https://zfamily.vn/x")); // bỏ dấu phẩy dính cuối
        assert_eq!(l[2].text, ", rồi (");
        assert_eq!(l[3].link.as_deref(), Some("http://a.bc/d"));
        assert_eq!(l[4].text, ").");
        let l = first_line("<https://a.vn/b>");
        assert_eq!(l[0].link.as_deref(), Some("https://a.vn/b"));
        // an toàn: chỉ http/https
        let l = first_line("[bấm](javascript:alert(1))");
        assert!(l.iter().all(|s| s.link.is_none()));
        let l = first_line("[bấm](data:text/html;base64,AAAA)");
        assert!(l.iter().all(|s| s.link.is_none()));
        let l = first_line("http://");
        assert!(l.iter().all(|s| s.link.is_none()));
        // định dạng trong nhãn
        let l = first_line("[**đậm**](https://a.vn)");
        assert!(l[0].bold && l[0].link.is_some());
        // link trần không bị _ * làm hỏng: url có dấu gạch dưới
        let l = first_line("https://a.vn/x_y_z");
        assert_eq!(l.len(), 1);
        assert_eq!(l[0].link.as_deref(), Some("https://a.vn/x_y_z"));
        assert_eq!(plain("[chữ](https://a.vn)"), "chữ");
    }

    #[test]
    fn an() {
        let l = first_line("bí mật ||không nói|| nhé");
        assert!(l[1].spoiler && l[1].text == "không nói");
        assert_eq!(plain("a ||b|| c"), "a b c");
        assert_eq!(plain("a || b"), "a || b");
    }

    #[test]
    fn nhac_ten() {
        let ms = vec!["zay1".to_string(), "bao_an".to_string()];
        let b = parse("chào @zay1 và (@bao_an), mail a@zay1.vn, @nguoila, @bao_an.", &ms);
        let Block::Para(ls) = &b[0] else { panic!() };
        let ment: Vec<String> = ls[0].iter().filter_map(|s| s.mention.clone()).collect();
        assert_eq!(ment, ["zay1", "bao_an", "bao_an"]); // mail a@zay1.vn và @nguoila KHÔNG tính
        let s = ls[0].iter().find(|s| s.mention.as_deref() == Some("zay1")).unwrap();
        assert_eq!(s.text, "@zay1");
        // dấu chấm cuối câu không dính vào tên
        assert_eq!(ls[0].last().unwrap().text, ".");
        // trong chữ đậm vẫn nhận
        let b = parse("**@zay1**", &ms);
        let Block::Para(ls) = &b[0] else { panic!() };
        assert!(ls[0][0].bold && ls[0][0].mention.is_some());
        // trong code thì không
        let b = parse("`@zay1`", &ms);
        let Block::Para(ls) = &b[0] else { panic!() };
        assert!(ls[0][0].mention.is_none());
        // không có danh sách → không tô
        let b = parse("@zay1", &[]);
        assert!(is_plain(&b));
    }

    #[test]
    fn nhieu_dong_va_dong_trong() {
        let b = p("\n\ndòng 1\n\ndòng 2\n\n");
        assert_eq!(b.len(), 1);
        let Block::Para(ls) = &b[0] else { panic!() };
        assert_eq!(ls.len(), 3); // giữ dòng trống ở giữa (như <br><br> của web)
        assert_eq!(plain("a\n\nb"), "a b");
        assert_eq!(plain("a\r\nb"), "a b");
    }

    #[test]
    fn emoji_va_tieng_viet() {
        let l = first_line("**Chào 😀 bạn**");
        assert_eq!(l[0].text, "Chào 😀 bạn");
        assert!(l[0].bold);
        assert_eq!(plain("_đây là chữ nghiêng_ ạ"), "đây là chữ nghiêng ạ");
    }

    #[test]
    fn chong_treo() {
        // lặp nghìn lần ký hiệu / backtick / spoiler / dấu đóng thiếu → phải xong nhanh (< 1 s)
        let t = std::time::Instant::now();
        for pat in ["*", "**", "_", "__", "~~", "||", "`", "[", "[a](", "<http://", "http://", "***a ", "*a **b ", "@", "> ", "- ", "# "] {
            let s = pat.repeat(3000);
            let _ = parse(&s, &["zay1".to_string()]);
            let _ = plain(&s);
        }
        let s = "*a ".repeat(2000) + &"b* ".repeat(2000);
        let _ = parse(&s, &[]);
        let s = "(".repeat(5000);
        let _ = parse(&s, &[]);
        assert!(t.elapsed().as_secs_f32() < 5.0, "chậm: {:?}", t.elapsed());
    }

    #[test]
    fn cat_do_dai() {
        let s = "a".repeat(MAX_INPUT + 500);
        assert_eq!(plain(&s).chars().count(), MAX_INPUT);
    }

    #[test]
    fn khong_panic_ky_tu_la() {
        for s in ["", " ", "\n", "```", "``` ```", "```\n```", "``", "**", "*", "_", "[", "[]", "[]()", "[a]()", "[a](http://)", "<>", "<http://>", "||", "||||", "~~~~", "\\", "é**é**é", "日本語**太字**です", "#", "# ", "-# ", ">>>", ">>> ", "```é\nx```é", "\u{1}x"] {
            let _ = parse(s, &["abc".to_string()]);
            let _ = plain(s);
        }
    }

    #[test]
    fn vi_du_anh_discord() {
        let b = p("# Tiêu đề\n### nhỏ hơn\n- gạch\n> trích\n`code` và ```khối```");
        assert!(matches!(&b[0], Block::Heading { level: 1, .. }));
        assert!(matches!(&b[1], Block::Heading { level: 3, .. }));
        assert!(matches!(&b[2], Block::List(_)));
        assert!(matches!(&b[3], Block::Quote(_)));
        assert!(matches!(&b[4], Block::Para(_)));
        assert!(matches!(&b[5], Block::Code { .. }));
    }
}
