//! P3 — THÔNG TIN NHÓM (chạm vào tiêu đề khung chat nhóm). Khớp máy chủ zfamily-v49_95 (`Server/Chat/chat-manage.js`):
//!   • dữ liệu lấy từ `GET /api/chat/conversations` (đã có `owner`, `admins`, `settings`, `banned`, `perms` do `enrichConv` thêm vào)
//!   • `POST /api/chat/conv/rename   {conversationId, name}`                 (≤ 60 ký tự; chủ/phó nhóm, hoặc mọi người nếu `editInfo = all`)
//!   • `POST /api/chat/conv/settings {conversationId, editInfo|sendPolicy|addMembers: "all"|"admins"}` (chủ/phó nhóm)
//!   • `POST /api/chat/conv/members/add    {conversationId, users:[…]}`      (chỉ thêm được BẠN BÈ; đi qua màn chọn bạn của `groups.rs`)
//!   • `POST /api/chat/conv/members/remove {conversationId, user, ban?}`     (phó nhóm xoá được người thường; `ban` chỉ chủ nhóm)
//!   • `POST /api/chat/conv/role     {conversationId, user, role:"admin"|"member"}` (chỉ chủ nhóm)
//!   • `POST /api/chat/conv/transfer {conversationId, user}`                 (chỉ chủ nhóm)
//!   • `POST /api/chat/conv/leave | disband {conversationId}`                (disband chỉ chủ nhóm)
//! v42: ảnh nhóm · người bị chặn + gỡ chặn · AI trong nhóm · biệt danh · nền chat · tin tự huỷ · tắt thông báo · ghim tin · báo cáo → xem `groupmore.rs`.
//! Mọi thay đổi máy chủ đều sinh 1 TIN HỆ THỐNG → `system_text` ở đây biến nó thành câu tiếng Việt (khung chat + xem trước danh sách).
//! Quy tắc nhà: mạng ở luồng riêng, kết quả về luồng UI bằng `ui_do`; `Image` dựng trong `ui_do`; quyền do MÁY CHỦ quyết (app chỉ ẩn nút).

use super::social::{avatar_of, open_profile, toast};
use super::{conv_avatar_url, conv_title, ensure_avatars, force_login, groupmore, groups, img, initial, load_list, other_member, story_name, ui_do, State, C, W};
use crate::api::ApiErr;
use crate::slintui::{ActionOption, GroupMember, MainWindow};
use serde_json::{json, Map, Value};
use slint::{Model, ModelRc, VecModel};
use std::thread;

/// Tên nhóm tối đa 60 ký tự (khớp máy chủ `cleanStr(b.name, 60)`)
const NAME_MAX: usize = 60;

// ───────────────────────────── tin hệ thống → câu tiếng Việt ─────────────────────────────

/// Chủ ngữ: "Bạn" nếu là mình, ngược lại tên hiển thị
fn subj(st: &State, u: &str) -> String {
    if u == st.me {
        "Bạn".to_string()
    } else {
        story_name(st, u)
    }
}

/// Tân ngữ: "bạn" nếu là mình
fn obj(st: &State, u: &str) -> String {
    if u == st.me {
        "bạn".to_string()
    } else {
        story_name(st, u)
    }
}

fn disappear_label(sec: i64) -> String {
    match sec {
        3600 => "1 giờ".into(),
        86400 => "1 ngày".into(),
        604800 => "7 ngày".into(),
        n => format!("{} giây", n),
    }
}

