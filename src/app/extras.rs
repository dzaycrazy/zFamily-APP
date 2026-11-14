//! v36 — các phần còn thiếu của app so với máy chủ: Thông báo (chuông) · Nhạc · AI (chọn mô hình + prompt) ·
//! tin nhắn thoại (ghi âm / phát) · phát video · gọi thoại/video 1-1.
//!
//! Rust chỉ lo UI + gọi API; phần "nói chuyện với Android" (phát/ghi âm, video, thông báo hệ thống, WebRTC) nằm ở
//! `android/.../ZfBridge.java` + `CallActivity.java` + `call-web/src/call.ts`, nối qua `crate::native`.
//! AI do MÁY CHỦ lo: app chỉ gửi `aiModel`/`aiEffort` kèm tin và hiện danh sách model + khung sửa prompt.
//!
//! Route máy chủ dùng ở đây (đã đối chiếu mã nguồn zfamily-v49_92):
//!   GET /api/notify/count|list · POST /api/notify/read|remove|clear   (SSE: notif_new, notif_read)
//!   GET /api/music/search?q=                                          (kết quả iTunes: id,title,artist,artwork,preview 30s)
//!   GET /api/ai/models · GET|POST /api/ai/prompt · POST /api/ai/prompt/assist (chỉ owner)
//!   POST /api/chat/upload-voice {data(base64),mime,duration} → {voiceId} · POST /api/chat/send {voiceId,voiceDuration}
//!   GET /api/chat/voice/<id> · GET /api/chat/video/<id>
//!   POST /api/call/start|accept|decline|end|signal · GET /api/call/ice   (SSE: call_incoming/accepted/signal/ended/taken…)

use super::{apply_send_result, force_login, initial, open_conversation, social, ui_do, C, W};
use crate::api::{enc, ApiErr};
use crate::fmt;
use crate::model::Msg;
use crate::slintui::{ListRow, MainWindow};
use crate::{config, native, store};
use base64::Engine;
use serde_json::{json, Value};
use slint::{ComponentHandle, ModelRc, VecModel};
use std::thread;
use std::time::{Duration, Instant};

#[derive(Clone)]
struct Track {
    id: String,
    title: String,
    artist: String,
    preview: String,
}

#[derive(Clone)]
struct Incoming {
    id: String,
    conv: String,
    video: bool,
    from: String,
    name: String,
}

#[derive(Default)]
pub(super) struct Ex {
    /// danh sách đang mở: "" | notif | music | ai
    pub(super) mode: String,
    notif: Vec<Value>,
    tracks: Vec<Track>,
    now: Option<Track>,
    playing: bool,
    /// địa chỉ tin thoại đang phát (rỗng = không phát thoại)
    voice_url: String,
    /// `/api/ai/models` (nguyên văn)
    ai: Option<Value>,
    ai_model: String,
    ai_effort: String,
    ai_loading: bool,
    recording: bool,
    rec_started: Option<Instant>,
    rec_gen: u64,
    incoming: Option<Incoming>,
    active_call: Option<String>,
    search_gen: u64,
}

fn s(v: &Value) -> String {
    v.as_str().unwrap_or("").to_string()
}

/// Chuỗi theo ngôn ngữ: "abc" hoặc {vi, en}
fn loc(v: &Value) -> String {
    match v {
        Value::String(x) => x.clone(),
        Value::Object(_) => {
            let vi = s(&v["vi"]);
            if vi.is_empty() { s(&v["en"]) } else { vi }
        }
        _ => String::new(),
    }
}

pub(super) fn set_rows(ui: &MainWindow, v: Vec<ListRow>) {
    ui.set_lp_rows(ModelRc::new(VecModel::from(v)));
}

pub(super) fn row(id: &str, title: &str, sub: &str, lead: &str, badge: &str, unread: bool, selected: bool) -> ListRow {
    ListRow { id: id.into(), title: title.into(), sub: sub.into(), lead: lead.into(), badge: badge.into(), unread, selected }
}

pub(super) fn open_list(ui: &MainWindow, mode: &str, title: &str, searchable: bool, placeholder: &str) {
    ui.set_lp_title(title.into());
    ui.set_lp_searchable(searchable);
    ui.set_lp_placeholder(placeholder.into());
    ui.set_lp_note("".into());
    ui.set_lp_action1("".into());
    ui.set_lp_action2("".into());
    ui.set_lp_empty("Chưa có gì".into());
    ui.set_lp_loading(true);
    set_rows(ui, Vec::new());
    ui.set_lp_open(true);
    let _ = mode;
}

// ───────────────────────────── khởi tạo ─────────────────────────────

/// Gọi sau khi vào app: nạp lựa chọn AI đã lưu, số thông báo chưa đọc, và đặt bộ nghe sự kiện từ Java
pub(super) fn on_boot(core: C, w: W) {
    let saved = store::load();
    {
        let mut st = core.st.lock().unwrap();
        st.ex.ai_model = saved.ai_model;
        st.ex.ai_effort = saved.ai_effort;
    }
    {
        let (core, w) = (core.clone(), w.clone());
        native::set_listener(move |op, arg| on_native_event(&core, &w, op, arg));
    }
    thread::spawn(move || {
        if let Ok(j) = core.api.get("/api/notify/count") {
            let n = j["unread"].as_i64().unwrap_or(0) as i32;
            ui_do(&w, move |ui| ui.set_notif_unread(n));
        }
    });
}

