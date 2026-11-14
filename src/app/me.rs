//! P2 — HỒ SƠ CỦA MÌNH + GHI CHÚ (status). Khớp máy chủ zfamily-v49_93:
//!   • `GET  /api/account/me`            → displayName, pronouns, bio, bannerColor, avatar, banner
//!   • `POST /api/account/profile`       → { displayName ≤32, pronouns ≤40, bio ≤200 } (máy chủ tự kiểm + trả `message`)
//!   • `POST /api/account/avatar|banner` → byte ảnh thô (máy chủ KHÔNG thu nhỏ → app tự cắt giữa + thu nhỏ: 256×256 / 1200×400)
//!   • `DELETE /api/account/avatar|banner`, `POST /api/account/banner-color {color}`
//!   • `GET /api/status/list` · `POST /api/status/create {text, durationHours, audience}` · `DELETE /api/status/<id>`
//!     · `GET /api/status/viewers?id=` (chỉ chủ ghi chú xem được)
//! Quy tắc nhà: mạng ở luồng riêng, kết quả về luồng UI bằng `ui_do`; `Image` dựng trong `ui_do`.

use super::{decode, fetch_decode, force_login, initial, social, story_name, ui_do, C, STORY_MAX_BYTES, W};
use crate::api::{enc, ApiErr};
use crate::slintui::{MainWindow, StoryViewerPerson};
use crate::{fmt, media, picker};
use image::imageops::FilterType;
use serde_json::{json, Value};
use slint::{Color, ComponentHandle, Image, ModelRc, VecModel};
use std::io::Cursor;
use std::path::Path;
use std::sync::Mutex;
use std::thread;

/// Giờ tự huỷ hợp lệ của máy chủ (status.js `ALLOWED_HOURS`) — chỉ số khớp 5 chip trong giao diện
const HOURS: [i64; 5] = [1, 7, 12, 24, 72];
/// Quyền xem — chỉ số khớp 3 chip trong giao diện: 0 Mọi người · 1 Bạn bè · 2 Chỉ mình tôi
const AUDIENCES: [&str; 3] = ["all", "friends", "me"];
/// Ghi chú tối đa 280 ký tự (khớp máy chủ `status.js`: vượt = 400, không còn cắt ngầm)
const NOTE_MAX: usize = 280;

/// Chặn hẳn ở ô nhập: gõ / dán / kéo thả quá 280 ký tự thì phần dư bị bỏ ngay trong ô.
fn note_changed(w: &W, text: String) {
    let n = text.chars().count();
    let (txt, over) = if n > NOTE_MAX { (text.chars().take(NOTE_MAX).collect::<String>(), true) } else { (text, false) };
    let shown = txt.chars().count();
    if let Some(ui) = w.upgrade() {
        if over {
            ui.set_note_text(txt.into());
            ui.set_note_error(format!("Ghi chú tối đa {} ký tự — phần dư đã bị chặn", NOTE_MAX).into());
        } else if !ui.get_note_error().is_empty() && shown < NOTE_MAX {
            ui.set_note_error("".into());
        }
        ui.set_note_count(if shown == 0 { String::new() } else { format!("{}/{}", shown, NOTE_MAX) }.into());
    }
}

/// id ghi chú của mình đang sống (mỗi người chỉ có 1). Giữ ở đây để khỏi đụng `struct Core`.
static MY_NOTE: Mutex<Option<String>> = Mutex::new(None);

/// 9 ô màu banner — đúng thứ tự trong `EditProfilePage` (app.slint)
const SWATCHES: [&str; 9] = ["ef4444", "f97316", "eab308", "22c55e", "14b8a6", "3b82f6", "8b5cf6", "ec4899", "303030"];

const AVATAR_SIDE: (u32, u32) = (256, 256);
const BANNER_SIDE: (u32, u32) = (1200, 400);
/// Trần dung lượng theo máy chủ (accounts-store `MEDIA_LIMITS`): (ảnh tĩnh, ảnh động)
const AVATAR_CAP: (u64, u64) = (1024 * 1024, 3 * 1024 * 1024);
const BANNER_CAP: (u64, u64) = (2 * 1024 * 1024, 8 * 1024 * 1024);

fn parse_hex(s: &str) -> Option<Color> {
    let h = s.trim().trim_start_matches('#');
    if h.len() != 6 {
        return None;
    }
    let v = u32::from_str_radix(h, 16).ok()?;
    Some(Color::from_rgb_u8((v >> 16) as u8, (v >> 8) as u8, v as u8))
}

