//! P3 — TẠO NHÓM CHAT (và, từ v41, THÊM THÀNH VIÊN vào nhóm có sẵn — cùng màn chọn bạn, `show(.., add = true)`). Khớp máy chủ zfamily-v49_93 (`Server/Chat/chat.js`):
//!   • `GET  /api/friends/list`                     → { friends: [{ user, avatar, since }] }
//!   • `POST /api/chat/conversations/group {name, members}` → { ok, conversation: { id, name, members } }
//!     – tên ≤ 60 ký tự, ít nhất 1 người, MỌI người được mời phải là BẠN BÈ (máy chủ trả 403 + tên người chưa là bạn)
//!   • (v41) `POST /api/chat/conv/members/add {conversationId, users}` — chỉ chủ/phó nhóm (hoặc mọi người nếu nhóm cho phép `addMembers`)
//! Quy tắc nhà: mạng ở luồng riêng, kết quả về luồng UI bằng `ui_do`; `Image` dựng trong `ui_do`.

use super::social::{avatar_of, toast};
use super::{force_login, img, initial, load_list, open_conversation, story_name, ui_do, C, W};
use crate::api::ApiErr;
use crate::slintui::{GroupPick, MainWindow};
use slint::{Model, ModelRc, VecModel};
use serde_json::json;
use std::thread;

/// Tên nhóm tối đa 60 ký tự (khớp máy chủ `slice(0, 60)` — ở đây chặn hẳn ngay trong ô nhập)
const NAME_MAX: usize = 60;

fn hint_of(picked: usize, add: bool) -> String {
    if picked == 0 {
        if add { "Chọn bạn bè để thêm vào nhóm" } else { "Chọn bạn bè để mời vào nhóm" }.to_string()
    } else {
        format!("Đã chọn {} người", picked)
    }
}

fn picked_users(ui: &MainWindow) -> Vec<String> {
    let rows = ui.get_group_rows();
    (0..rows.row_count()).filter_map(|i| rows.row_data(i)).filter(|r| r.picked).map(|r| r.user.to_string()).collect()
}

/// `add = false`: tạo nhóm mới · `add = true`: chọn bạn để THÊM vào đoạn chat nhóm đang mở (bỏ qua người đã trong nhóm / đã bị chặn khỏi nhóm)
pub(super) fn show(core: C, w: W, add: bool) {
    let skip: Vec<String> = if add {
        let st = core.st.lock().unwrap();
        let found: Option<Vec<String>> = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).map(|c| c.members.iter().chain(c.banned.iter().flatten()).cloned().collect());
        match found {
            Some(v) => v,
            None => return,
        }
    } else {
        Vec::new()
    };
    ui_do(&w, move |ui| {
        ui.set_group_add_mode(add);
        ui.set_group_name("".into());
        ui.set_group_error("".into());
        ui.set_group_hint(hint_of(0, add).into());
        ui.set_group_rows(ModelRc::new(VecModel::from(Vec::<GroupPick>::new())));
        ui.set_group_busy(true); // "Đang tải bạn bè…"
        ui.set_group_open(true);
    });
    thread::spawn(move || match core.api.get("/api/friends/list") {
        Ok(j) => {
            let users: Vec<(String, String)> = j["friends"]
                .as_array()
                .map(|a| {
                    a.iter()
                        .filter_map(|f| {
                            let u = f["user"].as_str()?.to_string();
                            if skip.contains(&u) {
                                return None;
                            }
                            Some((u, f["avatar"].as_str().unwrap_or("").to_string()))
                        })
                        .collect()
                })
                .unwrap_or_default();
            // lưu avatar vào bộ nhớ chung để `avatar_of` / `img` dùng lại
            let urls: Vec<String> = users.iter().filter(|(_, a)| !a.is_empty()).map(|(_, a)| a.clone()).collect();
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                let rows: Vec<GroupPick> = {
                    let st = core2.st.lock().unwrap();
                    users
                        .iter()
                        .map(|(u, _)| {
                            let name = story_name(&st, u);
                            let (avatar, has_avatar) = img(&st, &avatar_of(&st, u));
                            GroupPick { user: u.clone().into(), initial: initial(&name).into(), name: name.into(), avatar, has_avatar, picked: false }
                        })
                        .collect()
                };
                ui.set_group_rows(ModelRc::new(VecModel::from(rows)));
                ui.set_group_busy(false);
            });
            if !urls.is_empty() {
                super::ensure_avatars(core.clone(), w.clone(), urls);
            }
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_group_busy(false);
                ui.set_group_error(m.into());
            });
        }
    });
}