/// `from` = người thực hiện, `s` = object `system` của tin (`{kind, target?, targets?, name?, seconds?, nickname?, auto?}`)
pub(super) fn system_text(st: &State, from: &str, s: &Value) -> String {
    let kind = s.get("kind").and_then(|x| x.as_str()).unwrap_or("");
    let a = subj(st, from);
    let str_of = |k: &str| s.get(k).and_then(|x| x.as_str()).unwrap_or("").to_string();
    let t_obj = obj(st, &str_of("target"));
    match kind {
        "rename" => format!("{} đã đổi tên nhóm thành “{}”", a, str_of("name")),
        "avatar" => format!("{} đã đổi ảnh nhóm", a),
        "avatar_clear" => format!("{} đã xoá ảnh nhóm", a),
        "theme" => format!("{} đã đổi nền đoạn chat", a),
        "theme_clear" => format!("{} đã gỡ nền đoạn chat", a),
        "disappear" => match s.get("seconds").and_then(|x| x.as_i64()).unwrap_or(0) {
            0 => format!("{} đã tắt tin nhắn tự huỷ", a),
            n => format!("{} đã bật tin nhắn tự huỷ sau {}", a, disappear_label(n)),
        },
        "settings" => format!("{} đã đổi cài đặt nhóm", a),
        "add" => {
            let names: Vec<String> = s
                .get("targets")
                .and_then(|x| x.as_array())
                .map(|v| v.iter().filter_map(|u| u.as_str()).map(|u| obj(st, u)).collect())
                .unwrap_or_default();
            format!("{} đã thêm {} vào nhóm", a, names.join(", "))
        }
        "remove" => format!("{} đã xoá {} khỏi nhóm", a, t_obj),
        "ban" => format!("{} đã xoá và chặn vĩnh viễn {} khỏi nhóm", a, t_obj),
        "unban" => format!("{} đã gỡ chặn {}", a, t_obj),
        "admin_add" => format!("{} đã bổ nhiệm {} làm phó nhóm", a, t_obj),
        "admin_remove" => format!("{} đã gỡ quyền phó nhóm của {}", a, t_obj),
        "transfer" => {
            if s.get("auto").and_then(|x| x.as_bool()).unwrap_or(false) {
                format!("{} đã trở thành chủ nhóm", subj(st, &str_of("target")))
            } else {
                format!("{} đã chuyển quyền chủ nhóm cho {}", a, t_obj)
            }
        }
        "leave" => format!("{} đã rời nhóm", a),
        "nickname" => format!("{} đã đặt biệt danh cho {} là “{}”", a, t_obj, str_of("nickname")),
        "nickname_clear" => format!("{} đã xoá biệt danh của {}", a, t_obj),
        "pin" => format!("{} đã ghim một tin nhắn", a),
        "ai_invite" => format!("{} đã mời AI vào nhóm", a),
        "ai_remove" => format!("{} đã cho AI rời nhóm", a),
        "ai_remove_permanent" => format!("{} đã xoá AI khỏi nhóm vĩnh viễn", a),
        "ai_unblock" => format!("{} đã gỡ chặn AI", a),
        _ => "Thông báo hệ thống".to_string(),
    }
}

// ───────────────────────────── dựng giao diện (luồng UI) ─────────────────────────────

fn label_of(role: &str, me: bool) -> String {
    let r = match role {
        "owner" => "Chủ nhóm",
        "admin" => "Phó nhóm",
        _ => "",
    };
    match (me, r.is_empty()) {
        (true, true) => "Bạn".to_string(),
        (true, false) => format!("Bạn · {}", r),
        (false, _) => r.to_string(),
    }
}

/// Vẽ lại panel từ `st.convs` — gọi từ `render_all` mỗi khi danh sách đoạn chat đổi (SSE `conversation_update`, tải avatar…).
/// KHÔNG tải gì ở đây (tránh vòng lặp tải-vẽ khi avatar lỗi) — việc tải avatar thành viên làm 1 lần ở `open`.
pub(super) fn sync(core: &C, ui: &MainWindow) {
    if !ui.get_gi_open() {
        return;
    }
    let st = core.st.lock().unwrap();
    let Some(c) = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid && c.kind == "group")).cloned() else {
        drop(st);
        ui.set_gi_open(false);
        return;
    };
    // chủ nhóm → phó nhóm → thành viên, mỗi nhóm xếp theo tên
    let mut order: Vec<(u8, String, String)> = c
        .members
        .iter()
        .map(|u| {
            let rank = match c.role_of(u) {
                "owner" => 0u8,
                "admin" => 1,
                _ => 2,
            };
            (rank, story_name(&st, u).to_lowercase(), u.clone())
        })
        .collect();
    order.sort();
    let rows: Vec<GroupMember> = order
        .iter()
        .map(|(_, _, u)| {
            let real = story_name(&st, u);
            let (avatar, has_avatar) = img(&st, &avatar_of(&st, u));
            let role = c.role_of(u);
            // biệt danh (chung cả nhóm) hiện thay tên; tên thật đưa xuống dòng phụ
            let nick = c.nickname_of(u);
            let name = nick.clone().unwrap_or_else(|| real.clone());
            let mut sub = label_of(role, *u == st.me);
            if nick.is_some() {
                sub = if sub.is_empty() { real } else { format!("{} · {}", real, sub) };
            }
            GroupMember {
                user: u.clone().into(),
                initial: initial(&name).into(),
                name: name.into(),
                avatar,
                has_avatar,
                role: role.into(),
                sub: sub.into(),
                me: *u == st.me,
            }
        })
        .collect();
    let title = conv_title(&st, &c);
    let (gav, ghas) = img(&st, &conv_avatar_url(&st, &c));
    let admins_only = |key: &str| c.settings.as_ref().and_then(|s| s.get(key)).and_then(|v| v.as_str()) == Some("admins");
    ui.set_gi_initial(initial(&title).into());
    ui.set_gi_name(title.into());
    ui.set_gi_avatar(gav);
    ui.set_gi_has_avatar(ghas);
    ui.set_gi_sub(format!("{} thành viên", c.members.len()).into());
    ui.set_gi_can_edit(c.perm("editInfo"));
    ui.set_gi_can_add(c.perm("add"));
    ui.set_gi_is_admin(c.perm("admin"));
    ui.set_gi_is_owner(c.perm("owner"));
    ui.set_gi_set_edit(admins_only("editInfo"));
    ui.set_gi_set_send(admins_only("sendPolicy"));
    ui.set_gi_set_add(admins_only("addMembers"));
    ui.set_gi_rows(ModelRc::new(VecModel::from(rows)));
    groupmore::sync_more(&st, &c, ui); // v42: nền · tự huỷ · thông báo · ghim · bị chặn · AI
}

