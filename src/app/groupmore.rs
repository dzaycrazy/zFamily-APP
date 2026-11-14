//! v42 — PHẦN CÒN LẠI CỦA PANEL THÔNG TIN NHÓM (mục 4a0 của `.Claude/Readme.md`). Khớp máy chủ zfamily-v49_95 (`Server/Chat/chat-manage.js`):
//!   • ảnh nhóm      `POST /api/chat/conv/avatar   {conversationId, image:"data:image/…;base64,…" | clear:true}`  (≤ ~3 MB; chủ/phó nhóm, hoặc mọi người nếu `editInfo = all`)
//!   • người bị chặn `POST /api/chat/conv/unban    {conversationId, user}`                                        (chỉ chủ nhóm; máy chủ chỉ gửi `banned` cho chủ nhóm)
//!   • AI trong nhóm `POST /api/chat/conv/ai/invite | ai/remove {permanent?} | ai/unblock {conversationId}`       (chỉ chủ nhóm; mời AI còn đòi tài khoản owner — máy chủ trả lỗi thì app hiện nguyên câu)
//!   • biệt danh     `POST /api/chat/conv/nickname {conversationId, user, nickname ≤ 40}`                          (rỗng = xoá; mọi thành viên đều đặt được, cả nhóm cùng thấy)
//!   • nền chat      `POST /api/chat/conv/theme    {conversationId, preset | image | clear:true}`                  (chung cả nhóm; 8 màu sẵn có + ảnh)
//!   • tin tự huỷ    `POST /api/chat/conv/disappear {conversationId, seconds: 0|3600|86400|604800}`
//!   • tắt thông báo `POST /api/chat/conv/prefs    {conversationId, mute: 0 (bật lại) | -1 (mãi mãi) | ms ≤ 30 ngày}` (riêng từng người)
//!   • ghim tin      `POST /api/chat/conv/pin      {conversationId, messageId, pin:false}` (ghim mới: chatops.rs, menu giữ tin) — tối đa 20 tin
//!   • báo cáo       `POST /api/chat/conv/report   {conversationId, reason, detail ≤ 500, user?}`
//! Quy tắc nhà: mạng ở luồng riêng (`groupinfo::act`), kết quả về luồng UI bằng `ui_do`; quyền do MÁY CHỦ quyết (app chỉ ẩn nút).
//! Bảng thao tác dùng lại `ActionSheet` toàn cục với `sheet_ctx = "gi:x:<loại>[:<đối số>]"` (`groupinfo::on_sheet` chuyển sang `on_sheet` ở đây).

use super::groupinfo::{act, confirm, open_sheet};
use super::social::{avatar_of, open_profile, toast};
use super::{img, initial, story_name, State, ui_do, C, W};
use crate::model::{Conv, Msg};
use crate::slintui::{GroupMember, MainWindow, PinRow, ThemeSwatch};
use crate::{fmt, media, picker};
use base64::Engine;
use image::imageops::FilterType;
use serde_json::json;
use slint::{Color, Model, ModelRc, VecModel};
use std::io::Cursor;
use std::path::Path;
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

/// Biệt danh tối đa 40 ký tự · mô tả báo cáo tối đa 500 (khớp `cleanStr` của máy chủ)
const NICK_MAX: usize = 40;
const REPORT_MAX: usize = 500;
/// Ảnh động (GIF) làm ảnh nhóm / nền: trần 2 MB để data URL (base64 ≈ ×1,34) còn dưới giới hạn 4 triệu ký tự của máy chủ
const GIF_CAP: u64 = 2 * 1024 * 1024;
/// Data URL tối đa (máy chủ: `MAX_IMAGE_CHARS` = 4 000 000) — chừa chút dư
const DATA_URL_MAX: usize = 3_900_000;
/// Ảnh nền thu nhỏ về cạnh dài tối đa này (đủ nét cho màn điện thoại, nhẹ để gửi)
const THEME_SIDE: u32 = 1280;
const AVATAR_SIDE: u32 = 256;

