//! Thao tác trên tin nhắn: thả cảm xúc · trả lời · sửa · thu hồi, và chỉ báo "đang nhập…".
//! Route máy chủ (Server/Chat/chat.js): `POST /api/chat/react|edit|delete|typing`.
//! Là module con của `app` nên dùng được State, Core, ui_do, render_msgs_inner…

use super::social::toast;
use super::{force_login, load_list, merge_msg, render_msgs_inner, story_name, ui_do, State, C, W};
use crate::api::ApiErr;
use crate::model::Msg;
use crate::slintui::{ActionOption, MainWindow};
use serde_json::{json, Value};
use slint::{ComponentHandle, ModelRc, VecModel};
use std::thread;
use std::time::{Duration, Instant};

/// Gửi lại "đang nhập" tối đa mỗi ngần này giây
const TYPING_EVERY: Duration = Duration::from_secs(3);
/// Không nhận thêm sự kiện thì tự tắt chỉ báo sau ngần này giây
const TYPING_TTL: Duration = Duration::from_secs(5);

fn opt(key: &str, label: &str, danger: bool) -> ActionOption {
    ActionOption { key: key.into(), label: label.into(), danger }
}

fn set_options(ui: &MainWindow, v: Vec<ActionOption>) {
    ui.set_msg_options(ModelRc::new(VecModel::from(v)));
}

/// Tin do chính mình gửi, còn nguyên, là tin thường (không phải hệ thống / cuộc gọi)
fn own_plain(st: &State, m: &Msg) -> bool {
    m.from == st.me && !m.deleted && m.system.is_none() && m.call.is_none() && m.group_call.is_none()
}

fn snippet(m: &Msg) -> String {
    let t: String = m.text.chars().take(60).collect();
    if !t.is_empty() {
        t
    } else if m.location.is_some() {
        "Vị trí".into()
    } else {
        "Tệp đính kèm".into()
    }
}

/// Gửi sự kiện typing / stop_typing (không chặn giao diện, lỗi bỏ qua — chỉ là chỉ báo)
pub(super) fn send_typing(core: &C, cid: String, typing: bool) {
    let core = core.clone();
    thread::spawn(move || {
        let _ = core.api.post("/api/chat/typing", &json!({ "conversationId": cid, "type": if typing { "typing" } else { "stop_typing" } }));
    });
}

/// Mở/đóng đoạn chat hoặc gửi xong → bỏ trả lời/sửa/chỉ báo
pub(super) fn reset(core: &C, ui: &MainWindow) {
    {
        let mut st = core.st.lock().unwrap();
        st.edit_id = None;
        st.reply_id = None;
        st.typing = None;
        st.typing_sent = None;
    }
    ui.set_mode_label("".into());
    ui.set_typing("".into());
    ui.set_msg_menu_open(false);
}

/// Sự kiện SSE `typing` / `stop_typing`
pub(super) fn on_typing_event(core: &C, w: &W, ev: &Value, start: bool) {
    let cid = ev["conversationId"].as_str().unwrap_or("").to_string();
    let user = ev["user"].as_str().unwrap_or("").to_string();
    let now = Instant::now();
    let label = {
        let mut st = core.st.lock().unwrap();
        if user.is_empty() || user == st.me || st.cur.as_deref() != Some(cid.as_str()) {
            return;
        }
        if start {
            st.typing = Some((cid.clone(), user.clone(), now));
            Some(format!("{} đang nhập…", story_name(&st, &user)))
        } else {
            if st.typing.as_ref().map(|t| t.1 == user).unwrap_or(false) {
                st.typing = None;
            }
            None
        }
    };
    let text = label.clone().unwrap_or_default();
    ui_do(w, move |ui| ui.set_typing(text.into()));
    if start {
        // hết hạn nếu không có sự kiện mới
        let (core, w) = (core.clone(), w.clone());
        thread::spawn(move || {
            thread::sleep(TYPING_TTL + Duration::from_millis(200));
            let expired = {
                let mut st = core.st.lock().unwrap();
                let stale = st.typing.as_ref().map(|t| t.2 <= now).unwrap_or(false);
                if stale {
                    st.typing = None;
                }
                stale
            };
            if expired {
                ui_do(&w, |ui| ui.set_typing("".into()));
            }
        });
    }
}