pub(super) fn open_sheet(ui: &MainWindow, title: &str, opts: Vec<(&str, &str, bool)>) {
    let rows: Vec<ActionOption> = opts.into_iter().map(|(k, l, d)| ActionOption { key: k.into(), label: l.into(), danger: d }).collect();
    ui.set_sheet_title(title.into());
    ui.set_sheet_options(ModelRc::new(VecModel::from(rows)));
    ui.set_sheet_open(true);
}

// ───────────────────────────── hành động ─────────────────────────────

/// Chạm tiêu đề khung chat: nhóm → panel Thông tin · chat 1-1 → hồ sơ người kia · AI/zFamily ✓ → không làm gì
fn open(core: C, w: W) {
    enum Target {
        Group(Vec<String>),
        Profile(String),
        Nothing,
    }
    let target = {
        let st = core.st.lock().unwrap();
        let found = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid));
        let t = match found {
            Some(c) if c.kind == "group" => Target::Group(c.members.iter().map(|u| avatar_of(&st, u)).filter(|u| !u.is_empty()).collect()),
            Some(c) if c.kind == "dm" => Target::Profile(other_member(&st, c)),
            _ => Target::Nothing,
        };
        t
    };
    match target {
        Target::Group(urls) => {
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                ui.set_gi_editing(false);
                ui.set_gi_busy(false);
                ui.set_gi_open(true);
                sync(&core2, &ui);
            });
            ensure_avatars(core, w, urls); // 1 lần; tải xong `render_all` sẽ gọi lại `sync`
        }
        Target::Profile(u) => open_profile(core, w, u),
        Target::Nothing => {}
    }
}

/// Gọi `POST <route>` (đường dẫn đầy đủ, để `tools/route-diff.js` nhận ra) cho đoạn chat đang mở. `exit` = sau khi xong thì rời khung chat (rời / giải tán nhóm).
pub(super) fn act(core: C, w: W, route: &'static str, extra: Value, done: &'static str, exit: bool) {
    let Some(cid) = core.st.lock().unwrap().cur.clone() else { return };
    let mut body = extra;
    body["conversationId"] = json!(cid);
    ui_do(&w, |ui| ui.set_gi_busy(true));
    thread::spawn(move || match core.api.post(route, &body) {
        Ok(_) => {
            if exit {
                core.st.lock().unwrap().cur = None;
            }
            ui_do(&w, move |ui| {
                ui.set_gi_busy(false);
                ui.set_gi_editing(false);
                if exit {
                    ui.set_gi_open(false);
                    ui.set_page("main".into());
                }
            });
            load_list(core.clone(), w.clone()); // vẽ lại panel qua render_all → sync
            toast(&w, done.to_string());
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text(); // vd. "Chỉ chủ nhóm và phó nhóm được đổi tên nhóm"
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                ui.set_gi_busy(false);
                sync(&core2, &ui); // trả công tắc đã bật thử về đúng trạng thái máy chủ
            });
            toast(&w, m);
        }
    });
}