/// 8 nền màu sẵn có — KHOÁ phải khớp `THEME_PRESETS` của máy chủ (chat-manage.js). Màu = tông giữa của dải màu ở web (chat-info.js).
const PRESETS: [(&str, &str, (u8, u8, u8)); 8] = [
    ("midnight", "Nửa đêm", (22, 32, 58)),
    ("ocean", "Đại dương", (28, 58, 74)),
    ("forest", "Rừng xanh", (24, 58, 42)),
    ("sunset", "Hoàng hôn", (104, 56, 100)),
    ("rose", "Hồng sẫm", (96, 34, 72)),
    ("violet", "Tím", (48, 36, 112)),
    ("ember", "Than hồng", (78, 28, 22)),
    ("slate", "Xám đá", (34, 40, 50)),
];

/// Việc đang chờ trong ô nhập chữ: "nick:<user>" · "report:<user>:<lý do>" (user rỗng = báo cáo cả nhóm)
static PROMPT: Mutex<String> = Mutex::new(String::new());

fn now_ms() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}

fn preset_color(key: &str) -> Option<Color> {
    PRESETS.iter().find(|p| p.0 == key).map(|p| Color::from_rgb_u8((p.2).0, (p.2).1, (p.2).2))
}

fn preset_label(key: &str) -> &'static str {
    PRESETS.iter().find(|p| p.0 == key).map(|p| p.1).unwrap_or("Màu tuỳ chọn")
}

/// Màu nền khung chat của đoạn này: nền màu sẵn có → (màu, true); còn lại → (trong suốt, false = dùng nền mặc định).
/// Nền ảnh chưa vẽ trong app (chỉ đổi / gỡ được ở panel) — khung chat giữ nền mặc định.
pub(super) fn chat_bg(c: &Conv) -> (Color, bool) {
    match c.theme_preset().and_then(|k| preset_color(&k)) {
        Some(col) => (col, true),
        None => (Color::from_argb_u8(0, 0, 0, 0), false),
    }
}

/// Đoạn này đang bị mình tắt thông báo? (dùng ở `extras::notify_message` để không bắn thông báo hệ thống)
pub(super) fn is_muted(core: &C, cid: &str) -> bool {
    let st = core.st.lock().unwrap();
    st.convs.iter().find(|c| c.id == cid).map(|c| c.is_muted(now_ms())).unwrap_or(false)
}

fn who(st: &State, u: &str) -> String {
    if u == st.me {
        "bạn".to_string()
    } else {
        story_name(st, u)
    }
}

fn snippet_of(m: &Msg) -> String {
    let t: String = m.text.replace('\n', " ").chars().take(60).collect();
    if !t.is_empty() {
        t
    } else if m.voice.is_some() {
        "Tin nhắn thoại".into()
    } else if m.location.is_some() {
        "Vị trí".into()
    } else {
        "Tệp đính kèm".into()
    }
}

fn left_label(ms: i64) -> String {
    let m = (ms / 60_000).max(1);
    if m < 60 {
        format!("{} phút", m)
    } else if m < 1440 {
        format!("{} giờ", (m + 59) / 60)
    } else {
        format!("{} ngày", (m + 1439) / 1440)
    }
}

fn disappear_sub(sec: i64) -> String {
    match sec {
        0 => "Tắt".into(),
        3600 => "Sau 1 giờ".into(),
        86400 => "Sau 1 ngày".into(),
        604800 => "Sau 7 ngày".into(),
        n => format!("Sau {} giây", n),
    }
}

// ───────────────────────────── vẽ phần mới của panel (luồng UI) ─────────────────────────────