fn toggle(w: &W, i: i32) {
    let Some(ui) = w.upgrade() else { return };
    let rows = ui.get_group_rows();
    let i = i.max(0) as usize;
    if let Some(mut r) = rows.row_data(i) {
        r.picked = !r.picked;
        rows.set_row_data(i, r);
    }
    ui.set_group_hint(hint_of(picked_users(&ui).len(), ui.get_group_add_mode()).into());
    ui.set_group_error("".into());
}

/// Chặn hẳn ở ô tên: gõ / dán quá 60 ký tự → cắt ngay trong ô.
fn name_changed(w: &W, text: String) {
    if text.chars().count() > NAME_MAX {
        if let Some(ui) = w.upgrade() {
            ui.set_group_name(text.chars().take(NAME_MAX).collect::<String>().into());
            ui.set_group_error(format!("Tên nhóm tối đa {} ký tự", NAME_MAX).into());
        }
    }
}

/// Thêm người đã chọn vào nhóm đang mở (`members/add`). Lỗi của máy chủ hiện nguyên văn (vd. "<tên> chưa là bạn bè của bạn").
fn add_members(core: C, w: W, members: Vec<String>) {
    let Some(cid) = core.st.lock().unwrap().cur.clone() else { return };
    if members.is_empty() {
        ui_do(&w, |ui| ui.set_group_error("Chọn ít nhất 1 người".into()));
        return;
    }
    ui_do(&w, |ui| {
        ui.set_group_error("".into());
        ui.set_group_busy(true);
    });
    let n = members.len();
    thread::spawn(move || match core.api.post("/api/chat/conv/members/add", &json!({ "conversationId": cid, "users": members })) {
        Ok(_) => {
            ui_do(&w, |ui| {
                ui.set_group_busy(false);
                ui.set_group_open(false);
            });
            load_list(core, w.clone()); // vẽ lại panel Thông tin (danh sách thành viên mới)
            toast(&w, format!("Đã thêm {} người", n));
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_group_busy(false);
                ui.set_group_error(m.into());
            });
        }
    });
}

fn create(core: C, w: W, name: String) {
    let Some(ui) = w.upgrade() else { return };
    let members = picked_users(&ui);
    if ui.get_group_add_mode() {
        return add_members(core, w, members);
    }
    let name = name.trim().to_string();
    if name.is_empty() {
        return ui.set_group_error("Hãy đặt tên nhóm".into());
    }
    if name.chars().count() > NAME_MAX {
        return ui.set_group_error(format!("Tên nhóm tối đa {} ký tự", NAME_MAX).into());
    }
    if members.is_empty() {
        return ui.set_group_error("Chọn ít nhất 1 người".into());
    }
    ui.set_group_error("".into());
    ui.set_group_busy(true);
    thread::spawn(move || match core.api.post("/api/chat/conversations/group", &json!({ "name": name, "members": members })) {
        Ok(j) => {
            let Some(id) = j["conversation"]["id"].as_str().map(|s| s.to_string()) else {
                ui_do(&w, |ui| {
                    ui.set_group_busy(false);
                    ui.set_group_error("Máy chủ không trả nhóm vừa tạo".into());
                });
                return;
            };
            load_list(core.clone(), w.clone()); // để khung chat tìm thấy nhóm mới khi dựng tiêu đề
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                ui.set_group_busy(false);
                ui.set_group_open(false);
                ui.set_tab(0);
                open_conversation(&core2, &ui, id);
            });
            toast(&w, "Đã tạo nhóm".into());
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text(); // vd. "<tên> chưa là bạn bè của bạn", "Tên nhóm này được dành riêng…"
            ui_do(&w, move |ui| {
                ui.set_group_busy(false);
                ui.set_group_error(m.into());
            });
        }
    });
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_group_show(move || show(core.clone(), w.clone(), false));
    }
    {
        let w = w.clone();
        ui.on_group_close(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_group_open(false);
            }
        });
    }
    {
        let w = w.clone();
        ui.on_group_toggle(move |i| toggle(&w, i));
    }
    {
        let w = w.clone();
        ui.on_group_changed(move |t| name_changed(&w, t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_group_create(move |n| create(core.clone(), w.clone(), n.to_string()));
    }
}