fn begin_edit(core: &C, w: &W) {
    let Some(ui) = w.upgrade() else { return };
    let name = {
        let st = core.st.lock().unwrap();
        let n = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).map(|c| conv_title(&st, c)).unwrap_or_default();
        n
    };
    ui.set_gi_edit_name(name.into());
    ui.set_gi_editing(true);
}

/// Chặn hẳn ở ô tên: gõ / dán quá 60 ký tự → cắt ngay trong ô.
fn edit_changed(w: &W, text: String) {
    if text.chars().count() > NAME_MAX {
        if let Some(ui) = w.upgrade() {
            ui.set_gi_edit_name(text.chars().take(NAME_MAX).collect::<String>().into());
            toast(w, format!("Tên nhóm tối đa {} ký tự", NAME_MAX));
        }
    }
}

fn save_name(core: C, w: W, name: String) {
    let name = name.trim().to_string();
    if name.is_empty() {
        return toast(&w, "Tên nhóm không được trống".to_string());
    }
    if name.chars().count() > NAME_MAX {
        return toast(&w, format!("Tên nhóm tối đa {} ký tự", NAME_MAX));
    }
    act(core, w, "/api/chat/conv/rename", json!({ "name": name }), "Đã đổi tên nhóm", false);
}

/// Công tắc quyền nhóm. Bật thử trên giao diện ngay (đỡ trễ), máy chủ từ chối thì `act` trả về trạng thái thật.
fn toggle_setting(core: C, w: W, key: String, admins_only: bool) {
    let k = key.clone();
    ui_do(&w, move |ui| match k.as_str() {
        "editInfo" => ui.set_gi_set_edit(admins_only),
        "sendPolicy" => ui.set_gi_set_send(admins_only),
        _ => ui.set_gi_set_add(admins_only),
    });
    let mut body = Map::new();
    body.insert(key, json!(if admins_only { "admins" } else { "all" }));
    act(core, w, "/api/chat/conv/settings", Value::Object(body), "Đã cập nhật quyền của nhóm", false);
}

/// Chạm 1 thành viên → bảng thao tác theo vai trò của MÌNH và của người đó
fn member_tap(core: &C, w: &W, i: i32) {
    let Some(ui) = w.upgrade() else { return };
    let Some(row) = ui.get_gi_rows().row_data(i.max(0) as usize) else { return };
    let user = row.user.to_string();
    let opts: Vec<(&str, &str, bool)> = {
        let st = core.st.lock().unwrap();
        let Some(c) = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)) else { return };
        let (me_owner, me_admin) = (c.perm("owner"), c.perm("admin"));
        let role = c.role_of(&user);
        let mut v: Vec<(&str, &str, bool)> = vec![("profile", "Xem hồ sơ", false), ("nick", "Đặt biệt danh", false)];
        if user != st.me {
            v.push(("report", "Báo cáo", false));
            if me_owner {
                v.push(if role == "admin" { ("demote", "Gỡ quyền phó nhóm", false) } else { ("promote", "Bổ nhiệm làm phó nhóm", false) });
                v.push(("transfer", "Chuyển quyền chủ nhóm", false));
            }
            // máy chủ: không xoá được chủ nhóm; phó nhóm không xoá được phó nhóm khác
            if me_admin && role != "owner" && (me_owner || role != "admin") {
                v.push(("remove", "Xoá khỏi nhóm", true));
                if me_owner {
                    v.push(("ban", "Xoá và chặn vĩnh viễn", true));
                }
            }
        }
        v
    };
    if opts.len() == 1 {
        return open_profile(core.clone(), w.clone(), user); // không có thao tác nào khác → vào thẳng hồ sơ
    }
    core.st.lock().unwrap().sheet_ctx = format!("gi:u:{}", user);
    open_sheet(&ui, &row.name, opts);
}

fn name_of(core: &C, user: &str) -> String {
    story_name(&core.st.lock().unwrap(), user)
}

pub(super) fn confirm(core: &C, ui: &MainWindow, ctx: String, title: &str, label: &str) {
    core.st.lock().unwrap().sheet_ctx = ctx;
    open_sheet(ui, title, vec![("go", label, true)]);
}