/// Gọi từ `groupinfo::sync` (đã giữ khoá `st`) — điền các thuộc tính `gi-*` mới. KHÔNG tải gì ở đây.
pub(super) fn sync_more(st: &State, c: &Conv, ui: &MainWindow) {
    let preset = c.theme_preset();
    let theme_sub: String = if let Some(k) = preset.as_deref() {
        preset_label(k).to_string()
    } else if c.theme_is_image() {
        "Ảnh tuỳ chọn".to_string()
    } else {
        "Mặc định".to_string()
    };
    let swatches: Vec<ThemeSwatch> = PRESETS
        .iter()
        .map(|p| ThemeSwatch {
            key: p.0.into(),
            name: p.1.into(),
            col: Color::from_rgb_u8((p.2).0, (p.2).1, (p.2).2),
            on: preset.as_deref() == Some(p.0),
        })
        .collect();

    let now = now_ms();
    let mu = c.muted_until();
    let mute_sub: String = if mu == -1 {
        "Tắt cho đến khi bật lại".to_string()
    } else if mu > now {
        format!("Tắt thêm {}", left_label(mu - now))
    } else {
        "Đang bật".to_string()
    };

    let pins: Vec<PinRow> = c
        .pinned
        .as_ref()
        .map(|v| {
            v.iter()
                .filter_map(|p| {
                    let id = p.get("id")?.as_str()?.to_string();
                    let by = p.get("by").and_then(|x| x.as_str()).unwrap_or("").to_string();
                    let text = st.msgs.iter().find(|m| m.id == id).map(snippet_of).unwrap_or_else(|| "Tin nhắn đã ghim".to_string());
                    let sub = if by.is_empty() { String::new() } else { format!("Ghim bởi {}", who(st, &by)) };
                    Some(PinRow { id: id.into(), text: text.into(), sub: sub.into() })
                })
                .collect()
        })
        .unwrap_or_default();

    let banned: Vec<GroupMember> = c
        .banned
        .as_ref()
        .map(|v| {
            v.iter()
                .map(|u| {
                    let name = story_name(st, u);
                    let (avatar, has_avatar) = img(st, &avatar_of(st, u));
                    GroupMember { user: u.clone().into(), initial: initial(&name).into(), name: name.into(), avatar, has_avatar, role: "".into(), sub: "Đã bị chặn khỏi nhóm".into(), me: false }
                })
                .collect()
        })
        .unwrap_or_default();

    let ai_sub = if c.ai_blocked {
        "Đã bị chặn vĩnh viễn"
    } else if c.ai_enabled() {
        "Đang ở trong nhóm"
    } else {
        "Chưa có trong nhóm"
    };

    ui.set_gi_theme_sub(theme_sub.into());
    ui.set_gi_has_theme(c.theme.is_some());
    ui.set_gi_swatches(ModelRc::new(VecModel::from(swatches)));
    ui.set_gi_disappear_sub(disappear_sub(c.disappear_secs()).into());
    ui.set_gi_mute_sub(mute_sub.into());
    ui.set_gi_pin_rows(ModelRc::new(VecModel::from(pins)));
    ui.set_gi_banned_rows(ModelRc::new(VecModel::from(banned)));
    ui.set_gi_ai_sub(ai_sub.into());
}

// ───────────────────────────── ảnh nhóm / ảnh nền: chọn → thu nhỏ → data URL ─────────────────────────────

#[derive(Clone, Copy, PartialEq)]
enum Img {
    Avatar,
    Theme,
}

/// Cắt giữa 256×256 (avatar) hoặc thu nhỏ còn cạnh dài ≤ 1280 (nền) → JPEG (PNG nếu avatar có nền trong suốt). GIF giữ nguyên nếu ≤ 2 MB.
fn prepare(path: &Path, kind: Img) -> Result<String, String> {
    let len = std::fs::metadata(path).map(|m| m.len()).map_err(|_| "Không đọc được tệp".to_string())?;
    if len == 0 {
        return Err("Tệp rỗng hoặc không đọc được".into());
    }
    let s = media::sniff(&media::head_of(path)).ok_or("Chỉ hỗ trợ ảnh JPG, PNG, WEBP hoặc GIF")?;
    if s.is_video() {
        return Err("Hãy chọn ảnh, không phải video".into());
    }
    if matches!(s, media::Sniffed::Heic | media::Sniffed::Avif) {
        return Err("Ảnh HEIC/AVIF chưa dùng được ở đây — hãy chọn JPG hoặc PNG".into());
    }
    let (bytes, mime): (Vec<u8>, &str) = if s == media::Sniffed::Gif {
        if len > GIF_CAP {
            return Err(format!("Ảnh động quá nặng (tối đa {})", fmt::bytes(GIF_CAP)));
        }
        (std::fs::read(path).map_err(|_| "Không đọc được tệp".to_string())?, "image/gif")
    } else {
        let img = media::load(path)?;
        let has_alpha = img.color().has_alpha();
        let fit = match kind {
            Img::Avatar => img.resize_to_fill(AVATAR_SIDE, AVATAR_SIDE, FilterType::Lanczos3),
            Img::Theme => {
                if img.width() > THEME_SIDE || img.height() > THEME_SIDE {
                    img.resize(THEME_SIDE, THEME_SIDE, FilterType::Lanczos3)
                } else {
                    img
                }
            }
        };
        let png = kind == Img::Avatar && has_alpha;
        let mut out: Vec<u8> = Vec::new();
        if png {
            fit.write_to(&mut Cursor::new(&mut out), image::ImageFormat::Png).map_err(|_| "Không xử lý được ảnh".to_string())?;
        } else {
            image::DynamicImage::ImageRgb8(fit.to_rgb8()).write_to(&mut Cursor::new(&mut out), image::ImageFormat::Jpeg).map_err(|_| "Không xử lý được ảnh".to_string())?;
        }
        (out, if png { "image/png" } else { "image/jpeg" })
    };
    let url = format!("data:{};base64,{}", mime, base64::engine::general_purpose::STANDARD.encode(&bytes));
    if url.len() > DATA_URL_MAX {
        return Err("Ảnh quá nặng — hãy chọn ảnh nhỏ hơn".into());
    }
    Ok(url)
}