fn on_native_event(core: &C, w: &W, op: &str, arg: &str) {
    match op {
        "audio_done" => {
            core.st.lock().unwrap().ex.playing = false;
            push_np(core, w);
        }
        "audio_error" => {
            core.st.lock().unwrap().ex.playing = false;
            push_np(core, w);
            social::toast(w, if arg.is_empty() { "Không phát được".into() } else { arg.to_string() });
        }
        "rec_limit" => {
            let (c, w2) = (core.clone(), w.clone());
            thread::spawn(move || rec_stop_and_send(c, w2));
        }
        "call_closed" => {
            let mut st = core.st.lock().unwrap();
            st.ex.active_call = None;
        }
        // v38: app lên / xuống nền → báo trạng thái hoạt động (Trực tuyến ↔ Bận), xem presence.rs
        "fg" => super::presence::on_foreground(core, true),
        "bg" => super::presence::on_foreground(core, false),
        _ => {}
    }
}

// ───────────────────────────── gắn callback ─────────────────────────────

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    {
        let (core, w) = (core.clone(), w.clone());
        ui.global::<crate::slintui::Media>().on_play(move |url, kind| play_media(core.clone(), w.clone(), url.to_string(), kind.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_notif(move || open_notif(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_music(move || open_music(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_ai_models(move || open_ai_models(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_chat_ai_chip_tap(move || open_ai_models(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_ai_prompt(move || open_ai_prompt(core.clone(), w.clone()));
    }
    {
        let w2 = w.clone();
        let core2 = core.clone();
        ui.on_lp_back(move || {
            core2.st.lock().unwrap().ex.mode.clear();
            ui_do(&w2, |ui| ui.set_lp_open(false));
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_lp_search(move |q| search_music(core.clone(), w.clone(), q.trim().to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_lp_tap(move |id| on_row_tap(core.clone(), w.clone(), id.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_lp_action(move |n| on_list_action(core.clone(), w.clone(), n));
    }
    {
        let w = w.clone();
        ui.on_pp_back(move || ui_do(&w, |ui| ui.set_pp_open(false)));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pp_save(move |t| save_prompt(core.clone(), w.clone(), t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pp_assist(move |r, t| assist_prompt(core.clone(), w.clone(), r.to_string(), t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_np_toggle(move || {
            let core = core.clone();
            let w = w.clone();
            thread::spawn(move || {
                match native::call("audio_toggle", "") {
                    Ok(r) => core.st.lock().unwrap().ex.playing = r == "playing",
                    Err(e) => social::toast(&w, e),
                }
                push_np(&core, &w);
            });
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_np_stop(move || {
            let _ = native::call("audio_stop", "");
            {
                let mut st = core.st.lock().unwrap();
                st.ex.now = None;
                st.ex.playing = false;
                st.ex.voice_url.clear();
            }
            push_np(&core, &w);
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_play_media(move |url, kind| play_media(core.clone(), w.clone(), url.to_string(), kind.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_rec_toggle(move || rec_toggle(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_rec_cancel(move || rec_cancel(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_chat_call(move |video| start_call(core.clone(), w.clone(), video));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ic_accept(move || accept_call(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ic_decline(move || decline_call(core.clone(), w.clone()));
    }
}

// ───────────────────────────── SSE ─────────────────────────────

/// true = sự kiện này đã được xử lý ở đây
pub(super) fn on_event(core: &C, w: &W, ev: &Value) -> bool {
    let kind = ev["type"].as_str().unwrap_or("");
    match kind {
        "notif_new" => {
            let n = ev["unread"].as_i64().unwrap_or(0) as i32;
            ui_do(w, move |ui| ui.set_notif_unread(n));
            let quiet = ev["quiet"].as_bool().unwrap_or(false);
            let item = ev["item"].clone();
            let (text, mode) = {
                let st = core.st.lock().unwrap();
                (notif_title(&st, &item), st.ex.mode.clone())
            };
            if !quiet {
                let _ = native::call("notify", &json!({ "title": "zFamily", "body": text, "tag": "notif" }).to_string());
            }
            if mode == "notif" {
                load_notifs(core.clone(), w.clone());
            }
            true
        }
        "notif_read" => {
            let n = ev["unread"].as_i64().unwrap_or(0) as i32;
            ui_do(w, move |ui| ui.set_notif_unread(n));
            if core.st.lock().unwrap().ex.mode == "notif" {
                load_notifs(core.clone(), w.clone());
            }
            true
        }
        "ai_models" => {
            core.st.lock().unwrap().ex.ai = None;
            true
        }
        "call_incoming" => {
            on_call_incoming(core, w, ev);
            true
        }
        k if k.starts_with("call_") => {
            on_call_event(core, w, ev);
            true
        }
        _ => false,
    }
}

/// Tin mới ở đoạn chat không đang mở → thông báo hệ thống (Java chỉ hiện khi app đang ở nền)
pub(super) fn notify_message(core: &C, m: &Msg) {
    if super::groupmore::is_muted(core, &m.conversation_id) {
        return; // mình đã tắt thông báo đoạn này (panel Thông tin → Tắt thông báo)
    }
    let (title, body) = {
        let st = core.st.lock().unwrap();
        let name = st.names.get(&m.from).or_else(|| st.display.get(&m.from)).cloned().unwrap_or_else(|| m.from.clone());
        let body: String = if !m.text.is_empty() {
            m.text.chars().take(120).collect()
        } else if m.voice.is_some() {
            "Tin nhắn thoại".into()
        } else {
            "Đã gửi một tệp đính kèm".into()
        };
        (name, body)
    };
    let _ = native::call("notify", &json!({ "title": title, "body": body, "tag": format!("msg:{}", m.conversation_id) }).to_string());
}

// ───────────────────────────── Thông báo ─────────────────────────────

fn display_name(st: &super::State, user: &str) -> String {
    st.display.get(user).cloned().filter(|n| !n.is_empty()).unwrap_or_else(|| user.to_string())
}

fn notif_who(st: &super::State, it: &Value) -> String {
    let first = it["actors"].as_array().and_then(|a| a.first()).and_then(|x| x.as_str()).unwrap_or_else(|| it["actor"].as_str().unwrap_or("")).to_string();
    let n = it["n"].as_i64().unwrap_or(1).max(1);
    let name = display_name(st, &first);
    if n > 1 {
        format!("{} và {} người khác", name, n - 1)
    } else {
        name
    }
}

fn notif_title(st: &super::State, it: &Value) -> String {
    let who = notif_who(st, it);
    let emoji = s(&it["emoji"]);
    let verb = match it["type"].as_str().unwrap_or("") {
        "mention" => "đã nhắc đến bạn".to_string(),
        "chatLoc" => "đang chia sẻ vị trí trực tiếp".to_string(),
        "friend" => match it["sub"].as_str().unwrap_or("") {
            "accept" | "accepted" => "đã chấp nhận lời mời kết bạn".to_string(),
            _ => "đã gửi lời mời kết bạn".to_string(),
        },
        "fdReact" => format!("đã bày tỏ cảm xúc {} về bài viết của bạn", emoji),
        "fdComment" => "đã bình luận bài viết của bạn".to_string(),
        "fdShare" => "đã chia sẻ bài viết của bạn".to_string(),
        "fdPost" => "đã đăng bài viết mới".to_string(),
        "stReact" => format!("đã thả {} vào tin của bạn", emoji),
        "quest" => return if s(&it["text"]).is_empty() { "Bạn hoàn thành một nhiệm vụ".into() } else { s(&it["text"]) },
        _ => "có hoạt động mới".to_string(),
    };
    format!("{} {}", who, verb)
}

fn render_notif(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let rows: Vec<ListRow> = st
        .ex
        .notif
        .iter()
        .map(|it| {
            let who = notif_who(&st, it);
            let text = s(&it["text"]);
            let ago = fmt::ago(it["ts"].as_i64().unwrap_or(0));
            let sub = if text.is_empty() { ago } else { format!("“{}” · {}", text, ago) };
            row(&it["id"].as_i64().unwrap_or(0).to_string(), &notif_title(&st, it), &sub, &initial(&who), "", !it["read"].as_bool().unwrap_or(false), false)
        })
        .collect();
    drop(st);
    ui.set_lp_loading(false);
    set_rows(ui, rows);
}

fn open_notif(core: C, w: W) {
    core.st.lock().unwrap().ex.mode = "notif".into();
    ui_do(&w, |ui| {
        open_list(&ui, "notif", "Thông báo", false, "");
        ui.set_lp_action1("Đọc hết".into());
        ui.set_lp_action2("Xoá hết".into());
        ui.set_lp_empty("Chưa có thông báo nào".into());
    });
    load_notifs(core, w);
}

fn load_notifs(core: C, w: W) {
    thread::spawn(move || match core.api.get("/api/notify/list?limit=60") {
        Ok(j) => {
            let items: Vec<Value> = j["items"].as_array().cloned().unwrap_or_default();
            let n = j["unread"].as_i64().unwrap_or(0) as i32;
            core.st.lock().unwrap().ex.notif = items;
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                ui.set_notif_unread(n);
                render_notif(&core2, &ui);
            });
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_lp_loading(false);
                ui.set_lp_empty(m.into());
            });
        }
    });
}

fn on_notif_tap(core: C, w: W, id: i64) {
    let item = {
        let mut st = core.st.lock().unwrap();
        let it = st.ex.notif.iter_mut().find(|x| x["id"].as_i64() == Some(id));
        match it {
            Some(x) => {
                x["read"] = json!(true);
                Some(x.clone())
            }
            None => None,
        }
    };
    let Some(item) = item else { return };
    {
        let core = core.clone();
        thread::spawn(move || {
            let _ = core.api.post("/api/notify/read", &json!({ "ids": [id] }));
        });
    }
    let typ = s(&item["type"]);
    let cid = if !s(&item["cid"]).is_empty() { s(&item["cid"]) } else { s(&item["ref"]) };
    let actor = s(&item["actor"]);
    core.st.lock().unwrap().ex.mode.clear();
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        ui.set_lp_open(false);
        if (typ == "mention" || typ == "chatLoc") && !cid.is_empty() {
            open_conversation(&core2, &ui, cid);
        } else if !actor.is_empty() && actor != "zFamily" {
            social::open_profile(core2.clone(), ui.as_weak(), actor);
        }
    });
}

fn on_list_action(core: C, w: W, n: i32) {
    let mode = core.st.lock().unwrap().ex.mode.clone();
    if mode == "downloads" {
        return super::dl::on_action(&core, &w, n);
    }
    if mode != "notif" {
        return;
    }
    thread::spawn(move || {
        let r = if n == 1 { core.api.post("/api/notify/read", &json!({ "all": true })) } else { core.api.post("/api/notify/clear", &json!({})) };
        match r {
            Ok(_) => {
                if n == 2 {
                    core.st.lock().unwrap().ex.notif.clear();
                }
                load_notifs(core, w);
            }
            Err(e) => social::toast(&w, e.text()),
        }
    });
}

// ───────────────────────────── Nhạc ─────────────────────────────

fn render_music(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let rows: Vec<ListRow> = st
        .ex
        .tracks
        .iter()
        .map(|t| {
            let on = st.ex.now.as_ref().map(|n| n.id == t.id).unwrap_or(false);
            row(&t.id, &t.title, &t.artist, "♪", if on && st.ex.playing { "❚❚" } else { "▶" }, false, on)
        })
        .collect();
    drop(st);
    ui.set_lp_loading(false);
    set_rows(ui, rows);
}

fn open_music(core: C, w: W) {
    core.st.lock().unwrap().ex.mode = "music".into();
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        open_list(&ui, "music", "Nhạc", true, "Tìm bài hát, nghệ sĩ…");
        ui.set_lp_note("Nghe thử 30 giây (nguồn: iTunes). Nhập từ khoá rồi bấm Enter.".into());
        ui.set_lp_empty("Chưa có kết quả".into());
        render_music(&core2, &ui);
        ui.set_lp_loading(false);
    });
}

fn search_music(core: C, w: W, q: String) {
    if core.st.lock().unwrap().ex.mode != "music" || q.chars().count() < 2 {
        return;
    }
    let gen = {
        let mut st = core.st.lock().unwrap();
        st.ex.search_gen += 1;
        st.ex.search_gen
    };
    ui_do(&w, |ui| ui.set_lp_loading(true));
    thread::spawn(move || {
        let r = core.api.get(&format!("/api/music/search?q={}", enc(&q)));
        if core.st.lock().unwrap().ex.search_gen != gen {
            return; // có lần tìm mới hơn
        }
        match r {
            Ok(j) => {
                let tracks: Vec<Track> = j["results"]
                    .as_array()
                    .map(|a| {
                        a.iter()
                            .filter(|t| !s(&t["preview"]).is_empty())
                            .map(|t| Track { id: s(&t["id"]), title: s(&t["title"]), artist: s(&t["artist"]), preview: s(&t["preview"]) })
                            .collect()
                    })
                    .unwrap_or_default();
                core.st.lock().unwrap().ex.tracks = tracks;
                let core2 = core.clone();
                ui_do(&w, move |ui| {
                    ui.set_lp_empty("Không tìm thấy bài nào".into());
                    render_music(&core2, &ui);
                });
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_lp_loading(false);
                    ui.set_lp_empty(m.into());
                });
            }
        }
    });
}

fn play_track(core: C, w: W, id: String) {
    let t = {
        let st = core.st.lock().unwrap();
        st.ex.tracks.iter().find(|t| t.id == id).cloned()
    };
    let Some(t) = t else { return };
    // chạm lại đúng bài đang phát → tạm dừng / phát tiếp
    let same = {
        let st = core.st.lock().unwrap();
        st.ex.now.as_ref().map(|n| n.id == t.id).unwrap_or(false)
    };
    thread::spawn(move || {
        if same {
            match native::call("audio_toggle", "") {
                Ok(r) => core.st.lock().unwrap().ex.playing = r == "playing",
                Err(e) => social::toast(&w, e),
            }
        } else {
            match native::call("audio_play", &json!({ "url": t.preview, "title": t.title }).to_string()) {
                Ok(_) => {
                    let mut st = core.st.lock().unwrap();
                    st.ex.now = Some(t);
                    st.ex.playing = true;
                    st.ex.voice_url.clear();
                }
                Err(e) => return social::toast(&w, e),
            }
        }
        push_np(&core, &w);
    });
}

/// Cập nhật thanh nhạc nhỏ + biểu tượng ▶/❚❚ trong danh sách
fn push_np(core: &C, w: &W) {
    let (title, artist, playing, music_open) = {
        let st = core.st.lock().unwrap();
        match &st.ex.now {
            Some(t) => (t.title.clone(), t.artist.clone(), st.ex.playing, st.ex.mode == "music"),
            None => (String::new(), String::new(), false, st.ex.mode == "music"),
        }
    };
    let core2 = core.clone();
    ui_do(w, move |ui| {
        ui.set_np_title(title.into());
        ui.set_np_artist(artist.into());
        ui.set_np_playing(playing);
        if music_open {
            render_music(&core2, &ui);
        }
    });
}

// ───────────────────────────── Dòng chạm trong danh sách ─────────────────────────────

fn on_row_tap(core: C, w: W, id: String) {
    let mode = core.st.lock().unwrap().ex.mode.clone();
    match mode.as_str() {
        "notif" => {
            if let Ok(n) = id.parse::<i64>() {
                on_notif_tap(core, w, n);
            }
        }
        "music" => play_track(core, w, id),
        "ai" => pick_ai(core, w, id),
        "downloads" => super::dl::on_row(&core, &w, id),
        _ => {}
    }
}

// ───────────────────────────── AI (chỉ UI — máy chủ lo phần còn lại) ─────────────────────────────

fn ai_default(ai: &Value, key: &str) -> String {
    s(&ai["defaults"][key])
}

fn effective_model(st: &super::State) -> String {
    if !st.ex.ai_model.is_empty() {
        return st.ex.ai_model.clone();
    }
    st.ex.ai.as_ref().map(|a| ai_default(a, "model")).unwrap_or_default()
}

fn effective_effort(st: &super::State) -> String {
    if !st.ex.ai_effort.is_empty() {
        return st.ex.ai_effort.clone();
    }
    st.ex.ai.as_ref().map(|a| ai_default(a, "effort")).unwrap_or_default()
}

fn chip_text(st: &super::State) -> String {
    let Some(ai) = &st.ex.ai else { return "Mô hình AI".into() };
    let mid = effective_model(st);
    let m = ai["models"].as_array().and_then(|a| a.iter().find(|m| s(&m["id"]) == mid));
    let Some(m) = m else { return "Mô hình AI".into() };
    let mut out = s(&m["name"]);
    if m["efforts"].as_bool().unwrap_or(false) {
        let eid = effective_effort(st);
        if let Some(e) = ai["efforts"].as_array().and_then(|a| a.iter().find(|e| s(&e["id"]) == eid)) {
            out = format!("{} · {}", out, loc(&e["name"]));
        }
    }
    out
}

fn render_ai(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let Some(ai) = &st.ex.ai else { return };
    let cur = effective_model(&st);
    let cur_eff = effective_effort(&st);
    let mut rows: Vec<ListRow> = Vec::new();
    let mut has_eff = false;
    for m in ai["models"].as_array().cloned().unwrap_or_default() {
        let id = s(&m["id"]);
        let on = id == cur;
        if on && m["efforts"].as_bool().unwrap_or(false) {
            has_eff = true;
        }
        let sub = {
            let d = s(&m["desc"]);
            let b = s(&m["badge"]);
            match (d.is_empty(), b.is_empty()) {
                (true, true) => String::new(),
                (false, true) => d,
                (true, false) => b,
                (false, false) => format!("{} · {}", b, d),
            }
        };
        rows.push(row(&id, &s(&m["name"]), &sub, &initial(&s(&m["name"])), if on { "✓" } else { "" }, false, on));
    }
    if has_eff {
        for e in ai["efforts"].as_array().cloned().unwrap_or_default() {
            let id = s(&e["id"]);
            let on = id == cur_eff;
            let rec = if e["recommended"].as_bool().unwrap_or(false) { "Khuyên dùng" } else { "" };
            rows.push(row(&format!("e:{}", id), &format!("Mức nỗ lực: {}", loc(&e["name"])), rec, "⚡", if on { "✓" } else { "" }, false, on));
        }
    }
    let note = s(&ai["footnote"]);
    drop(st);
    ui.set_lp_loading(false);
    ui.set_lp_note(note.into());
    set_rows(ui, rows);
}

fn fetch_ai(core: C, w: W, then_render: bool) {
    {
        let mut st = core.st.lock().unwrap();
        if st.ex.ai_loading {
            return;
        }
        st.ex.ai_loading = true;
    }
    thread::spawn(move || {
        let r = core.api.get("/api/ai/models");
        core.st.lock().unwrap().ex.ai_loading = false;
        match r {
            Ok(j) if j["models"].is_array() => {
                core.st.lock().unwrap().ex.ai = Some(j);
                let core2 = core.clone();
                ui_do(&w, move |ui| {
                    if then_render && core2.st.lock().unwrap().ex.mode == "ai" {
                        render_ai(&core2, &ui);
                    }
                    sync_chat(&core2, &ui);
                });
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            _ => ui_do(&w, |ui| {
                ui.set_lp_loading(false);
                ui.set_lp_empty("Không tải được danh sách mô hình".into());
            }),
        }
    });
}

fn open_ai_models(core: C, w: W) {
    core.st.lock().unwrap().ex.mode = "ai".into();
    let have = core.st.lock().unwrap().ex.ai.is_some();
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        open_list(&ui, "ai", "Mô hình AI", false, "");
        ui.set_lp_empty("Đang tải danh sách mô hình…".into());
        if core2.st.lock().unwrap().ex.ai.is_some() {
            render_ai(&core2, &ui);
        }
    });
    if !have {
        fetch_ai(core, w, true);
    }
}

fn pick_ai(core: C, w: W, id: String) {
    {
        let mut st = core.st.lock().unwrap();
        if let Some(e) = id.strip_prefix("e:") {
            st.ex.ai_effort = e.to_string();
        } else {
            st.ex.ai_model = id;
        }
        let mut sv = store::load();
        sv.ai_model = st.ex.ai_model.clone();
        sv.ai_effort = st.ex.ai_effort.clone();
        store::save(&sv);
    }
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        render_ai(&core2, &ui);
        sync_chat(&core2, &ui);
    });
}

/// Trường AI gắn thêm vào `/api/chat/send` khi đang ở đoạn chat AI riêng (máy chủ tự xử lý phần còn lại)
pub(super) fn ai_fields(core: &C) -> Option<Value> {
    let st = core.st.lock().unwrap();
    let cid = st.cur.clone()?;
    if !is_ai(&st, &cid) {
        return None;
    }
    let mut b = json!({ "aiLang": "vi", "aiLoc": "vi-VN" });
    let m = effective_model(&st);
    let e = effective_effort(&st);
    if !m.is_empty() {
        b["aiModel"] = json!(m);
    }
    if !e.is_empty() {
        b["aiEffort"] = json!(e);
    }
    Some(b)
}

fn is_ai(st: &super::State, cid: &str) -> bool {
    cid.starts_with("ai:") || st.convs.iter().any(|c| c.id == cid && c.kind == "ai")
}

fn open_ai_prompt(core: C, w: W) {
    ui_do(&w, |ui| {
        ui.set_pp_text("".into());
        ui.set_pp_error("".into());
        ui.set_pp_busy(false);
        ui.set_pp_assisting(false);
        ui.set_pp_loading(true);
        ui.set_pp_hint("Lời dặn riêng cho AI của bạn (giọng điệu, cách xưng hô, sở thích…). Máy chủ luôn giữ prompt gốc; phần này chỉ được thêm bên dưới.".into());
        ui.set_pp_open(true);
    });
    thread::spawn(move || match core.api.get("/api/ai/prompt") {
        Ok(j) => {
            let t = s(&j["text"]);
            let max = j["max"].as_i64().unwrap_or(4000) as i32;
            ui_do(&w, move |ui| {
                ui.set_pp_text(t.into());
                ui.set_pp_max(max);
                ui.set_pp_loading(false);
            });
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_pp_error(m.into());
                ui.set_pp_loading(false);
            });
        }
    });
}

/// AI viết giúp prompt tuỳ chỉnh: máy chủ cho AI đọc prompt GỐC trước, rồi prompt đang gõ, rồi mới làm theo yêu cầu.
/// Chỉ điền kết quả vào khung (CHƯA lưu) — người dùng xem lại rồi bấm Lưu.
fn assist_prompt(core: C, w: W, ask: String, text: String) {
    let ask = ask.trim().to_string();
    if ask.is_empty() && text.trim().is_empty() {
        ui_do(&w, |ui| ui.set_pp_error("Nhập yêu cầu (muốn AI như thế nào) hoặc viết nháp trước đã".into()));
        return;
    }
    ui_do(&w, |ui| {
        ui.set_pp_assisting(true);
        ui.set_pp_error("".into());
    });
    let mut body = json!({ "request": ask, "text": text, "aiLang": "vi" });
    {
        let st = core.st.lock().unwrap();
        let m = effective_model(&st);
        let e = effective_effort(&st);
        if !m.is_empty() {
            body["aiModel"] = json!(m);
        }
        if !e.is_empty() {
            body["aiEffort"] = json!(e);
        }
    }
    thread::spawn(move || match core.api.post_slow("/api/ai/prompt/assist", &body) {
        Ok(j) => {
            let t = s(&j["text"]);
            let empty = t.is_empty();
            ui_do(&w, move |ui| {
                ui.set_pp_assisting(false);
                if empty {
                    ui.set_pp_error("AI trả về rỗng, thử lại nhé".into());
                } else {
                    ui.set_pp_text(t.into());
                }
            });
            if !empty {
                social::toast(&w, "AI đã viết xong — xem lại rồi bấm Lưu".into());
            }
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_pp_assisting(false);
                ui.set_pp_error(m.into());
            });
        }
    });
}

fn save_prompt(core: C, w: W, text: String) {
    ui_do(&w, |ui| {
        ui.set_pp_busy(true);
        ui.set_pp_error("".into());
    });
    thread::spawn(move || match core.api.post("/api/ai/prompt", &json!({ "text": text })) {
        Ok(_) => {
            ui_do(&w, |ui| {
                ui.set_pp_busy(false);
                ui.set_pp_open(false);
            });
            social::toast(&w, "Đã lưu prompt AI".into());
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_pp_busy(false);
                ui.set_pp_error(m.into());
            });
        }
    });
}

// ───────────────────────────── Khung chat: nút gọi + chip AI ─────────────────────────────

/// Gọi mỗi khi mở / vẽ lại phần đầu đoạn chat
pub(super) fn sync_chat(core: &C, ui: &MainWindow) {
    let (can_call, chip, need_fetch) = {
        let st = core.st.lock().unwrap();
        let Some(cid) = st.cur.clone() else { return };
        let ai = is_ai(&st, &cid);
        let dm = st.convs.iter().any(|c| c.id == cid && c.kind == "dm");
        (dm && !ai, if ai { chip_text(&st) } else { String::new() }, ai && st.ex.ai.is_none())
    };
    ui.set_chat_can_call(can_call);
    ui.set_chat_ai_chip(chip.into());
    if need_fetch {
        fetch_ai(core.clone(), ui.as_weak(), false);
    }
}

// ───────────────────────────── Phát tin thoại / video trong chat ─────────────────────────────

/// Tin có thoại / video → (loại, đường dẫn máy chủ, nhãn)
pub(super) fn media_for(m: &Msg) -> (String, String, String) {
    if m.deleted {
        return (String::new(), String::new(), String::new());
    }
    if let Some(v) = &m.voice {
        let id = s(&v["id"]);
        if !id.is_empty() {
            let d = v["duration"].as_f64().unwrap_or(0.0);
            let label = if d > 0.0 { format!("▶  Tin nhắn thoại · {}", fmt::duration(d)) } else { "▶  Tin nhắn thoại".to_string() };
            return ("voice".into(), format!("/api/chat/voice/{}", id), label);
        }
    }
    if let Some(a) = m.atts.as_ref().and_then(|a| a.as_array()) {
        let vids: Vec<&Value> = a.iter().filter(|x| x["k"].as_str() == Some("video")).collect();
        if let Some(first) = vids.first() {
            let id = s(&first["id"]);
            if !id.is_empty() {
                let label = if vids.len() > 1 { format!("▶  Video (+{})", vids.len() - 1) } else { "▶  Phát video".to_string() };
                return ("video".into(), format!("/api/chat/video/{}", id), label);
            }
        }
    }
    (String::new(), String::new(), String::new())
}

fn play_media(core: C, w: W, path: String, kind: String) {
    let url = core.api.abs_url(&path);
    let cookie = core.api.cookie_header();
    thread::spawn(move || {
        if kind == "video" {
            let _ = native::call("audio_stop", "");
            if let Err(e) = native::call("video_play", &json!({ "url": url, "cookie": cookie }).to_string()) {
                social::toast(&w, e);
            }
            return;
        }
        // thoại: chạm lại đúng tin đang phát → dừng
        let same = {
            let st = core.st.lock().unwrap();
            st.ex.playing && st.ex.voice_url == url
        };
        if same {
            let _ = native::call("audio_stop", "");
            {
                let mut st = core.st.lock().unwrap();
                st.ex.playing = false;
                st.ex.voice_url.clear();
            }
            push_np(&core, &w);
            return;
        }
        match native::call("audio_play", &json!({ "url": url, "cookie": cookie, "title": "Tin nhắn thoại" }).to_string()) {
            Ok(_) => {
                {
                    let mut st = core.st.lock().unwrap();
                    st.ex.now = None; // thoại không hiện thanh nhạc
                    st.ex.playing = true;
                    st.ex.voice_url = url;
                }
                push_np(&core, &w);
            }
            Err(e) => social::toast(&w, e),
        }
    });
}

// ───────────────────────────── Ghi âm → gửi tin thoại ─────────────────────────────

fn rec_toggle(core: C, w: W) {
    let recording = core.st.lock().unwrap().ex.recording;
    if recording {
        thread::spawn(move || rec_stop_and_send(core, w));
        return;
    }
    if core.st.lock().unwrap().cur.is_none() {
        return;
    }
    thread::spawn(move || match native::call("rec_start", "") {
        Ok(_) => {
            let gen = {
                let mut st = core.st.lock().unwrap();
                st.ex.recording = true;
                st.ex.rec_started = Some(Instant::now());
                st.ex.rec_gen += 1;
                st.ex.rec_gen
            };
            let _ = native::call("audio_stop", "");
            ui_do(&w, |ui| {
                ui.set_chat_recording(true);
                ui.set_chat_rec_text("0:00".into());
            });
            // đồng hồ ghi âm
            thread::spawn(move || loop {
                thread::sleep(Duration::from_millis(500));
                let (alive, secs) = {
                    let st = core.st.lock().unwrap();
                    (st.ex.recording && st.ex.rec_gen == gen, st.ex.rec_started.map(|t| t.elapsed().as_secs_f64()).unwrap_or(0.0))
                };
                if !alive {
                    break;
                }
                let t = fmt::duration(secs);
                ui_do(&w, move |ui| ui.set_chat_rec_text(t.into()));
            });
        }
        Err(e) => social::toast(&w, e),
    });
}

fn rec_cancel(core: C, w: W) {
    {
        let mut st = core.st.lock().unwrap();
        st.ex.recording = false;
        st.ex.rec_started = None;
    }
    let _ = native::call("rec_cancel", "");
    ui_do(&w, |ui| ui.set_chat_recording(false));
}

fn rec_stop_and_send(core: C, w: W) {
    {
        let mut st = core.st.lock().unwrap();
        if !st.ex.recording {
            return;
        }
        st.ex.recording = false;
        st.ex.rec_started = None;
    }
    ui_do(&w, |ui| ui.set_chat_recording(false));
    let cid = core.st.lock().unwrap().cur.clone();
    let Some(cid) = cid else { return };
    let res = match native::call("rec_stop", "") {
        Ok(r) => r,
        Err(e) => return social::toast(&w, e),
    };
    let (path, ms) = match res.rsplit_once('|') {
        Some((p, m)) => (p.to_string(), m.parse::<u64>().unwrap_or(0)),
        None => (String::new(), 0),
    };
    if path.is_empty() {
        return social::toast(&w, "Ghi âm không thành công".into());
    }
    if ms < 700 {
        let _ = std::fs::remove_file(&path);
        return social::toast(&w, "Ghi âm quá ngắn".into());
    }
    ui_do(&w, |ui| ui.set_attach_status("Đang gửi tin nhắn thoại…".into()));
    let bytes = std::fs::read(&path);
    let _ = std::fs::remove_file(&path);
    let bytes = match bytes {
        Ok(b) => b,
        Err(_) => {
            ui_do(&w, |ui| ui.set_attach_status("".into()));
            return social::toast(&w, "Không đọc được tệp ghi âm".into());
        }
    };
    let secs = (ms as f64 / 1000.0).round();
    let data = base64::engine::general_purpose::STANDARD.encode(&bytes);
    let up = core.api.post("/api/chat/upload-voice", &json!({ "data": data, "mime": "audio/mp4", "duration": secs }));
    let voice_id = match up {
        Ok(j) => s(&j["voiceId"]),
        Err(ApiErr::Unauthorized) => return force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            ui_do(&w, |ui| ui.set_attach_status("".into()));
            return social::toast(&w, e.text());
        }
    };
    let r = core.api.post("/api/chat/send", &json!({ "conversationId": cid, "text": "", "voiceId": voice_id, "voiceDuration": secs }));
    ui_do(&w, |ui| ui.set_attach_status("".into()));
    match r {
        Ok(j) => apply_send_result(&core, &w, &cid, &j),
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => social::toast(&w, e.text()),
    }
}

// ───────────────────────────── Gọi thoại / video 1-1 ─────────────────────────────

fn call_args(core: &C, role: &str, call_id: &str, video: bool, peer: &str, conv: &str) -> String {
    json!({
        "role": role,
        "callId": call_id,
        "video": video,
        "peer": peer,
        "convId": conv,
        "base": core.api.base_url(),
        "cookie": core.api.cookie_header(),
        "appKey": config::APP_KEY,
    })
    .to_string()
}

fn start_call(core: C, w: W, video: bool) {
    let (cid, peer, busy) = {
        let st = core.st.lock().unwrap();
        let Some(cid) = st.cur.clone() else { return };
        let peer = st.convs.iter().find(|c| c.id == cid).map(|c| super::conv_title(&st, c)).unwrap_or_default();
        (cid, peer, st.ex.active_call.is_some())
    };
    if busy {
        return social::toast(&w, "Bạn đang trong một cuộc gọi".into());
    }
    thread::spawn(move || {
        let r = core.api.post("/api/call/start", &json!({ "conversationId": cid, "type": if video { "video" } else { "voice" } }));
        match r {
            Ok(j) if j["ok"].as_bool().unwrap_or(false) => {
                let id = s(&j["callId"]);
                core.st.lock().unwrap().ex.active_call = Some(id.clone());
                if let Err(e) = native::call("call_open", &call_args(&core, "caller", &id, video, &peer, &cid)) {
                    core.st.lock().unwrap().ex.active_call = None;
                    let _ = core.api.post("/api/call/end", &json!({ "callId": id }));
                    social::toast(&w, e);
                }
            }
            Ok(j) => social::toast(&w, { let m = s(&j["message"]); if m.is_empty() { "Không gọi được".into() } else { m } }),
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => social::toast(&w, e.text()),
        }
    });
}

fn on_call_incoming(core: &C, w: &W, ev: &Value) {
    let c = &ev["call"];
    let id = s(&c["id"]);
    if id.is_empty() {
        return;
    }
    let from = s(&c["from"]);
    let busy = core.st.lock().unwrap().ex.active_call.is_some();
    if busy {
        let core2 = core.clone();
        thread::spawn(move || {
            let _ = core2.api.post("/api/call/decline", &json!({ "callId": id, "busy": true }));
        });
        return;
    }
    let name = {
        let st = core.st.lock().unwrap();
        let info = s(&c["info"]["displayName"]);
        if !info.is_empty() { info } else { display_name(&st, &from) }
    };
    let video = c["type"].as_str() == Some("video");
    core.st.lock().unwrap().ex.incoming = Some(Incoming { id: id.clone(), conv: s(&c["conversationId"]), video, from, name: name.clone() });
    let ini = initial(&name);
    let n2 = name.clone();
    ui_do(w, move |ui| {
        ui.set_ic_name(n2.into());
        ui.set_ic_initial(ini.into());
        ui.set_ic_video(video);
        ui.set_ic_open(true);
    });
    let _ = native::call("call_ring", &json!({ "name": name, "video": video, "callId": id }).to_string());
}

fn close_incoming(core: &C, w: &W) {
    core.st.lock().unwrap().ex.incoming = None;
    ui_do(w, |ui| ui.set_ic_open(false));
    let _ = native::call("call_ring_stop", "");
}

fn on_call_event(core: &C, w: &W, ev: &Value) {
    let kind = ev["type"].as_str().unwrap_or("");
    let id = s(&ev["callId"]);
    // đang đổ chuông mà bên kia huỷ / máy khác nghe → tắt màn "cuộc gọi đến"
    if kind == "call_ended" || kind == "call_taken" {
        let ringing = core.st.lock().unwrap().ex.incoming.as_ref().map(|i| i.id == id).unwrap_or(false);
        if ringing {
            close_incoming(core, w);
        }
        if kind == "call_ended" {
            let mut st = core.st.lock().unwrap();
            if st.ex.active_call.as_deref() == Some(id.as_str()) {
                st.ex.active_call = None;
            }
        }
        if kind == "call_ended" {
            let (c, w2) = (core.clone(), w.clone());
            super::refresh_list_soon(c, w2); // có tin "cuộc gọi nhỡ / kết thúc" mới
        }
    }
    // mọi sự kiện cuộc gọi đều chuyển cho màn gọi (Java xếp hàng nếu màn gọi chưa mở xong)
    let _ = native::call("call_event", &ev.to_string());
}

fn accept_call(core: C, w: W) {
    let inc = core.st.lock().unwrap().ex.incoming.clone();
    let Some(inc) = inc else { return };
    let _ = native::call("call_ring_stop", "");
    ui_do(&w, |ui| ui.set_ic_open(false));
    thread::spawn(move || {
        match core.api.post("/api/call/accept", &json!({ "callId": inc.id })) {
            Ok(_) => {
                {
                    let mut st = core.st.lock().unwrap();
                    st.ex.incoming = None;
                    st.ex.active_call = Some(inc.id.clone());
                }
                if let Err(e) = native::call("call_open", &call_args(&core, "callee", &inc.id, inc.video, &inc.name, &inc.conv)) {
                    core.st.lock().unwrap().ex.active_call = None;
                    let _ = core.api.post("/api/call/end", &json!({ "callId": inc.id }));
                    social::toast(&w, e);
                }
            }
            Err(e) => {
                core.st.lock().unwrap().ex.incoming = None;
                social::toast(&w, e.text());
            }
        }
    });
}

fn decline_call(core: C, w: W) {
    let inc = core.st.lock().unwrap().ex.incoming.clone();
    close_incoming(&core, &w);
    if let Some(inc) = inc {
        thread::spawn(move || {
            let _ = core.api.post("/api/call/decline", &json!({ "callId": inc.id }));
        });
    }
}