/// Gọi từ `social::handle_sheet` khi `sheet_ctx` bắt đầu bằng "gi:".
///   "gi:u:<user>" = bảng thao tác 1 thành viên · "gi:c:<việc>[:<user>]" = bảng xác nhận
pub(super) fn on_sheet(core: &C, w: &W, ui: &MainWindow, ctx: &str, key: &str) {
    if ctx.starts_with("gi:x:") {
        return groupmore::on_sheet(core, w, ui, ctx, key); // v42: ảnh nhóm, AI, tự huỷ, thông báo, ghim, bị chặn, báo cáo
    }
    let mut p = ctx.splitn(4, ':');
    p.next(); // "gi"
    let kind = p.next().unwrap_or("");
    let (core2, w2) = (core.clone(), w.clone());
    if kind == "u" {
        let user = p.next().unwrap_or("").to_string();
        match key {
            "profile" => open_profile(core2, w2, user),
            "nick" => groupmore::ask_nick(core, ui, &user),
            "report" => groupmore::report_start(core, ui, &user),
            "promote" => act(core2, w2, "/api/chat/conv/role", json!({ "user": user, "role": "admin" }), "Đã bổ nhiệm phó nhóm", false),
            "demote" => act(core2, w2, "/api/chat/conv/role", json!({ "user": user, "role": "member" }), "Đã gỡ quyền phó nhóm", false),
            "transfer" => {
                let t = format!("Chuyển quyền chủ nhóm cho {}? Bạn sẽ thành thành viên thường.", name_of(core, &user));
                confirm(core, ui, format!("gi:c:transfer:{}", user), &t, "Chuyển quyền chủ nhóm");
            }
            "remove" => {
                let t = format!("Xoá {} khỏi nhóm? Có thể thêm lại sau.", name_of(core, &user));
                confirm(core, ui, format!("gi:c:remove:{}", user), &t, "Xoá khỏi nhóm");
            }
            "ban" => {
                let t = format!("Xoá và chặn {} vĩnh viễn? Chỉ chủ nhóm gỡ chặn được.", name_of(core, &user));
                confirm(core, ui, format!("gi:c:ban:{}", user), &t, "Xoá và chặn vĩnh viễn");
            }
            _ => {}
        }
    } else if kind == "c" && key == "go" {
        let action = p.next().unwrap_or("");
        let user = p.next().unwrap_or("").to_string();
        match action {
            "leave" => act(core2, w2, "/api/chat/conv/leave", json!({}), "Đã rời nhóm", true),
            "disband" => act(core2, w2, "/api/chat/conv/disband", json!({}), "Đã giải tán nhóm", true),
            "transfer" => act(core2, w2, "/api/chat/conv/transfer", json!({ "user": user }), "Đã chuyển quyền chủ nhóm", false),
            "remove" => act(core2, w2, "/api/chat/conv/members/remove", json!({ "user": user, "ban": false }), "Đã xoá khỏi nhóm", false),
            "ban" => act(core2, w2, "/api/chat/conv/members/remove", json!({ "user": user, "ban": true }), "Đã xoá và chặn vĩnh viễn", false),
            _ => {}
        }
    }
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    groupmore::wire(ui, core, w); // v42
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_chat_info(move || open(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_gi_close(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_gi_open(false);
                ui.set_gi_editing(false);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_begin_edit(move || begin_edit(&core, &w));
    }
    {
        let w = w.clone();
        ui.on_gi_cancel_edit(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_gi_editing(false);
            }
        });
    }
    {
        let w = w.clone();
        ui.on_gi_edit_changed(move |t| edit_changed(&w, t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_save_name(move |n| save_name(core.clone(), w.clone(), n.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_member_tap(move |i| member_tap(&core, &w, i));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_add(move || groups::show(core.clone(), w.clone(), true));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_toggle_setting(move |k, admins_only| toggle_setting(core.clone(), w.clone(), k.to_string(), admins_only));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_leave(move || {
            if let Some(ui) = w.upgrade() {
                let is_owner = {
                    let st = core.st.lock().unwrap();
                    let o = st.cur.as_ref().and_then(|cid| st.convs.iter().find(|c| &c.id == cid)).map(|c| c.perm("owner")).unwrap_or(false);
                    o
                };
                let note = if is_owner { " Quyền chủ nhóm sẽ chuyển cho người khác." } else { "" };
                confirm(&core, &ui, "gi:c:leave".to_string(), &format!("Rời khỏi nhóm này?{}", note), "Rời nhóm");
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_gi_disband(move || {
            if let Some(ui) = w.upgrade() {
                confirm(&core, &ui, "gi:c:disband".to_string(), "Giải tán nhóm? Toàn bộ tin nhắn sẽ bị xoá cho mọi người.", "Giải tán nhóm");
            }
        });
    }
}