fn pick_image(core: C, w: W, kind: Img) {
    picker::pick(picker::Kind::Media, false, move |res| {
        let list = match res {
            Ok(l) => l,
            Err(e) => return toast(&w, e),
        };
        let Some(p) = list.into_iter().next() else { return }; // huỷ chọn
        ui_do(&w, |ui| ui.set_gi_busy(true));
        let prepared = prepare(&p.path, kind);
        picker::discard(&p.path);
        match prepared {
            Ok(url) => {
                if kind == Img::Avatar {
                    act(core, w, "/api/chat/conv/avatar", json!({ "image": url }), "Đã đổi ảnh nhóm", false);
                } else {
                    act(core, w, "/api/chat/conv/theme", json!({ "image": url }), "Đã đổi nền đoạn chat", false);
                }
            }
            Err(m) => {
                ui_do(&w, |ui| ui.set_gi_busy(false));
                toast(&w, m);
            }
        }
    });
}

// ───────────────────────────── mở các bảng thao tác ─────────────────────────────

fn avatar_menu(core: &C, w: &W) {
    let Some(ui) = w.upgrade() else { return };
    let mut opts: Vec<(&str, &str, bool)> = vec![("pick", "Chọn ảnh mới", false)];
    if ui.get_gi_has_avatar() {
        opts.push(("clear", "Xoá ảnh nhóm", true));
    }
    core.st.lock().unwrap().sheet_ctx = "gi:x:av".to_string();
    open_sheet(&ui, "Ảnh nhóm", opts);
}

fn disappear_menu(core: &C, w: &W) {
    let Some(ui) = w.upgrade() else { return };
    core.st.lock().unwrap().sheet_ctx = "gi:x:dis".to_string();
    open_sheet(&ui, "Tin nhắn tự huỷ (tính từ lúc gửi, chỉ áp cho tin mới)", vec![("0", "Tắt", false), ("3600", "Sau 1 giờ", false), ("86400", "Sau 1 ngày", false), ("604800", "Sau 7 ngày", false)]);
}

fn mute_menu(core: &C, w: &W) {
    let Some(ui) = w.upgrade() else { return };
    let muted = {
        let st = core.st.lock().unwrap();
        let m = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).map(|c| c.is_muted(now_ms())).unwrap_or(false);
        m
    };
    let mut opts: Vec<(&str, &str, bool)> = vec![("3600000", "1 giờ", false), ("28800000", "8 giờ", false), ("86400000", "24 giờ", false), ("604800000", "7 ngày", false), ("-1", "Cho đến khi tôi bật lại", false)];
    if muted {
        opts.insert(0, ("0", "Bật lại thông báo", false));
    }
    core.st.lock().unwrap().sheet_ctx = "gi:x:mute".to_string();
    open_sheet(&ui, "Tắt thông báo đoạn chat này", opts);
}

fn ai_menu(core: &C, w: &W) {
    let Some(ui) = w.upgrade() else { return };
    let (blocked, on) = {
        let st = core.st.lock().unwrap();
        let r = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).map(|c| (c.ai_blocked, c.ai_enabled())).unwrap_or((false, false));
        r
    };
    let opts: Vec<(&str, &str, bool)> = if blocked {
        vec![("unblock", "Gỡ chặn AI", false)]
    } else if on {
        vec![("remove", "Cho AI rời nhóm", false), ("perm", "Xoá AI vĩnh viễn", true)]
    } else {
        vec![("invite", "Mời AI vào nhóm", false)]
    };
    core.st.lock().unwrap().sheet_ctx = "gi:x:ai".to_string();
    open_sheet(&ui, "Trợ lý AI trong nhóm", opts);
}