fn apply_message(core: &C, w: &W, cid: &str, j: &Value) {
    if let Ok(m) = serde_json::from_value::<Msg>(j["message"].clone()) {
        let show = {
            let mut st = core.st.lock().unwrap();
            let same = st.cur.as_deref() == Some(cid);
            if same {
                merge_msg(&mut st, m);
            }
            same
        };
        if show {
            let core2 = core.clone();
            ui_do(w, move |ui| render_msgs_inner(&core2, &ui, false));
        }
    }
}

fn do_post(core: C, w: W, path: &'static str, body: Value, cid: String) {
    thread::spawn(move || match core.api.post(path, &body) {
        Ok(j) => apply_message(&core, &w, &cid, &j),
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| ui.set_chat_error(m.into()));
        }
    });
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    // Giữ một tin → mở menu
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_msg_menu(move |id| {
            let id = id.to_string();
            let opts = {
                let mut st = core.st.lock().unwrap();
                let Some(m) = st.msgs.iter().find(|m| m.id == id).cloned() else { return };
                if m.deleted || m.system.is_some() || !st.cur.as_deref().map(|c| !c.is_empty()).unwrap_or(false) {
                    return;
                }
                st.menu_id = Some(id);
                let mut v = vec![opt("reply", "Trả lời", false)];
                // Ghim / bỏ ghim (chat 1-1 và nhóm; đoạn AI / zFamily ✓ không có)
                let conv = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid));
                if let Some(c) = conv {
                    if c.kind == "group" || c.kind == "dm" {
                        let pinned = c.pinned.as_ref().map(|p| p.iter().any(|x| x.get("id").and_then(|i| i.as_str()) == Some(m.id.as_str()))).unwrap_or(false);
                        v.push(if pinned { opt("unpin", "Bỏ ghim", false) } else { opt("pin", "Ghim tin nhắn", false) });
                    }
                }
                // Tải xuống: ảnh gốc / video / tệp. Tin nhắn thoại KHÔNG có mục này (luật cứng, xem downloads.rs)
                if let Some((k, label)) = super::dl::menu_option(&m) {
                    v.push(opt(&k, &label, false));
                }
                if own_plain(&st, &m) && m.voice.is_none() && !m.text.is_empty() {
                    v.push(opt("edit", "Sửa", false));
                }
                if own_plain(&st, &m) {
                    v.push(opt("recall", "Thu hồi", true));
                }
                v
            };
            if let Some(ui) = w.upgrade() {
                set_options(&ui, opts);
                ui.set_msg_menu_open(true);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_msg_menu_close(move || {
            core.st.lock().unwrap().menu_id = None;
            ui_do(&w, |ui| ui.set_msg_menu_open(false));
        });
    }
    // Thả / gỡ cảm xúc (gửi cùng emoji lần nữa = gỡ — server tự đảo)
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_msg_react(move |e| {
            let (cid, mid) = {
                let mut st = core.st.lock().unwrap();
                (st.cur.clone(), st.menu_id.take())
            };
            ui_do(&w, |ui| ui.set_msg_menu_open(false));
            let (Some(cid), Some(mid)) = (cid, mid) else { return };
            do_post(core.clone(), w.clone(), "/api/chat/react", json!({ "conversationId": cid, "messageId": mid, "emoji": e.to_string() }), cid);
        });
    }
    // Trả lời · Sửa · Thu hồi
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_msg_pick(move |key| {
            let key = key.to_string();
            let (cid, mid, msg) = {
                let st = core.st.lock().unwrap();
                let mid = st.menu_id.clone();
                let msg = mid.as_ref().and_then(|id| st.msgs.iter().find(|m| &m.id == id).cloned());
                (st.cur.clone(), mid, msg)
            };
            let (Some(cid), Some(mid), Some(msg)) = (cid, mid, msg) else { return };
            if super::dl::on_pick(&core, &w, &key, &msg) {
                if key != "dl" || msg.downloadables().len() <= 1 {
                    core.st.lock().unwrap().menu_id = None;
                }
                return;
            }
            match key.as_str() {
                "reply" => {
                    let label = {
                        let mut st = core.st.lock().unwrap();
                        st.reply_id = Some(mid);
                        st.edit_id = None;
                        st.menu_id = None;
                        format!("Trả lời {}: {}", story_name(&st, &msg.from), snippet(&msg))
                    };
                    ui_do(&w, move |ui| {
                        ui.set_msg_menu_open(false);
                        ui.set_mode_label(label.into());
                        ui.invoke_focus_input();
                    });
                }
                "edit" => {
                    {
                        let mut st = core.st.lock().unwrap();
                        st.edit_id = Some(mid);
                        st.reply_id = None;
                        st.menu_id = None;
                    }
                    let text = msg.text.clone();
                    ui_do(&w, move |ui| {
                        ui.set_msg_menu_open(false);
                        ui.set_mode_label("Đang sửa tin nhắn".into());
                        ui.set_draft(text.into());
                        ui.invoke_focus_input();
                    });
                }
                "pin" | "unpin" => {
                    core.st.lock().unwrap().menu_id = None;
                    ui_do(&w, |ui| ui.set_msg_menu_open(false));
                    let on = key == "pin";
                    let body = json!({ "conversationId": cid, "messageId": mid, "pin": on });
                    let (core2, w2) = (core.clone(), w.clone());
                    thread::spawn(move || match core2.api.post("/api/chat/conv/pin", &body) {
                        Ok(_) => {
                            load_list(core2.clone(), w2.clone()); // vẽ lại panel + danh sách ghim
                            toast(&w2, if on { "Đã ghim tin nhắn" } else { "Đã bỏ ghim" }.to_string());
                        }
                        Err(ApiErr::Unauthorized) => force_login(core2, w2, "Phiên đăng nhập đã hết hạn"),
                        Err(e) => toast(&w2, e.text()),
                    });
                }
                "recall" => {
                    // bước xác nhận: tin bị gỡ với MỌI người, không hoàn tác được
                    ui_do(&w, |ui| set_options(&ui, vec![opt("recall-yes", "Thu hồi với mọi người", true), opt("recall-no", "Giữ lại", false)]));
                }
                "recall-yes" => {
                    core.st.lock().unwrap().menu_id = None;
                    ui_do(&w, |ui| ui.set_msg_menu_open(false));
                    do_post(core.clone(), w.clone(), "/api/chat/delete", json!({ "conversationId": cid.clone(), "messageId": mid }), cid);
                }
                _ => {
                    core.st.lock().unwrap().menu_id = None;
                    ui_do(&w, |ui| ui.set_msg_menu_open(false));
                }
            }
        });
    }
    // Bỏ chế độ trả lời / sửa
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_cancel_mode(move || {
            let was_edit = {
                let mut st = core.st.lock().unwrap();
                let e = st.edit_id.is_some();
                st.edit_id = None;
                st.reply_id = None;
                e
            };
            ui_do(&w, move |ui| {
                ui.set_mode_label("".into());
                if was_edit {
                    ui.set_draft("".into()); // đang sửa mà huỷ → bỏ chữ đã nạp vào ô soạn
                }
            });
        });
    }
    // Đang gõ → báo cho người kia (tối đa 1 lần / 3 giây); xoá hết chữ → báo dừng
    {
        let core = core.clone();
        ui.on_draft_edited(move |text| {
            let now = Instant::now();
            let send = {
                let mut st = core.st.lock().unwrap();
                let Some(cid) = st.cur.clone() else { return };
                if st.edit_id.is_some() {
                    return; // sửa tin cũ không phải "đang nhập"
                }
                if text.is_empty() {
                    if st.typing_sent.take().is_some() {
                        Some((cid, false))
                    } else {
                        None
                    }
                } else if st.typing_sent.map(|t| now.duration_since(t) >= TYPING_EVERY).unwrap_or(true) {
                    st.typing_sent = Some(now);
                    Some((cid, true))
                } else {
                    None
                }
            };
            if let Some((cid, on)) = send {
                send_typing(&core, cid, on);
            }
        });
    }
}