fn aud_label(a: &str) -> &'static str {
    match a {
        "all" => "Mọi người",
        "me" => "Chỉ mình tôi",
        _ => "Bạn bè",
    }
}

/// "Còn 3 giờ 20 phút"
fn left_text(ms: i64) -> String {
    let m = (ms.max(0) / 60_000) as i64;
    if m < 1 {
        "Sắp hết hạn".into()
    } else if m < 60 {
        format!("Còn {} phút", m)
    } else if m < 24 * 60 {
        format!("Còn {} giờ {} phút", m / 60, m % 60)
    } else {
        format!("Còn {} ngày {} giờ", m / (24 * 60), (m % (24 * 60)) / 60)
    }
}

fn set_ep_msg(w: &W, error: String, info: String) {
    ui_do(w, move |ui| {
        ui.set_ep_busy(false);
        ui.set_ep_error(error.into());
        ui.set_ep_info(info.into());
    });
}

// ───────────────────────────── Sửa hồ sơ ─────────────────────────────

pub(super) fn open_edit_profile(core: C, w: W) {
    ui_do(&w, |ui| {
        ui.set_ep_error("".into());
        ui.set_ep_info("".into());
        ui.set_ep_busy(true);
        ui.set_ep_open(true);
    });
    thread::spawn(move || match core.api.get("/api/account/me") {
        Ok(j) => {
            let s = |k: &str| j[k].as_str().unwrap_or("").to_string();
            let (user, name, pron, bio, color, avatar, banner) =
                (s("user"), s("displayName"), s("pronouns"), s("bio"), s("bannerColor"), s("avatar"), s("banner"));
            core.st.lock().unwrap().me_avatar = avatar.clone();
            let c = parse_hex(&color).unwrap_or_else(|| Color::from_rgb_u8(48, 48, 48));
            ui_do(&w, move |ui| {
                ui.set_ep_user(user.into());
                ui.set_ep_name(name.into());
                ui.set_ep_pronouns(pron.into());
                ui.set_ep_bio(bio.into());
                ui.set_ep_color(c);
                ui.set_ep_busy(false);
            });
            load_my_images(&core, &w, &avatar, &banner);
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_ep_msg(&w, e.text(), String::new()),
    });
}

/// Tải ảnh đại diện + banner của mình vào trang Sửa hồ sơ (luồng nền của người gọi)
fn load_my_images(core: &C, w: &W, avatar: &str, banner: &str) {
    let abuf = if avatar.starts_with('/') { core.api.get_bytes(avatar, 8 * 1024 * 1024).ok().and_then(|b| decode(&b, 256)) } else { None };
    let bbuf = if banner.starts_with('/') { fetch_decode(core, banner, STORY_MAX_BYTES, 720).ok() } else { None };
    ui_do(w, move |ui| {
        match abuf {
            Some(b) => {
                ui.set_ep_avatar(Image::from_rgba8(b));
                ui.set_ep_has_avatar(true);
            }
            None => {
                ui.set_ep_avatar(Image::default());
                ui.set_ep_has_avatar(false);
            }
        }
        match bbuf {
            Some(b) => {
                ui.set_ep_banner(Image::from_rgba8(b));
                ui.set_ep_has_banner(true);
            }
            None => {
                ui.set_ep_banner(Image::default());
                ui.set_ep_has_banner(false);
            }
        }
    });
}

fn save_profile(core: C, w: W, name: String, pron: String, bio: String) {
    ui_do(&w, |ui| {
        ui.set_ep_busy(true);
        ui.set_ep_error("".into());
        ui.set_ep_info("".into());
    });
    thread::spawn(move || {
        let body = json!({ "displayName": name.trim(), "pronouns": pron.trim(), "bio": bio.trim() });
        match core.api.post("/api/account/profile", &body) {
            Ok(j) => {
                let dn = j["displayName"].as_str().unwrap_or("").to_string();
                let me = {
                    let mut st = core.st.lock().unwrap();
                    let me = st.me.clone();
                    if dn.is_empty() {
                        st.display.remove(&me);
                    } else {
                        st.display.insert(me.clone(), dn);
                    }
                    me
                };
                set_ep_msg(&w, String::new(), "Đã lưu hồ sơ".into());
                refresh_profile_if_open(&core, &w, &me);
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => set_ep_msg(&w, e.text(), String::new()),
        }
    });
}

/// Trang hồ sơ của mình đang mở phía sau → tải lại cho khớp
fn refresh_profile_if_open(core: &C, w: &W, me: &str) {
    if core.st.lock().unwrap().profile_user.as_deref() == Some(me) {
        social::load_profile(core, w, me);
    }
}

/// Cắt giữa + thu nhỏ → JPEG (PNG nếu avatar có nền trong suốt). GIF giữ nguyên (ảnh động) nếu không quá trần.
fn prepare_image(path: &Path, kind: &str) -> Result<Vec<u8>, String> {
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
    let (side, cap) = if kind == "avatar" { (AVATAR_SIDE, AVATAR_CAP) } else { (BANNER_SIDE, BANNER_CAP) };
    if s == media::Sniffed::Gif {
        if len > cap.1 {
            return Err(format!("Ảnh động quá nặng (tối đa {})", fmt::bytes(cap.1)));
        }
        return std::fs::read(path).map_err(|_| "Không đọc được tệp".to_string());
    }
    let img = media::load(path)?;
    let has_alpha = img.color().has_alpha();
    let fit = img.resize_to_fill(side.0, side.1, FilterType::Lanczos3);
    let mut out: Vec<u8> = Vec::new();
    let fmt_out = if kind == "avatar" && has_alpha { image::ImageFormat::Png } else { image::ImageFormat::Jpeg };
    let to_write = if fmt_out == image::ImageFormat::Jpeg { image::DynamicImage::ImageRgb8(fit.to_rgb8()) } else { fit };
    to_write.write_to(&mut Cursor::new(&mut out), fmt_out).map_err(|_| "Không xử lý được ảnh".to_string())?;
    if out.len() as u64 > cap.0 {
        return Err(format!("Ảnh quá nặng (tối đa {})", fmt::bytes(cap.0)));
    }
    Ok(out)
}

fn pick_image(core: C, w: W, kind: String) {
    picker::pick(picker::Kind::Media, false, move |res| {
        let list = match res {
            Ok(l) => l,
            Err(e) => return set_ep_msg(&w, e, String::new()),
        };
        let Some(p) = list.into_iter().next() else { return }; // huỷ chọn
        ui_do(&w, |ui| {
            ui.set_ep_busy(true);
            ui.set_ep_error("".into());
            ui.set_ep_info("".into());
        });
        let prepared = prepare_image(&p.path, &kind);
        picker::discard(&p.path);
        let bytes = match prepared {
            Ok(b) => b,
            Err(m) => return set_ep_msg(&w, m, String::new()),
        };
        let total = bytes.len() as u64;
        let mut hook = |_sent: u64| true;
        match core.api.upload(&format!("/api/account/{}", kind), "application/octet-stream", total, Cursor::new(bytes.clone()), &mut hook) {
            Ok(j) => {
                let url = j["url"].as_str().unwrap_or("").to_string();
                let me = {
                    let mut st = core.st.lock().unwrap();
                    if kind == "avatar" {
                        st.me_avatar = url.clone();
                    }
                    st.me.clone()
                };
                let is_avatar = kind == "avatar";
                let buf = decode(&bytes, if is_avatar { 256 } else { 720 });
                ui_do(&w, move |ui| {
                    if let Some(b) = buf {
                        if is_avatar {
                            ui.set_ep_avatar(Image::from_rgba8(b));
                            ui.set_ep_has_avatar(true);
                        } else {
                            ui.set_ep_banner(Image::from_rgba8(b));
                            ui.set_ep_has_banner(true);
                        }
                    }
                    ui.set_ep_busy(false);
                    ui.set_ep_info(if is_avatar { "Đã đổi ảnh đại diện" } else { "Đã đổi banner" }.into());
                });
                if is_avatar {
                    super::ensure_avatars(core.clone(), w.clone(), vec![url]); // header danh sách chat + nơi khác dùng avatar mới
                }
                refresh_profile_if_open(&core, &w, &me);
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => set_ep_msg(&w, e.text(), String::new()),
        }
    });
}

fn remove_image(core: C, w: W, kind: String) {
    ui_do(&w, |ui| {
        ui.set_ep_busy(true);
        ui.set_ep_error("".into());
        ui.set_ep_info("".into());
    });
    thread::spawn(move || match core.api.delete(&format!("/api/account/{}", kind)) {
        Ok(_) => {
            let me = {
                let mut st = core.st.lock().unwrap();
                if kind == "avatar" {
                    st.me_avatar.clear();
                }
                st.me.clone()
            };
            let is_avatar = kind == "avatar";
            ui_do(&w, move |ui| {
                if is_avatar {
                    ui.set_ep_avatar(Image::default());
                    ui.set_ep_has_avatar(false);
                } else {
                    ui.set_ep_banner(Image::default());
                    ui.set_ep_has_banner(false);
                    ui.set_ep_color(Color::from_rgb_u8(48, 48, 48));
                }
                ui.set_ep_busy(false);
                ui.set_ep_info("Đã xoá".into());
            });
            refresh_profile_if_open(&core, &w, &me);
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_ep_msg(&w, e.text(), String::new()),
    });
}

/// Chọn màu banner (máy chủ tự xoá ảnh banner — hai thứ loại trừ nhau). `idx` = ô màu trong giao diện (khớp `SWATCHES`).
fn set_color(core: C, w: W, idx: i32) {
    let Some(hex) = SWATCHES.get(idx.max(0) as usize).map(|h| h.to_string()) else { return };
    let Some(c) = parse_hex(&hex) else { return };
    ui_do(&w, |ui| {
        ui.set_ep_busy(true);
        ui.set_ep_error("".into());
    });
    thread::spawn(move || match core.api.post("/api/account/banner-color", &json!({ "color": hex })) {
        Ok(_) => {
            let me = core.st.lock().unwrap().me.clone();
            ui_do(&w, move |ui| {
                ui.set_ep_color(c);
                ui.set_ep_banner(Image::default());
                ui.set_ep_has_banner(false);
                ui.set_ep_busy(false);
            });
            refresh_profile_if_open(&core, &w, &me);
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_ep_msg(&w, e.text(), String::new()),
    });
}

// ───────────────────────────── Ghi chú ─────────────────────────────

fn set_note_msg(w: &W, error: String) {
    ui_do(w, move |ui| {
        ui.set_note_busy(false);
        ui.set_note_error(error.into());
    });
}

pub(super) fn open_note(core: C, w: W) {
    ui_do(&w, |ui| {
        ui.set_note_error("".into());
        ui.set_note_busy(true);
        ui.set_note_open(true);
        let n = ui.get_note_text().chars().count();
        ui.set_note_count(if n == 0 { String::new() } else { format!("{}/{}", n, NOTE_MAX) }.into());
    });
    thread::spawn(move || load_my_note(&core, &w));
}

/// Đọc ghi chú đang sống của mình (luồng nền của người gọi)
fn load_my_note(core: &C, w: &W) {
    let me = core.st.lock().unwrap().me.clone();
    match core.api.get("/api/status/list") {
        Ok(j) => {
            let mine: Option<Value> = j["statuses"].as_array().and_then(|a| a.iter().find(|s| s["from"].as_str() == Some(me.as_str())).cloned());
            *MY_NOTE.lock().unwrap() = mine.as_ref().and_then(|s| s["id"].as_str()).map(|s| s.to_string());
            let (text, left, aud) = match &mine {
                Some(s) => (
                    s["text"].as_str().unwrap_or("").to_string(),
                    left_text(s["expiresAt"].as_i64().unwrap_or(0) - fmt::now_ms()),
                    aud_label(s["audience"].as_str().unwrap_or("all")).to_string(),
                ),
                None => (String::new(), String::new(), String::new()),
            };
            ui_do(w, move |ui| {
                ui.set_note_cur(text.into());
                ui.set_note_left(left.into());
                ui.set_note_cur_aud(aud.into());
                ui.set_note_busy(false);
            });
        }
        Err(ApiErr::Unauthorized) => force_login(core.clone(), w.clone(), "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_note_msg(w, e.text()),
    }
}

fn note_post(core: C, w: W, text: String, hours_i: i32, aud_i: i32) {
    let t: String = text.trim().to_string();
    if t.is_empty() {
        return set_note_msg(&w, "Hãy nhập nội dung ghi chú".into());
    }
    if t.chars().count() > NOTE_MAX {
        return set_note_msg(&w, format!("Ghi chú tối đa {} ký tự", NOTE_MAX));
    }
    let hours = HOURS[(hours_i.max(0) as usize).min(HOURS.len() - 1)];
    let aud = AUDIENCES[(aud_i.max(0) as usize).min(AUDIENCES.len() - 1)];
    ui_do(&w, |ui| {
        ui.set_note_busy(true);
        ui.set_note_error("".into());
    });
    thread::spawn(move || match core.api.post("/api/status/create", &json!({ "text": t, "durationHours": hours, "audience": aud })) {
        Ok(_) => {
            ui_do(&w, |ui| {
                ui.set_note_text("".into());
                ui.set_note_count("".into());
            });
            load_my_note(&core, &w); // lấy lại id + hạn thật từ máy chủ
            let me = core.st.lock().unwrap().me.clone();
            refresh_profile_if_open(&core, &w, &me);
            social::toast(&w, "Đã đăng ghi chú".into());
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_note_msg(&w, e.text()),
    });
}

fn note_delete(core: C, w: W) {
    let Some(id) = MY_NOTE.lock().unwrap().clone() else { return };
    ui_do(&w, |ui| {
        ui.set_note_busy(true);
        ui.set_note_error("".into());
    });
    thread::spawn(move || match core.api.delete(&format!("/api/status/{}", enc(&id))) {
        Ok(_) => {
            *MY_NOTE.lock().unwrap() = None;
            ui_do(&w, |ui| {
                ui.set_note_cur("".into());
                ui.set_note_left("".into());
                ui.set_note_cur_aud("".into());
                ui.set_note_viewers_open(false);
                ui.set_note_busy(false);
            });
            let me = core.st.lock().unwrap().me.clone();
            refresh_profile_if_open(&core, &w, &me);
            social::toast(&w, "Đã xoá ghi chú".into());
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => set_note_msg(&w, e.text()),
    });
}

/// "Ai đã xem" ghi chú của mình
fn note_viewers(core: C, w: W) {
    let Some(id) = MY_NOTE.lock().unwrap().clone() else { return };
    thread::spawn(move || {
        let j = match core.api.get(&format!("/api/status/viewers?id={}", enc(&id))) {
            Ok(j) => j,
            Err(ApiErr::Unauthorized) => return force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => return set_note_msg(&w, e.text()),
        };
        // (user, avatar url, seenAt, cảm xúc gần nhất)
        let rows: Vec<(String, String, i64, String)> = j["viewers"]
            .as_array()
            .map(|a| {
                a.iter()
                    .map(|v| {
                        (
                            v["user"].as_str().unwrap_or("").to_string(),
                            v["avatar"].as_str().unwrap_or("").to_string(),
                            v["seenAt"].as_i64().unwrap_or(0),
                            v["reaction"].as_str().unwrap_or("").to_string(),
                        )
                    })
                    .collect()
            })
            .unwrap_or_default();
        let urls: Vec<String> = rows.iter().map(|r| r.1.clone()).filter(|a| !a.is_empty()).collect();
        let raw: Vec<(Option<slint::SharedPixelBuffer<slint::Rgba8Pixel>>, String, String, String, String)> = {
            let st = core.st.lock().unwrap();
            rows.iter()
                .map(|(u, a, t, r)| {
                    let name = story_name(&st, u);
                    (st.abuf.get(a).cloned(), initial(&name), name, fmt::ago(*t), r.clone())
                })
                .collect()
        };
        ui_do(&w, move |ui| {
            let items: Vec<StoryViewerPerson> = raw
                .into_iter()
                .map(|(b, ini, name, time, reaction)| {
                    let (avatar, has_avatar) = match b {
                        Some(b) => (Image::from_rgba8(b), true),
                        None => (Image::default(), false),
                    };
                    StoryViewerPerson { avatar, has_avatar, initial: ini.into(), name: name.into(), time: time.into(), reaction: reaction.into() }
                })
                .collect();
            ui.set_note_viewers(ModelRc::new(VecModel::from(items)));
            ui.set_note_viewers_open(true);
        });
        super::ensure_avatars(core, w, urls);
    });
}

// ───────────────────────────── nối callback ─────────────────────────────

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    // Settings → "Hồ sơ của tôi" mở trang hồ sơ của chính mình
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_my_profile(move || {
            let me = core.st.lock().unwrap().me.clone();
            if !me.is_empty() {
                social::open_profile(core.clone(), w.clone(), me);
            }
        });
    }
    // Sửa hồ sơ
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_edit_profile(move || open_edit_profile(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_ep_close(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_ep_open(false);
                ui.set_ep_avatar(Image::default());
                ui.set_ep_banner(Image::default());
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ep_save(move |n, p, b| save_profile(core.clone(), w.clone(), n.to_string(), p.to_string(), b.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ep_pick(move |k| pick_image(core.clone(), w.clone(), k.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ep_remove(move |k| remove_image(core.clone(), w.clone(), k.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ep_set_color(move |i| set_color(core.clone(), w.clone(), i));
    }
    // Ghi chú
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_note(move || open_note(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_note_close(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_note_open(false);
                ui.set_note_viewers_open(false);
            }
        });
    }
    {
        let w = w.clone();
        ui.on_note_changed(move |t| note_changed(&w, t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_note_post(move |t, h, a| note_post(core.clone(), w.clone(), t.to_string(), h, a));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_note_delete(move || note_delete(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_note_show_viewers(move || note_viewers(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_note_viewers_close(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_note_viewers_open(false);
            }
        });
    }
}

/// Đăng xuất → xoá trạng thái riêng của module
pub(super) fn reset() {
    *MY_NOTE.lock().unwrap() = None;
}