fn pin_tap(core: &C, w: &W, i: i32) {
    let Some(ui) = w.upgrade() else { return };
    let Some(row) = ui.get_gi_pin_rows().row_data(i.max(0) as usize) else { return };
    core.st.lock().unwrap().sheet_ctx = format!("gi:x:pin:{}", row.id);
    open_sheet(&ui, &row.text, vec![("unpin", "Bỏ ghim", false)]);
}

fn ban_tap(core: &C, w: &W, i: i32) {
    let Some(ui) = w.upgrade() else { return };
    let Some(row) = ui.get_gi_banned_rows().row_data(i.max(0) as usize) else { return };
    core.st.lock().unwrap().sheet_ctx = format!("gi:x:ban:{}", row.user);
    open_sheet(&ui, &row.name, vec![("profile", "Xem hồ sơ", false), ("unban", "Gỡ chặn khỏi nhóm", false)]);
}

/// Báo cáo: bước 1 = chọn lý do. `user` rỗng = báo cáo cả đoạn chat
pub(super) fn report_start(core: &C, ui: &MainWindow, user: &str) {
    core.st.lock().unwrap().sheet_ctx = format!("gi:x:rr:{}", user);
    open_sheet(
        ui,
        "Báo cáo vì lý do gì?",
        vec![("spam", "Spam", false), ("harass", "Quấy rối / bắt nạt", false), ("inappropriate", "Nội dung không phù hợp", false), ("scam", "Lừa đảo", false), ("other", "Lý do khác", false)],
    );
}

/// Biệt danh: mở ô nhập với biệt danh hiện có (nếu có)
pub(super) fn ask_nick(core: &C, ui: &MainWindow, user: &str) {
    let (cur, name) = {
        let st = core.st.lock().unwrap();
        let nick = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).and_then(|c| c.nickname_of(user));
        (nick.unwrap_or_default(), story_name(&st, user))
    };
    *PROMPT.lock().unwrap() = format!("nick:{}", user);
    ui.set_gi_prompt_title(format!("Biệt danh cho {}", name).into());
    ui.set_gi_prompt_hint("Mọi người trong nhóm đều thấy biệt danh này. Để trống để xoá.".into());
    ui.set_gi_prompt_text(cur.into());
    ui.set_gi_prompt_open(true);
}

// ───────────────────────────── xử lý lựa chọn ─────────────────────────────

/// Gọi từ `groupinfo::on_sheet` khi `sheet_ctx` bắt đầu bằng "gi:x:". `key` = khoá của lựa chọn.
pub(super) fn on_sheet(core: &C, w: &W, ui: &MainWindow, ctx: &str, key: &str) {
    let rest = ctx.strip_prefix("gi:x:").unwrap_or("");
    let (kind, arg) = rest.split_once(':').unwrap_or((rest, ""));
    let (core2, w2) = (core.clone(), w.clone());
    match kind {
        "av" => match key {
            "pick" => pick_image(core2, w2, Img::Avatar),
            "clear" => act(core2, w2, "/api/chat/conv/avatar", json!({ "clear": true }), "Đã xoá ảnh nhóm", false),
            _ => {}
        },
        "dis" => {
            if let Ok(sec) = key.parse::<i64>() {
                let done = if sec == 0 { "Đã tắt tin nhắn tự huỷ" } else { "Đã bật tin nhắn tự huỷ" };
                act(core2, w2, "/api/chat/conv/disappear", json!({ "seconds": sec }), done, false);
            }
        }
        "mute" => {
            if let Ok(ms) = key.parse::<i64>() {
                let done = if ms == 0 { "Đã bật lại thông báo" } else { "Đã tắt thông báo" };
                act(core2, w2, "/api/chat/conv/prefs", json!({ "mute": ms }), done, false);
            }
        }
        "ai" => match key {
            "invite" => act(core2, w2, "/api/chat/conv/ai/invite", json!({}), "Đã mời AI vào nhóm", false),
            "remove" => act(core2, w2, "/api/chat/conv/ai/remove", json!({ "permanent": false }), "Đã cho AI rời nhóm", false),
            "unblock" => act(core2, w2, "/api/chat/conv/ai/unblock", json!({}), "Đã gỡ chặn AI", false),
            "perm" => confirm(core, ui, "gi:x:aiperm".to_string(), "Xoá AI vĩnh viễn? Không mời lại được cho đến khi bạn gỡ chặn.", "Xoá AI vĩnh viễn"),
            _ => {}
        },
        "aiperm" => {
            if key == "go" {
                act(core2, w2, "/api/chat/conv/ai/remove", json!({ "permanent": true }), "Đã xoá AI khỏi nhóm vĩnh viễn", false);
            }
        }
        "pin" => {
            if key == "unpin" {
                act(core2, w2, "/api/chat/conv/pin", json!({ "messageId": arg, "pin": false }), "Đã bỏ ghim", false);
            }
        }
        "ban" => match key {
            "profile" => open_profile(core2, w2, arg.to_string()),
            "unban" => act(core2, w2, "/api/chat/conv/unban", json!({ "user": arg }), "Đã gỡ chặn", false),
            _ => {}
        },
        "rr" => {
            // bước 2 của báo cáo: mô tả thêm (không bắt buộc) trong ô nhập
            *PROMPT.lock().unwrap() = format!("report:{}:{}", arg, key);
            ui.set_gi_prompt_title("Mô tả thêm (không bắt buộc)".into());
            ui.set_gi_prompt_hint("Mô tả nội dung cần báo cáo. Quản trị viên sẽ xem 15 tin gần nhất của đoạn chat.".into());
            ui.set_gi_prompt_text("".into());
            ui.set_gi_prompt_open(true);
        }
        _ => {}
    }
}

fn theme_pick(core: C, w: W, key: String) {
    if key == "image" {
        return pick_image(core, w, Img::Theme);
    }
    if key == "clear" {
        return act(core, w, "/api/chat/conv/theme", json!({ "clear": true }), "Đã gỡ nền đoạn chat", false);
    }
    if let Some(p) = key.strip_prefix("pr:") {
        if PRESETS.iter().any(|x| x.0 == p) {
            act(core, w, "/api/chat/conv/theme", json!({ "preset": p }), "Đã đổi nền đoạn chat", false);
        }
    }
}

/// Ô nhập chữ: bấm OK
fn prompt_ok(core: C, w: W, text: String) {
    let ctx = PROMPT.lock().unwrap().clone();
    ui_do(&w, |ui| ui.set_gi_prompt_open(false));
    if let Some(user) = ctx.strip_prefix("nick:") {
        let nick: String = text.trim().chars().take(NICK_MAX).collect();
        let done = if nick.is_empty() { "Đã xoá biệt danh" } else { "Đã đặt biệt danh" };
        act(core, w, "/api/chat/conv/nickname", json!({ "user": user, "nickname": nick }), done, false);
    } else if let Some(rest) = ctx.strip_prefix("report:") {
        let (user, reason) = rest.split_once(':').unwrap_or(("", "other"));
        let detail: String = text.trim().chars().take(REPORT_MAX).collect();
        let mut body = json!({ "reason": reason, "detail": detail });
        if !user.is_empty() {
            body["user"] = json!(user);
        }
        act(core, w, "/api/chat/conv/report", body, "Đã gửi báo cáo cho quản trị viên", false);
    }
}

/// Chặn hẳn ở ô nhập: gõ / dán quá giới hạn → cắt ngay trong ô
fn prompt_changed(w: &W, text: String) {
    let max = if PROMPT.lock().unwrap().starts_with("nick:") { NICK_MAX } else { REPORT_MAX };
    if text.chars().count() > max {
        if let Some(ui) = w.upgrade() {
            ui.set_gi_prompt_text(text.chars().take(max).collect::<String>().into());
            toast(w, format!("Tối đa {} ký tự", max));
        }
    }
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_avatar_menu(move || avatar_menu(&core, &w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_theme_pick(move |k| theme_pick(core.clone(), w.clone(), k.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_disappear_tap(move || disappear_menu(&core, &w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_mute_tap(move || mute_menu(&core, &w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_ai_tap(move || ai_menu(&core, &w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_pin_tap(move |i| pin_tap(&core, &w, i));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_ban_tap(move |i| ban_tap(&core, &w, i));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_report(move || {
            if let Some(ui) = w.upgrade() {
                report_start(&core, &ui, "");
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_prompt_ok(move |t| prompt_ok(core.clone(), w.clone(), t.to_string()));
    }
    {
        let w = w.clone();
        ui.on_gi_prompt_changed(move |t| prompt_changed(&w, t.to_string()));
    }
}
