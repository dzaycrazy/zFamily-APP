//! Feed · Bình luận · Hồ sơ · Bạn bè — nối giao diện ↔ API (Server/Feed/feed.js, Server/Friends/friends.js, Server/Profile/profile.js).
//! Cùng khuôn với app.rs: mạng chạy ở luồng riêng, kết quả đẩy về luồng giao diện bằng `ui_do`.
//! Là module con của `app` nên đọc được các mục riêng tư của app.rs (State, Core, ui_do, img, …).
//!
//! Quy ước cập nhật giao diện: danh sách dài (bảng tin, bài trong hồ sơ) KHÔNG dựng lại cả model mỗi lần có thay đổi nhỏ —
//! đổi cảm xúc / lưu bài / ảnh tải xong chỉ ghi đè đúng hàng (`set_row_data`), tải thêm trang thì `push` thêm hàng
//! → người dùng đang cuộn không bị giật về đầu.

use super::{ensure_avatars, fetch_decode, force_login, img, initial, load_list, open_conversation, open_story, render_story_feed, str_map, story_name, ui_do, State, C, STORY_MAX_BYTES, W};
use crate::api::{enc, ApiErr};
use crate::model::{FeedComment, FeedMedia, FeedPost, Person, Profile};
use crate::slintui::{ActionOption, CommentItem, FriendRow, MainWindow, PostItem};
use crate::{fmt, media, picker};
use serde_json::{json, Value};
use slint::{Color, ComponentHandle, Image, Model, ModelRc, Rgba8Pixel, SharedPixelBuffer, VecModel};
use std::collections::HashSet;
use std::io::{Cursor, Read};
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::Duration;

const FEED_PAGE: usize = 10;
/// Ảnh bài viết giải mã tối đa cạnh dài 720 px (máy chủ đã nén ≤ 1280 px)
const FEED_IMG_PX: u32 = 720;
/// Số ảnh bài viết giữ trong RAM (mỗi ảnh ≤ 720×720×4 ≈ 2 MB)
const FBUF_MAX: usize = 40;
const REACTIONS: [&str; 7] = ["👍", "❤️", "🥰", "😆", "😮", "😢", "😡"];

// ───────────────────────────── tiện ích ─────────────────────────────

pub(super) fn avatar_of(st: &State, user: &str) -> String {
    if user == st.me {
        return st.me_avatar.clone();
    }
    st.uav.get(user).or_else(|| st.avatars.get(user)).cloned().unwrap_or_default()
}

/// Ghi nhận bản đồ {user → đường avatar} máy chủ kèm theo; trả về các đường cần tải
fn absorb_users(core: &C, v: &Value) -> Vec<String> {
    let m = str_map(v);
    let mut st = core.st.lock().unwrap();
    let mut urls = Vec::new();
    for (k, a) in m {
        if !a.is_empty() {
            urls.push(a.clone());
        }
        st.uav.insert(k, a);
    }
    urls
}

fn parse_list<T: serde::de::DeserializeOwned>(v: &Value) -> Vec<T> {
    v.as_array().map(|a| a.iter().filter_map(|x| serde_json::from_value(x.clone()).ok()).collect()).unwrap_or_default()
}

/// Thông báo nhỏ ở đáy màn hình, tự tắt sau ~3 giây
pub(super) fn toast(w: &W, msg: String) {
    let m = msg.clone();
    ui_do(w, move |ui| ui.set_toast(m.into()));
    let w2 = w.clone();
    thread::spawn(move || {
        thread::sleep(Duration::from_millis(2800));
        ui_do(&w2, move |ui| {
            if ui.get_toast().as_str() == msg {
                ui.set_toast("".into());
            }
        });
    });
}

fn aud_label(a: &str) -> &'static str {
    match a {
        "all" => "Công khai",
        "me" => "Chỉ mình tôi",
        _ => "Bạn bè",
    }
}

fn find_post<'a>(st: &'a State, pid: &str) -> Option<&'a FeedPost> {
    st.feed.iter().find(|p| p.id == pid).or_else(|| st.profile_posts.iter().find(|p| p.id == pid))
}

fn open_sheet(ui: &MainWindow, title: &str, opts: Vec<(&str, &str, bool)>) {
    let rows: Vec<ActionOption> = opts.into_iter().map(|(k, l, d)| ActionOption { key: k.into(), label: l.into(), danger: d }).collect();
    ui.set_sheet_title(title.into());
    ui.set_sheet_options(ModelRc::new(VecModel::from(rows)));
    ui.set_sheet_open(true);
}

// ───────────────────────────── dựng dữ liệu cho giao diện (luồng UI) ─────────────────────────────

fn build_post(st: &State, p: &FeedPost) -> PostItem {
    let name = story_name(st, &p.user);
    let (avatar, has_avatar) = img(st, &avatar_of(st, &p.user));
    let still: Vec<&FeedMedia> = p.media.iter().filter(|m| m.kind != "video").collect();
    let videos = p.media.len() - still.len();
    // Ảnh: 0 = không có · 1 = đang tải · 2 = đã có · 4 = lỗi
    let (pimg, state, url) = match still.first() {
        None => (Image::default(), 0, String::new()),
        Some(m) => match st.fbuf.get(&m.url) {
            Some(b) => (Image::from_rgba8(b.clone()), 2, m.url.clone()),
            None if st.ffail.contains(&m.url) => (Image::default(), 4, m.url.clone()),
            None => (Image::default(), 1, m.url.clone()),
        },
    };
    let (shared, shared_head, shared_text) = match &p.shared {
        None => (false, String::new(), String::new()),
        Some(s) if s.unavailable => (true, "Bài viết gốc không còn hoặc bạn không có quyền xem".to_string(), String::new()),
        Some(s) => {
            let mut t = s.text.clone();
            if !s.media.is_empty() {
                if !t.is_empty() {
                    t.push('\n');
                }
                t.push_str(&format!("🖼 {} ảnh/video", s.media.len()));
            }
            (true, format!("Bài của {}", story_name(st, &s.user)), t)
        }
    };
    let summary = if p.reactions.total > 0 { format!("{} {}", p.reactions.top.join(""), p.reactions.total) } else { String::new() };
    PostItem {
        id: p.id.clone().into(),
        user: p.user.clone().into(),
        initial: initial(&name).into(),
        name: name.into(),
        avatar,
        has_avatar,
        time: fmt::ago(p.created_at).into(),
        audience: aud_label(&p.audience).into(),
        text: p.text.clone().into(),
        edited: p.edited_at > 0,
        img: pimg,
        img_state: state,
        img_url: url.into(),
        img_more: still.len().saturating_sub(1) as i32,
        video_count: videos as i32,
        video_url: p.media.iter().find(|m| m.kind == "video").map(|m| m.url.clone()).unwrap_or_default().into(),
        shared,
        shared_head: shared_head.into(),
        shared_text: shared_text.into(),
        react_summary: summary.into(),
        my_reaction: p.my_reaction.clone().into(),
        comments: p.comments as i32,
        shares: p.shares as i32,
        saved: p.saved,
    }
}

fn build_posts(st: &State, posts: &[FeedPost]) -> Vec<PostItem> {
    posts.iter().map(|p| build_post(st, p)).collect()
}

fn render_feed(core: &C, ui: &MainWindow) {
    let (items, more, scope) = {
        let st = core.st.lock().unwrap();
        (build_posts(&st, &st.feed), st.feed_next.is_some(), st.feed_scope)
    };
    ui.set_feed_scope(scope);
    ui.set_feed_more(more);
    ui.set_feed_items(ModelRc::new(VecModel::from(items)));
}

fn render_profile_posts(core: &C, ui: &MainWindow) {
    let (items, more) = {
        let st = core.st.lock().unwrap();
        (build_posts(&st, &st.profile_posts), st.profile_next.is_some())
    };
    ui.set_pf_posts_more(more);
    ui.set_pf_posts(ModelRc::new(VecModel::from(items)));
}

/// Thêm hàng vào cuối model (không dựng lại). Trả false nếu model hiện tại không phải VecModel (chưa từng gán).
fn push_rows(model: ModelRc<PostItem>, items: Vec<PostItem>) -> bool {
    match model.as_any().downcast_ref::<VecModel<PostItem>>() {
        Some(vm) => {
            for it in items {
                vm.push(it);
            }
            true
        }
        None => false,
    }
}

fn update_rows(model: ModelRc<PostItem>, item: &PostItem) {
    for i in 0..model.row_count() {
        if let Some(row) = model.row_data(i) {
            if row.id == item.id {
                model.set_row_data(i, item.clone());
            }
        }
    }
}

/// Dựng lại đúng hàng của 1 bài (ở bảng tin và/hoặc trang hồ sơ)
fn refresh_post_rows(core: &C, ui: &MainWindow, pid: &str) {
    let (a, b) = {
        let st = core.st.lock().unwrap();
        (
            st.feed.iter().find(|p| p.id == pid).map(|p| build_post(&st, p)),
            st.profile_posts.iter().find(|p| p.id == pid).map(|p| build_post(&st, p)),
        )
    };
    if let Some(it) = a {
        update_rows(ui.get_feed_items(), &it);
    }
    if let Some(it) = b {
        update_rows(ui.get_pf_posts(), &it);
    }
}

fn put_post(core: &C, w: &W, p: FeedPost) {
    let pid = p.id.clone();
    {
        let mut st = core.st.lock().unwrap();
        if let Some(x) = st.feed.iter_mut().find(|x| x.id == pid) {
            *x = p.clone();
        }
        if let Some(x) = st.profile_posts.iter_mut().find(|x| x.id == pid) {
            *x = p;
        }
    }
    let core2 = core.clone();
    ui_do(w, move |ui| refresh_post_rows(&core2, &ui, &pid));
}

fn remove_post(core: &C, w: &W, pid: &str) {
    {
        let mut st = core.st.lock().unwrap();
        st.feed.retain(|p| p.id != pid);
        st.profile_posts.retain(|p| p.id != pid);
    }
    let core2 = core.clone();
    ui_do(w, move |ui| {
        render_feed(&core2, &ui);
        render_profile_posts(&core2, &ui);
    });
}

/// Avatar tải xong → gắn vào các hàng đang chờ (bảng tin, hồ sơ, bạn bè, bình luận) mà không dựng lại danh sách. Gọi từ `ensure_avatars`.
pub(super) fn fill_avatars(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    for model in [ui.get_feed_items(), ui.get_pf_posts()] {
        for i in 0..model.row_count() {
            if let Some(mut row) = model.row_data(i) {
                if !row.has_avatar {
                    let (b, ok) = img(&st, &avatar_of(&st, row.user.as_str()));
                    if ok {
                        row.avatar = b;
                        row.has_avatar = true;
                        model.set_row_data(i, row);
                    }
                }
            }
        }
    }
    let rows = ui.get_fr_rows();
    for i in 0..rows.row_count() {
        if let Some(mut row) = rows.row_data(i) {
            if !row.has_avatar {
                let (b, ok) = img(&st, &avatar_of(&st, row.user.as_str()));
                if ok {
                    row.avatar = b;
                    row.has_avatar = true;
                    rows.set_row_data(i, row);
                }
            }
        }
    }
    let cs = ui.get_comments_items();
    for i in 0..cs.row_count() {
        if let Some(mut row) = cs.row_data(i) {
            if !row.has_avatar {
                let (b, ok) = img(&st, &avatar_of(&st, row.user.as_str()));
                if ok {
                    row.avatar = b;
                    row.has_avatar = true;
                    cs.set_row_data(i, row);
                }
            }
        }
    }
    if let Some(u) = st.profile_user.clone() {
        if !ui.get_pf_has_avatar() {
            let (b, ok) = img(&st, &avatar_of(&st, &u));
            if ok {
                ui.set_pf_avatar(b);
                ui.set_pf_has_avatar(true);
            }
        }
    }
}

// ───────────────────────────── Bảng tin ─────────────────────────────

fn load_feed(core: C, w: W, append: bool) {
    thread::spawn(move || {
        let (scope, before) = {
            let st = core.st.lock().unwrap();
            (st.feed_scope, if append { st.feed_next } else { None })
        };
        if append && before.is_none() {
            return;
        }
        ui_do(&w, |ui| {
            ui.set_feed_loading(true);
            ui.set_feed_error("".into());
        });
        let mut path = format!("/api/feed?scope={}&limit={}", if scope == 1 { "friends" } else { "all" }, FEED_PAGE);
        if let Some(b) = before {
            path.push_str(&format!("&before={}", b));
        }
        match core.api.get(&path) {
            Ok(j) => {
                let posts: Vec<FeedPost> = parse_list(&j["posts"]);
                let next = j["next"].as_i64();
                let urls = absorb_users(&core, &j["users"]);
                let mut appended: Option<Vec<FeedPost>> = None;
                let stale = {
                    let mut st = core.st.lock().unwrap();
                    if st.feed_scope != scope {
                        true // người dùng đã đổi bộ lọc trong lúc chờ → bỏ kết quả cũ
                    } else {
                        if append {
                            let known: HashSet<String> = st.feed.iter().map(|p| p.id.clone()).collect();
                            let fresh: Vec<FeedPost> = posts.into_iter().filter(|p| !known.contains(&p.id)).collect();
                            st.feed.extend(fresh.iter().cloned());
                            appended = Some(fresh);
                        } else {
                            st.feed = posts;
                        }
                        st.feed_next = next;
                        st.feed_loaded = true;
                        false
                    }
                };
                if stale {
                    ui_do(&w, |ui| ui.set_feed_loading(false));
                    return;
                }
                let core2 = core.clone();
                ui_do(&w, move |ui| {
                    match appended {
                        Some(rows) => {
                            let items = {
                                let st = core2.st.lock().unwrap();
                                build_posts(&st, &rows)
                            };
                            if !push_rows(ui.get_feed_items(), items) {
                                render_feed(&core2, &ui);
                            }
                            ui.set_feed_more(core2.st.lock().unwrap().feed_next.is_some());
                        }
                        None => render_feed(&core2, &ui),
                    }
                    ui.set_feed_loading(false);
                });
                ensure_avatars(core.clone(), w.clone(), urls);
                ensure_feed_images(core, w);
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_feed_loading(false);
                    ui.set_feed_error(m.into());
                });
            }
        }
    });
}

/// Tải nền ảnh đầu tiên của từng bài (bảng tin + hồ sơ), từng ảnh một. Xong ảnh nào cập nhật đúng hàng đó.
fn ensure_feed_images(core: C, w: W) {
    let todo: Vec<String> = {
        let mut guard = core.st.lock().unwrap();
        let st = &mut *guard;
        let mut urls: Vec<String> = Vec::new();
        for p in st.feed.iter().chain(st.profile_posts.iter()) {
            if let Some(m) = p.media.iter().find(|m| m.kind != "video") {
                urls.push(m.url.clone());
            }
        }
        urls.into_iter().filter(|u| !st.fbuf.contains_key(u) && !st.ffail.contains(u) && st.finflight.insert(u.clone())).collect()
    };
    if todo.is_empty() {
        return;
    }
    thread::spawn(move || {
        for u in todo {
            let res = fetch_decode(&core, &u, STORY_MAX_BYTES, FEED_IMG_PX);
            {
                let mut st = core.st.lock().unwrap();
                st.finflight.remove(&u);
                match &res {
                    Ok(b) => {
                        if st.fbuf.insert(u.clone(), b.clone()).is_none() {
                            st.forder.push_back(u.clone());
                        }
                        while st.forder.len() > FBUF_MAX {
                            if let Some(old) = st.forder.pop_front() {
                                st.fbuf.remove(&old);
                            }
                        }
                    }
                    Err(_) => {
                        st.ffail.insert(u.clone());
                    }
                }
            }
            ui_do(&w, move |ui| apply_feed_image(&ui, &u, res.ok()));
        }
    });
}

fn apply_feed_image(ui: &MainWindow, url: &str, b: Option<SharedPixelBuffer<Rgba8Pixel>>) {
    for model in [ui.get_feed_items(), ui.get_pf_posts()] {
        for i in 0..model.row_count() {
            if let Some(mut row) = model.row_data(i) {
                if row.img_url.as_str() == url && row.img_state != 2 {
                    match &b {
                        Some(buf) => {
                            row.img = Image::from_rgba8(buf.clone());
                            row.img_state = 2;
                        }
                        None => row.img_state = 4,
                    }
                    model.set_row_data(i, row);
                }
            }
        }
    }
}

/// Sự kiện SSE `{type:"feed", kind, pid}`: bài mới / bị xoá → tải lại trang đầu (gộp); có thay đổi (cảm xúc, bình luận…) → chỉ tải lại đúng bài đó.
pub(super) fn on_feed_event(core: &C, w: &W, ev: &Value) {
    let kind = ev["kind"].as_str().unwrap_or("").to_string();
    let pid = ev["pid"].as_str().unwrap_or("").to_string();
    if !core.st.lock().unwrap().feed_loaded {
        return;
    }
    if kind == "post" || kind == "delete" || pid.is_empty() {
        if core.feed_pending.swap(true, Ordering::SeqCst) {
            return;
        }
        let (core, w) = (core.clone(), w.clone());
        thread::spawn(move || {
            thread::sleep(Duration::from_millis(600));
            core.feed_pending.store(false, Ordering::SeqCst);
            load_feed(core, w, false);
        });
        return;
    }
    let known = find_post(&core.st.lock().unwrap(), &pid).is_some();
    let comments_open = core.st.lock().unwrap().comments_pid.as_deref() == Some(pid.as_str());
    if !known && !comments_open {
        return;
    }
    let (core, w) = (core.clone(), w.clone());
    thread::spawn(move || {
        if let Ok(j) = core.api.get(&format!("/api/feed/post/{}", enc(&pid))) {
            if let Ok(p) = serde_json::from_value::<FeedPost>(j["post"].clone()) {
                put_post(&core, &w, p);
            }
        }
    });
}

fn react(core: C, w: W, pid: String, emoji: String) {
    thread::spawn(move || match core.api.post("/api/feed/react", &json!({ "id": pid, "e": emoji })) {
        Ok(j) => {
            if let Ok(p) = serde_json::from_value::<FeedPost>(j["post"].clone()) {
                put_post(&core, &w, p);
            }
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => toast(&w, e.text()),
    });
}

/// Bấm cảm xúc đang có = gỡ (máy chủ gỡ khi nhận chuỗi rỗng); khác = đổi sang cảm xúc đó
fn toggle_react(core: &C, w: &W, pid: String, emoji: &str) {
    let mine = find_post(&core.st.lock().unwrap(), &pid).map(|p| p.my_reaction.clone()).unwrap_or_default();
    let e = if mine == emoji { String::new() } else { emoji.to_string() };
    react(core.clone(), w.clone(), pid, e);
}

// ───────────────────────────── Đăng bài ─────────────────────────────
// `POST /api/feed/create`, body nhị phân: [4 byte độ dài meta, big-endian][meta JSON {text, audience, files:[{size,w,h}]}][byte file 1][file 2]…
// App gửi ảnh GỐC (w/h = 0); máy chủ (v49.90+) tự xoay + thu nhỏ ≤ 1280 px + nén và ghi kích thước thật. Tối đa 10 ảnh hoặc 1 video mỗi bài.

fn pc_labels(st: &State) -> Vec<slint::SharedString> {
    st.fcompose.iter().map(|(n, p)| format!("{} · {}", n, fmt::bytes(p.len)).into()).collect()
}

fn open_compose(core: &C, ui: &MainWindow) {
    let old: Vec<(String, media::Prep)> = std::mem::take(&mut core.st.lock().unwrap().fcompose);
    for (_, p) in old {
        picker::discard(&p.path);
    }
    ui.set_pc_text("".into());
    ui.set_pc_audience(0);
    ui.set_pc_files(ModelRc::new(VecModel::from(Vec::<slint::SharedString>::new())));
    ui.set_pc_busy(false);
    ui.set_pc_error("".into());
    ui.set_pc_progress("".into());
    ui.set_pc_open(true);
}

fn close_compose(core: &C, ui: &MainWindow) {
    let old: Vec<(String, media::Prep)> = std::mem::take(&mut core.st.lock().unwrap().fcompose);
    for (_, p) in old {
        picker::discard(&p.path);
    }
    ui.set_pc_open(false);
    ui.set_pc_files(ModelRc::new(VecModel::from(Vec::<slint::SharedString>::new())));
}

fn compose_add_media(core: C, w: W) {
    if core.post_busy.swap(true, Ordering::SeqCst) {
        return;
    }
    let (core2, w2) = (core.clone(), w.clone());
    picker::pick(picker::Kind::Media, true, move |res| {
        let list = match res {
            Ok(l) => l,
            Err(e) => {
                core2.post_busy.store(false, Ordering::SeqCst);
                return ui_do(&w2, move |ui| ui.set_pc_error(e.into()));
            }
        };
        let mut errs: Vec<String> = Vec::new();
        for p in list {
            match media::prepare_media(&p.path) {
                Ok(prep) => core2.st.lock().unwrap().fcompose.push((p.name.clone(), prep)),
                Err(m) => {
                    picker::discard(&p.path);
                    errs.push(format!("{}: {}", p.name, m));
                }
            }
        }
        core2.post_busy.store(false, Ordering::SeqCst);
        let core3 = core2.clone();
        ui_do(&w2, move |ui| {
            let labels = pc_labels(&core3.st.lock().unwrap());
            ui.set_pc_files(ModelRc::new(VecModel::from(labels)));
            ui.set_pc_error(errs.join("\n").into());
        });
    });
}

fn compose_remove(core: &C, ui: &MainWindow, idx: usize) {
    let removed = {
        let mut st = core.st.lock().unwrap();
        if idx < st.fcompose.len() {
            Some(st.fcompose.remove(idx))
        } else {
            None
        }
    };
    if let Some((_, p)) = removed {
        picker::discard(&p.path);
    }
    let labels = pc_labels(&core.st.lock().unwrap());
    ui.set_pc_files(ModelRc::new(VecModel::from(labels)));
}

fn compose_post(core: C, w: W, text: String, audience: i32) {
    let files: Vec<media::Prep> = core.st.lock().unwrap().fcompose.iter().map(|(_, p)| p.clone()).collect();
    let text = text.trim().to_string();
    if text.is_empty() && files.is_empty() {
        ui_do(&w, |ui| ui.set_pc_error("Bài viết trống — viết gì đó hoặc thêm ảnh/video".into()));
        return;
    }
    if core.post_busy.swap(true, Ordering::SeqCst) {
        return;
    }
    ui_do(&w, |ui| {
        ui.set_pc_busy(true);
        ui.set_pc_error("".into());
        ui.set_pc_progress("Đang tải lên… 0%".into());
    });
    thread::spawn(move || {
        let aud = match audience {
            1 => "all",
            2 => "me",
            _ => "friends",
        };
        let meta = json!({
            "text": text,
            "audience": aud,
            "files": files.iter().map(|f| json!({ "size": f.len, "w": 0, "h": 0 })).collect::<Vec<Value>>()
        });
        let meta_b = serde_json::to_vec(&meta).unwrap_or_default();
        let mut head = (meta_b.len() as u32).to_be_bytes().to_vec();
        head.extend_from_slice(&meta_b);
        let total = head.len() as u64 + files.iter().map(|f| f.len).sum::<u64>();
        let mut body: Box<dyn Read> = Box::new(Cursor::new(head));
        for f in &files {
            match std::fs::File::open(&f.path) {
                Ok(file) => body = Box::new(body.chain(file)),
                Err(_) => {
                    core.post_busy.store(false, Ordering::SeqCst);
                    ui_do(&w, |ui| {
                        ui.set_pc_busy(false);
                        ui.set_pc_progress("".into());
                        ui.set_pc_error("Không đọc được tệp đã chọn".into());
                    });
                    return;
                }
            }
        }
        let mut last = std::time::Instant::now();
        let w2 = w.clone();
        let mut hook = |sent: u64| -> bool {
            if last.elapsed() >= Duration::from_millis(250) {
                last = std::time::Instant::now();
                let t = format!("Đang tải lên… {}% ({} / {})", sent * 100 / total.max(1), fmt::bytes(sent), fmt::bytes(total));
                ui_do(&w2, move |ui| ui.set_pc_progress(t.into()));
            }
            true
        };
        let res = core.api.upload("/api/feed/create", "application/octet-stream", total, body, &mut hook);
        core.post_busy.store(false, Ordering::SeqCst);
        match res {
            Ok(j) => {
                let urls = absorb_users(&core, &j["users"]);
                let core2 = core.clone();
                ui_do(&w, move |ui| {
                    close_compose(&core2, &ui);
                    ui.set_pc_busy(false);
                    ui.set_pc_progress("".into());
                });
                ensure_avatars(core.clone(), w.clone(), urls);
                load_feed(core, w, false);
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_pc_busy(false);
                    ui.set_pc_progress("".into());
                    ui.set_pc_error(m.into());
                });
            }
        }
    });
}

// ───────────────────────────── Bình luận ─────────────────────────────
// `GET /api/feed/comments?pid=&sort=relevant&limit=15&offset=` (bình luận gốc) · `&parent=<id>&sort=oldest` (trả lời) ·
// `POST /api/feed/comment {pid,parent,text}` · `POST /api/feed/comment/like {id,on}` · `DELETE /api/feed/comment/<id>`.
// Trả lời chỉ 1 cấp: trả lời của trả lời được máy chủ gắn vào bình luận gốc, nên app luôn gửi id của bình luận GỐC làm `parent`.

fn build_comments(st: &State) -> Vec<CommentItem> {
    st.comments
        .iter()
        .enumerate()
        .map(|(i, c)| {
            let name = story_name(st, &c.user);
            let (avatar, has_avatar) = img(st, &avatar_of(st, &c.user));
            let is_reply = !c.parent.is_empty();
            let expanded = !is_reply && st.comments.get(i + 1).map(|n| n.parent == c.id).unwrap_or(false);
            CommentItem {
                id: c.id.clone().into(),
                user: c.user.clone().into(),
                initial: initial(&name).into(),
                name: name.into(),
                avatar,
                has_avatar,
                text: c.text.clone().into(),
                time: fmt::ago(c.created_at).into(),
                likes: c.likes as i32,
                liked: c.liked,
                replies: c.replies as i32,
                is_reply,
                can_delete: c.can_delete,
                expanded,
            }
        })
        .collect()
}

fn render_comments(core: &C, ui: &MainWindow) {
    let (items, more, reply, title) = {
        let st = core.st.lock().unwrap();
        let n = st.comments_pid.as_deref().and_then(|pid| find_post(&st, pid)).map(|p| p.comments).unwrap_or(st.comments.len() as i64);
        (
            build_comments(&st),
            st.comments_next.is_some(),
            st.comment_reply.as_ref().map(|(_, n)| format!("Đang trả lời {}", n)).unwrap_or_default(),
            format!("Bình luận ({})", n),
        )
    };
    ui.set_comments_items(ModelRc::new(VecModel::from(items)));
    ui.set_comments_more(more);
    ui.set_comment_reply(reply.into());
    ui.set_comments_title(title.into());
}

fn open_comments(core: C, w: W, pid: String) {
    {
        let mut st = core.st.lock().unwrap();
        st.comments_pid = Some(pid.clone());
        st.comments.clear();
        st.comments_next = None;
        st.comment_reply = None;
    }
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        ui.set_comment_draft("".into());
        ui.set_comments_error("".into());
        render_comments(&core2, &ui);
        ui.set_comments_open(true);
    });
    load_comments(core, w, pid, false);
}

fn load_comments(core: C, w: W, pid: String, append: bool) {
    thread::spawn(move || {
        let offset = if append { core.st.lock().unwrap().comments_next } else { None };
        if append && offset.is_none() {
            return;
        }
        ui_do(&w, |ui| ui.set_comments_loading(true));
        let mut path = format!("/api/feed/comments?pid={}&sort=relevant&limit=15", enc(&pid));
        if let Some(o) = offset {
            path.push_str(&format!("&offset={}", o));
        }
        match core.api.get(&path) {
            Ok(j) => {
                let list: Vec<FeedComment> = parse_list(&j["comments"]);
                let urls = absorb_users(&core, &j["users"]);
                let ok = {
                    let mut st = core.st.lock().unwrap();
                    if st.comments_pid.as_deref() != Some(pid.as_str()) {
                        false // đã đóng / mở bài khác
                    } else {
                        if append {
                            let known: HashSet<String> = st.comments.iter().map(|c| c.id.clone()).collect();
                            st.comments.extend(list.into_iter().filter(|c| !known.contains(&c.id)));
                        } else {
                            st.comments = list;
                        }
                        st.comments_next = j["next"].as_i64();
                        true
                    }
                };
                if ok {
                    let core2 = core.clone();
                    ui_do(&w, move |ui| {
                        render_comments(&core2, &ui);
                        ui.set_comments_loading(false);
                    });
                    ensure_avatars(core, w, urls);
                }
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_comments_loading(false);
                    ui.set_comments_error(m.into());
                });
            }
        }
    });
}

fn expand_replies(core: C, w: W, cid: String) {
    thread::spawn(move || {
        let Some(pid) = core.st.lock().unwrap().comments_pid.clone() else { return };
        let path = format!("/api/feed/comments?pid={}&parent={}&sort=oldest&limit=40", enc(&pid), enc(&cid));
        match core.api.get(&path) {
            Ok(j) => {
                let list: Vec<FeedComment> = parse_list(&j["comments"]);
                let urls = absorb_users(&core, &j["users"]);
                {
                    let mut st = core.st.lock().unwrap();
                    if st.comments_pid.as_deref() != Some(pid.as_str()) {
                        return;
                    }
                    st.comments.retain(|c| c.parent != cid);
                    if let Some(i) = st.comments.iter().position(|c| c.id == cid) {
                        for (k, c) in list.into_iter().enumerate() {
                            st.comments.insert(i + 1 + k, c);
                        }
                    }
                }
                let core2 = core.clone();
                ui_do(&w, move |ui| render_comments(&core2, &ui));
                ensure_avatars(core, w, urls);
            }
            Err(e) => toast(&w, e.text()),
        }
    });
}

/// Đổi số bình luận của 1 bài (bảng tin + hồ sơ) rồi vẽ lại đúng hàng + tiêu đề khung bình luận
fn set_post_comments(core: &C, w: &W, pid: &str, n: i64) {
    {
        let mut guard = core.st.lock().unwrap();
        let st = &mut *guard; // tách mượn từng trường (qua MutexGuard thì không mượn 2 trường cùng lúc được)
        for p in st.feed.iter_mut().chain(st.profile_posts.iter_mut()) {
            if p.id == pid {
                p.comments = n;
            }
        }
    }
    let (core2, pid2) = (core.clone(), pid.to_string());
    ui_do(w, move |ui| {
        refresh_post_rows(&core2, &ui, &pid2);
        render_comments(&core2, &ui);
    });
}

fn send_comment(core: C, w: W, text: String) {
    let text = text.trim().to_string();
    if text.is_empty() {
        return;
    }
    let (pid, parent) = {
        let st = core.st.lock().unwrap();
        let Some(pid) = st.comments_pid.clone() else { return };
        (pid, st.comment_reply.as_ref().map(|(id, _)| id.clone()).unwrap_or_default())
    };
    ui_do(&w, |ui| {
        ui.set_comment_draft("".into());
        ui.set_comments_error("".into());
    });
    thread::spawn(move || match core.api.post("/api/feed/comment", &json!({ "pid": pid, "parent": parent, "text": text })) {
        Ok(j) => {
            let Ok(c) = serde_json::from_value::<FeedComment>(j["comment"].clone()) else { return };
            let total = j["postComments"].as_i64();
            {
                let mut st = core.st.lock().unwrap();
                if st.comments_pid.as_deref() == Some(pid.as_str()) {
                    if parent.is_empty() {
                        st.comments.insert(0, c);
                    } else if let Some(i) = st.comments.iter().position(|x| x.id == parent) {
                        st.comments[i].replies += 1;
                        let mut k = i + 1;
                        while k < st.comments.len() && st.comments[k].parent == parent {
                            k += 1;
                        }
                        st.comments.insert(k, c);
                    }
                    st.comment_reply = None;
                }
            }
            match total {
                Some(n) => set_post_comments(&core, &w, &pid, n),
                None => {
                    let core2 = core.clone();
                    ui_do(&w, move |ui| render_comments(&core2, &ui));
                }
            }
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_comment_draft(text.into()); // trả lại chữ đã gõ
                ui.set_comments_error(m.into());
            });
        }
    });
}

fn like_comment(core: C, w: W, cid: String) {
    let on = {
        let st = core.st.lock().unwrap();
        match st.comments.iter().find(|c| c.id == cid) {
            Some(c) => !c.liked,
            None => return,
        }
    };
    thread::spawn(move || match core.api.post("/api/feed/comment/like", &json!({ "id": cid, "on": on })) {
        Ok(j) => {
            {
                let mut st = core.st.lock().unwrap();
                if let Some(c) = st.comments.iter_mut().find(|c| c.id == cid) {
                    c.liked = j["liked"].as_bool().unwrap_or(on);
                    c.likes = j["likes"].as_i64().unwrap_or(c.likes);
                }
            }
            let core2 = core.clone();
            ui_do(&w, move |ui| render_comments(&core2, &ui));
        }
        Err(e) => toast(&w, e.text()),
    });
}

fn delete_comment(core: C, w: W, cid: String) {
    thread::spawn(move || match core.api.delete(&format!("/api/feed/comment/{}", enc(&cid))) {
        Ok(j) => {
            let pid = {
                let mut st = core.st.lock().unwrap();
                st.comments.retain(|c| c.id != cid && c.parent != cid);
                st.comments_pid.clone()
            };
            match (pid, j["postComments"].as_i64()) {
                (Some(pid), Some(n)) => set_post_comments(&core, &w, &pid, n),
                _ => {
                    let core2 = core.clone();
                    ui_do(&w, move |ui| render_comments(&core2, &ui));
                }
            }
        }
        Err(e) => toast(&w, e.text()),
    });
}

// ───────────────────────────── Hồ sơ ─────────────────────────────
// `GET /api/profile/<user>` → {profile:{displayName, bio, banner, bannerColor, relation, blockedByMe, status, stories, …}};
// bài viết của họ = `GET /api/feed?scope=all&user=<user>` (máy chủ tự lọc theo quyền xem).

fn parse_hex(s: &str) -> Option<Color> {
    let h = s.trim().trim_start_matches('#');
    if h.len() != 6 {
        return None;
    }
    let v = u32::from_str_radix(h, 16).ok()?;
    Some(Color::from_rgb_u8((v >> 16) as u8, (v >> 8) as u8, v as u8))
}

fn render_profile(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let Some(p) = st.profile.as_ref() else { return };
    let name = if p.display_name.is_empty() { p.user.clone() } else { p.display_name.clone() };
    let (avatar, has) = img(&st, &avatar_of(&st, &p.user));
    ui.set_pf_initial(initial(&name).into());
    ui.set_pf_name(name.into());
    ui.set_pf_user(p.user.clone().into());
    ui.set_pf_pronouns(p.pronouns.clone().into());
    ui.set_pf_bio(p.bio.clone().into());
    ui.set_pf_status(p.status.as_ref().and_then(|s| s["text"].as_str()).unwrap_or("").to_string().into());
    ui.set_pf_avatar(avatar);
    ui.set_pf_has_avatar(has);
    ui.set_pf_banner_color(parse_hex(&p.banner_color).unwrap_or_else(|| Color::from_rgb_u8(48, 48, 48)));
    ui.set_pf_relation(p.relation.clone().into());
    ui.set_pf_is_me(p.is_me);
    ui.set_pf_blocked_by_me(p.blocked_by_me);
    ui.set_pf_blocked_me(p.blocked_me);
    let in_feed = st.story_feed.iter().any(|f| f.user == p.user && !f.stories.is_empty());
    ui.set_pf_story_count(if in_feed { p.stories.len() as i32 } else { 0 });
}

pub(super) fn open_profile(core: C, w: W, user: String) {
    let (name, ini) = {
        let st = core.st.lock().unwrap();
        let n = story_name(&st, &user);
        let i = initial(&n);
        (n, i)
    };
    {
        let mut st = core.st.lock().unwrap();
        st.profile_user = Some(user.clone());
        st.profile = None;
        st.profile_posts.clear();
        st.profile_next = None;
    }
    let (core2, user2) = (core.clone(), user.clone());
    ui_do(&w, move |ui| {
        ui.set_pf_name(name.into());
        ui.set_pf_initial(ini.into());
        ui.set_pf_user(user2.clone().into());
        ui.set_pf_pronouns("".into());
        ui.set_pf_bio("".into());
        ui.set_pf_status("".into());
        ui.set_pf_relation("".into());
        ui.set_pf_is_me(false);
        ui.set_pf_blocked_by_me(false);
        ui.set_pf_blocked_me(false);
        ui.set_pf_story_count(0);
        ui.set_pf_has_banner(false);
        ui.set_pf_banner(Image::default());
        ui.set_pf_banner_color(Color::from_rgb_u8(48, 48, 48));
        ui.set_pf_error("".into());
        ui.set_pf_loading(true);
        let (av, has) = {
            let st = core2.st.lock().unwrap();
            img(&st, &avatar_of(&st, &user2))
        };
        ui.set_pf_avatar(av);
        ui.set_pf_has_avatar(has);
        ui.set_pf_posts(ModelRc::new(VecModel::from(Vec::<PostItem>::new())));
        ui.set_pf_posts_more(false);
        ui.set_pf_open(true);
    });
    thread::spawn(move || {
        load_profile(&core, &w, &user);
        load_profile_posts(core, w, user, false);
    });
}

/// Chạy trong luồng nền của người gọi
pub(super) fn load_profile(core: &C, w: &W, user: &str) {
    match core.api.get(&format!("/api/profile/{}", enc(user))) {
        Ok(j) => {
            let Ok(p) = serde_json::from_value::<Profile>(j["profile"].clone()) else {
                ui_do(w, |ui| {
                    ui.set_pf_loading(false);
                    ui.set_pf_error("Không đọc được hồ sơ".into());
                });
                return;
            };
            let (avatar, banner) = (p.avatar.clone(), p.banner.clone());
            {
                let mut st = core.st.lock().unwrap();
                if st.profile_user.as_deref() != Some(user) {
                    return;
                }
                st.uav.insert(p.user.clone(), p.avatar.clone());
                st.profile = Some(p);
            }
            let core2 = core.clone();
            ui_do(w, move |ui| {
                render_profile(&core2, &ui);
                ui.set_pf_loading(false);
            });
            ensure_avatars(core.clone(), w.clone(), vec![avatar]);
            if banner.starts_with('/') {
                if let Ok(b) = fetch_decode(core, &banner, STORY_MAX_BYTES, 720) {
                    let (core2, user2) = (core.clone(), user.to_string());
                    ui_do(w, move |ui| {
                        if core2.st.lock().unwrap().profile_user.as_deref() == Some(user2.as_str()) {
                            ui.set_pf_banner(Image::from_rgba8(b));
                            ui.set_pf_has_banner(true);
                        }
                    });
                }
            }
        }
        Err(ApiErr::Unauthorized) => force_login(core.clone(), w.clone(), "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(w, move |ui| {
                ui.set_pf_loading(false);
                ui.set_pf_error(m.into());
            });
        }
    }
}

fn load_profile_posts(core: C, w: W, user: String, append: bool) {
    let before = if append { core.st.lock().unwrap().profile_next } else { None };
    if append && before.is_none() {
        return;
    }
    ui_do(&w, |ui| ui.set_pf_posts_loading(true));
    let mut path = format!("/api/feed?scope=all&limit=8&user={}", enc(&user));
    if let Some(b) = before {
        path.push_str(&format!("&before={}", b));
    }
    match core.api.get(&path) {
        Ok(j) => {
            let posts: Vec<FeedPost> = parse_list(&j["posts"]);
            let next = j["next"].as_i64();
            let urls = absorb_users(&core, &j["users"]);
            let mut appended: Option<Vec<FeedPost>> = None;
            {
                let mut st = core.st.lock().unwrap();
                if st.profile_user.as_deref() != Some(user.as_str()) {
                    return;
                }
                if append {
                    let known: HashSet<String> = st.profile_posts.iter().map(|p| p.id.clone()).collect();
                    let fresh: Vec<FeedPost> = posts.into_iter().filter(|p| !known.contains(&p.id)).collect();
                    st.profile_posts.extend(fresh.iter().cloned());
                    appended = Some(fresh);
                } else {
                    st.profile_posts = posts;
                }
                st.profile_next = next;
            }
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                match appended {
                    Some(rows) => {
                        let items = {
                            let st = core2.st.lock().unwrap();
                            build_posts(&st, &rows)
                        };
                        if !push_rows(ui.get_pf_posts(), items) {
                            render_profile_posts(&core2, &ui);
                        }
                        ui.set_pf_posts_more(core2.st.lock().unwrap().profile_next.is_some());
                    }
                    None => render_profile_posts(&core2, &ui),
                }
                ui.set_pf_posts_loading(false);
            });
            ensure_avatars(core.clone(), w.clone(), urls);
            ensure_feed_images(core, w);
        }
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| {
                ui.set_pf_posts_loading(false);
                ui.set_pf_error(m.into());
            });
        }
    }
}

/// Mở đoạn chat riêng với `user` (tạo nếu chưa có) rồi chuyển sang khung chat
fn message_user(core: C, w: W, user: String) {
    thread::spawn(move || match core.api.post("/api/chat/conversations/dm", &json!({ "withUser": user })) {
        Ok(j) => {
            let Some(id) = j["conversation"]["id"].as_str().map(|s| s.to_string()) else {
                return toast(&w, "Máy chủ không trả đoạn chat".into());
            };
            load_list(core.clone(), w.clone()); // để khung chat tìm thấy đoạn mới khi dựng tiêu đề
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                ui.set_pf_open(false);
                ui.set_tab(0);
                open_conversation(&core2, &ui, id);
            });
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => toast(&w, e.text()),
    });
}

/// Hành động quan hệ với 1 người (dùng chung cho trang hồ sơ và tab Bạn bè)
fn friend_action(core: C, w: W, user: String, action: String) {
    if action == "message" {
        return message_user(core, w, user);
    }
    thread::spawn(move || {
        let res = match action.as_str() {
            "add" => core.api.post("/api/friends/request", &json!({ "toUser": user })),
            "cancel" => core.api.post("/api/friends/cancel", &json!({ "toUser": user })),
            "accept" => core.api.post("/api/friends/accept", &json!({ "fromUser": user })),
            "reject" => core.api.post("/api/friends/reject", &json!({ "fromUser": user })),
            "unfriend" => core.api.delete(&format!("/api/friends/{}", enc(&user))),
            "block" => core.api.post("/api/friends/block", &json!({ "user": user })),
            "unblock" => core.api.post("/api/friends/unblock", &json!({ "user": user })),
            _ => return,
        };
        match res {
            // máy chủ trả 200 + {ok:false, message} cho trường hợp "Đã là bạn / Đã có lời mời"
            Ok(j) if j["ok"].as_bool() == Some(false) => toast(&w, j["message"].as_str().unwrap_or("Không thực hiện được").to_string()),
            Ok(_) => {
                let msg = match action.as_str() {
                    "add" => "Đã gửi lời mời kết bạn",
                    "accept" => "Đã chấp nhận lời mời",
                    "cancel" => "Đã huỷ lời mời",
                    "unfriend" => "Đã huỷ kết bạn",
                    "block" => "Đã chặn",
                    "unblock" => "Đã bỏ chặn",
                    _ => "",
                };
                if !msg.is_empty() {
                    toast(&w, msg.to_string());
                }
                if core.st.lock().unwrap().profile_user.as_deref() == Some(user.as_str()) {
                    load_profile(&core, &w, &user);
                }
                load_friends_blocking(&core, &w);
                if action == "add" || action == "accept" || action == "block" {
                    refresh_list_soon_pub(&core, &w);
                }
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => toast(&w, e.text()),
        }
    });
}

fn refresh_list_soon_pub(core: &C, w: &W) {
    super::refresh_list_soon(core.clone(), w.clone());
}

fn report_user(core: C, w: W, user: String, reason: String) {
    thread::spawn(move || match core.api.post("/api/friends/report", &json!({ "user": user, "reason": reason, "note": "" })) {
        Ok(_) => toast(&w, "Đã gửi báo cáo".into()),
        Err(e) => toast(&w, e.text()),
    });
}

// ───────────────────────────── Bạn bè ─────────────────────────────
// `GET /api/friends/list` {friends, incoming, outgoing} · `/suggestions` · `/search?q=`.

static FR_PENDING: AtomicBool = AtomicBool::new(false);

fn absorb_persons(core: &C, list: &[Person]) -> Vec<String> {
    let mut st = core.st.lock().unwrap();
    let mut urls = Vec::new();
    for p in list {
        if !p.avatar.is_empty() {
            urls.push(p.avatar.clone());
        }
        st.uav.insert(p.user.clone(), p.avatar.clone());
    }
    urls
}

fn render_friends(core: &C, ui: &MainWindow) {
    let (rows, seg, nin, nfr) = {
        let st = core.st.lock().unwrap();
        let mk = |p: &Person, kind: &str, sub: String| -> FriendRow {
            let name = story_name(&st, &p.user);
            let (avatar, has_avatar) = img(&st, &avatar_of(&st, &p.user));
            FriendRow { user: p.user.clone().into(), initial: initial(&name).into(), name: name.into(), avatar, has_avatar, sub: sub.into(), kind: kind.into() }
        };
        let rows: Vec<FriendRow> = match st.fr_seg {
            1 => st
                .incoming
                .iter()
                .map(|p| mk(p, "incoming", "Muốn kết bạn với bạn".into()))
                .chain(st.outgoing.iter().map(|p| mk(p, "outgoing", "Đã gửi lời mời".into())))
                .collect(),
            2 => st
                .suggestions
                .iter()
                .map(|p| mk(p, "none", if p.mutual > 0 { format!("{} bạn chung", p.mutual) } else { "Gợi ý cho bạn".to_string() }))
                .collect(),
            3 => st
                .found
                .iter()
                .map(|p| {
                    let kind = match p.status.as_str() {
                        "friends" => "friend",
                        "pending_outgoing" => "outgoing",
                        "pending_incoming" => "incoming",
                        _ => "none",
                    };
                    mk(p, kind, String::new())
                })
                .collect(),
            _ => st
                .friends
                .iter()
                .map(|p| mk(p, "friend", if p.since > 0 { format!("Bạn từ {}", fmt::day_label(p.since)) } else { String::new() }))
                .collect(),
        };
        (rows, st.fr_seg, st.incoming.len() as i32, st.friends.len() as i32)
    };
    ui.set_fr_seg(seg);
    ui.set_fr_incoming(nin);
    ui.set_fr_friends(nfr);
    ui.set_fr_rows(ModelRc::new(VecModel::from(rows)));
}

/// Chạy trong luồng nền của người gọi
fn load_friends_blocking(core: &C, w: &W) {
    ui_do(w, |ui| {
        ui.set_fr_loading(true);
        ui.set_fr_error("".into());
    });
    match core.api.get("/api/friends/list") {
        Ok(j) => {
            let friends: Vec<Person> = parse_list(&j["friends"]);
            let incoming: Vec<Person> = parse_list(&j["incoming"]);
            let outgoing: Vec<Person> = parse_list(&j["outgoing"]);
            let mut urls = absorb_persons(core, &friends);
            urls.extend(absorb_persons(core, &incoming));
            urls.extend(absorb_persons(core, &outgoing));
            let need_sug = {
                let mut st = core.st.lock().unwrap();
                st.friends = friends;
                st.incoming = incoming;
                st.outgoing = outgoing;
                st.fr_seg == 2
            };
            if need_sug {
                load_suggestions_blocking(core);
            }
            let core2 = core.clone();
            ui_do(w, move |ui| {
                render_friends(&core2, &ui);
                ui.set_fr_loading(false);
            });
            ensure_avatars(core.clone(), w.clone(), urls);
        }
        Err(ApiErr::Unauthorized) => force_login(core.clone(), w.clone(), "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(w, move |ui| {
                ui.set_fr_loading(false);
                ui.set_fr_error(m.into());
            });
        }
    }
}

fn load_friends(core: C, w: W) {
    thread::spawn(move || load_friends_blocking(&core, &w));
}

fn load_suggestions_blocking(core: &C) {
    if let Ok(j) = core.api.get("/api/friends/suggestions") {
        let list: Vec<Person> = parse_list(&j["suggestions"]);
        absorb_persons(core, &list);
        core.st.lock().unwrap().suggestions = list;
    }
}

pub(super) fn refresh_friends_soon(core: C, w: W) {
    if FR_PENDING.swap(true, Ordering::SeqCst) {
        return;
    }
    thread::spawn(move || {
        thread::sleep(Duration::from_millis(400));
        FR_PENDING.store(false, Ordering::SeqCst);
        load_friends_blocking(&core, &w);
    });
}

fn search_friends(core: C, w: W, q: String) {
    let q = q.trim().to_string();
    if q.is_empty() {
        let back = {
            let mut st = core.st.lock().unwrap();
            if st.fr_seg == 3 {
                st.fr_seg = 0;
                st.found.clear();
                true
            } else {
                false
            }
        };
        if back {
            let core2 = core.clone();
            ui_do(&w, move |ui| render_friends(&core2, &ui));
        }
        return;
    }
    core.st.lock().unwrap().fr_seg = 3;
    thread::spawn(move || {
        ui_do(&w, |ui| ui.set_fr_loading(true));
        match core.api.get(&format!("/api/friends/search?q={}", enc(&q))) {
            Ok(j) => {
                let list: Vec<Person> = parse_list(&j["results"]);
                let urls = absorb_persons(&core, &list);
                core.st.lock().unwrap().found = list;
                let core2 = core.clone();
                ui_do(&w, move |ui| {
                    render_friends(&core2, &ui);
                    ui.set_fr_loading(false);
                });
                ensure_avatars(core, w, urls);
            }
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_fr_loading(false);
                    ui.set_fr_error(m.into());
                });
            }
        }
    });
}

// ───────────────────────────── bảng chọn hành động ─────────────────────────────

fn handle_sheet(core: &C, w: &W, ui: &MainWindow, ctx: String, key: String) {
    if key == "cancel" {
        return;
    }
    if ctx == "prv" {
        return super::privacy::on_sheet(core, w, &key); // P4: Cài đặt → Riêng tư
    }
    if ctx == "dls" {
        return super::dl::on_settings_sheet(core, w, &key); // v44: Cài đặt tải xuống (chỉ Wi-Fi · trần dung lượng)
    }
    if ctx.starts_with("dl:") {
        return super::dl::on_sheet(w, &ctx, &key); // v43: Mở / Lưu vào Tải xuống / Xoá (trang "Tệp đã tải")
    }
    if ctx.starts_with("gi:") {
        return super::groupinfo::on_sheet(core, w, ui, &ctx, &key); // P3: thao tác thành viên / xác nhận rời, giải tán nhóm
    }
    let (core, w) = (core.clone(), w.clone());
    if let Some(pid) = ctx.strip_prefix("post:") {
        let pid = pid.to_string();
        match key.as_str() {
            "save" | "unsave" => {
                let on = key == "save";
                thread::spawn(move || match core.api.post("/api/feed/save", &json!({ "id": pid, "on": on })) {
                    Ok(_) => {
                        {
                            let mut guard = core.st.lock().unwrap();
                            let st = &mut *guard;
                            for p in st.feed.iter_mut().chain(st.profile_posts.iter_mut()) {
                                if p.id == pid {
                                    p.saved = on;
                                }
                            }
                        }
                        let (core2, pid2) = (core.clone(), pid.clone());
                        ui_do(&w, move |ui| refresh_post_rows(&core2, &ui, &pid2));
                        let msg = if on { "Đã lưu bài viết" } else { "Đã bỏ lưu" };
                        toast(&w, msg.to_string());
                    }
                    Err(e) => toast(&w, e.text()),
                });
            }
            "share" => {
                thread::spawn(move || match core.api.post("/api/feed/share", &json!({ "id": pid, "text": "", "audience": "friends" })) {
                    Ok(_) => {
                        toast(&w, "Đã chia sẻ lên bảng tin của bạn".into());
                        load_feed(core, w, false);
                    }
                    Err(e) => toast(&w, e.text()),
                });
            }
            "hide" => {
                thread::spawn(move || match core.api.post("/api/feed/hide", &json!({ "id": pid, "on": true })) {
                    Ok(_) => {
                        remove_post(&core, &w, &pid);
                        toast(&w, "Đã ẩn bài viết".into());
                    }
                    Err(e) => toast(&w, e.text()),
                });
            }
            "report" => {
                thread::spawn(move || match core.api.post("/api/feed/report", &json!({ "id": pid })) {
                    Ok(_) => toast(&w, "Đã gửi báo cáo bài viết".into()),
                    Err(e) => toast(&w, e.text()),
                });
            }
            "profile" => {
                let user = find_post(&core.st.lock().unwrap(), &pid).map(|p| p.user.clone());
                if let Some(u) = user {
                    open_profile(core, w, u);
                }
            }
            "delete" => {
                core.st.lock().unwrap().sheet_ctx = format!("confirm:delete:{}", pid);
                open_sheet(ui, "Xoá bài viết này?", vec![("confirm", "Xoá bài viết", true), ("cancel", "Giữ lại", false)]);
            }
            _ => {}
        }
        return;
    }
    if ctx == "profile" {
        let Some(user) = core.st.lock().unwrap().profile_user.clone() else { return };
        match key.as_str() {
            "unblock" => friend_action(core, w, user, "unblock".into()),
            "block" => {
                core.st.lock().unwrap().sheet_ctx = format!("confirm:block:{}", user);
                open_sheet(ui, &format!("Chặn {}?", user), vec![("confirm", "Chặn", true), ("cancel", "Huỷ", false)]);
            }
            "unfriend" => {
                core.st.lock().unwrap().sheet_ctx = format!("confirm:unfriend:{}", user);
                open_sheet(ui, &format!("Huỷ kết bạn với {}?", user), vec![("confirm", "Huỷ kết bạn", true), ("cancel", "Giữ lại", false)]);
            }
            "report" => {
                core.st.lock().unwrap().sheet_ctx = format!("report:{}", user);
                open_sheet(
                    ui,
                    "Lý do báo cáo",
                    vec![
                        ("spam", "Spam", false),
                        ("harassment", "Quấy rối", false),
                        ("impersonation", "Giả mạo", false),
                        ("inappropriate", "Nội dung không phù hợp", false),
                        ("other", "Lý do khác", false),
                    ],
                );
            }
            _ => {}
        }
        return;
    }
    if let Some(rest) = ctx.strip_prefix("confirm:") {
        if key != "confirm" {
            return;
        }
        if let Some(pid) = rest.strip_prefix("delete:") {
            let pid = pid.to_string();
            thread::spawn(move || match core.api.delete(&format!("/api/feed/post/{}", enc(&pid))) {
                Ok(_) => {
                    remove_post(&core, &w, &pid);
                    toast(&w, "Đã xoá bài viết".into());
                }
                Err(e) => toast(&w, e.text()),
            });
        } else if let Some(u) = rest.strip_prefix("block:") {
            friend_action(core, w, u.to_string(), "block".into());
        } else if let Some(u) = rest.strip_prefix("unfriend:") {
            friend_action(core, w, u.to_string(), "unfriend".into());
        }
        return;
    }
    if let Some(user) = ctx.strip_prefix("report:") {
        report_user(core, w, user.to_string(), key);
    }
}

// ───────────────────────────── khởi tạo ─────────────────────────────

/// Sau khi đăng nhập xong: tên hiển thị của mọi người + danh sách bạn (để có số lời mời trên tab)
pub(super) fn on_boot(core: C, w: W) {
    thread::spawn(move || {
        if let Ok(j) = core.api.get("/api/account/names") {
            core.st.lock().unwrap().display = str_map(&j["names"]);
            let core2 = core.clone();
            ui_do(&w, move |ui| render_story_feed(&core2, &ui));
        }
        load_friends_blocking(&core, &w);
    });
}

/// Đăng xuất: dọn mọi thứ của Feed / Hồ sơ / Bạn bè trên giao diện
pub(super) fn reset_ui(ui: &MainWindow) {
    ui.set_feed_items(ModelRc::new(VecModel::from(Vec::<PostItem>::new())));
    ui.set_feed_more(false);
    ui.set_feed_error("".into());
    ui.set_pf_posts(ModelRc::new(VecModel::from(Vec::<PostItem>::new())));
    ui.set_fr_rows(ModelRc::new(VecModel::from(Vec::<FriendRow>::new())));
    ui.set_comments_items(ModelRc::new(VecModel::from(Vec::<CommentItem>::new())));
    ui.set_fr_incoming(0);
    ui.set_fr_friends(0);
    ui.set_fr_seg(0);
    ui.set_fr_query("".into());
    ui.set_feed_scope(0);
    ui.set_pc_open(false);
    ui.set_pf_open(false);
    ui.set_gi_open(false);
    ui.set_comments_open(false);
    ui.set_sheet_open(false);
    ui.set_react_open(false);
    ui.set_toast("".into());
    ui.set_tab(0);
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    // Chuyển tab: lần đầu mở mới tải
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_tab_changed(move |t| {
            if t == 1 {
                let loaded = core.st.lock().unwrap().feed_loaded;
                if !loaded {
                    load_feed(core.clone(), w.clone(), false);
                }
            } else if t == 2 {
                load_friends(core.clone(), w.clone());
            }
        });
    }

    // ── Bảng tin ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_feed_set_scope(move |s| {
            {
                let mut st = core.st.lock().unwrap();
                st.feed_scope = s;
                st.feed.clear();
                st.feed_next = None;
            }
            if let Some(ui) = w.upgrade() {
                render_feed(&core, &ui);
            }
            load_feed(core.clone(), w.clone(), false);
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_feed_load_more(move || load_feed(core.clone(), w.clone(), true));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_feed_refresh(move || load_feed(core.clone(), w.clone(), false));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_post_react_quick(move |pid| toggle_react(&core, &w, pid.to_string(), "👍"));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_post_react(move |pid, e| {
            if REACTIONS.contains(&e.as_str()) {
                toggle_react(&core, &w, pid.to_string(), e.as_str());
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_post_open_comments(move |pid| open_comments(core.clone(), w.clone(), pid.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_post_open_menu(move |pid| {
            let pid = pid.to_string();
            let opts: Option<Vec<(&str, &str, bool)>> = {
                let st = core.st.lock().unwrap();
                find_post(&st, &pid).map(|p| {
                    let mut v: Vec<(&str, &str, bool)> = Vec::new();
                    v.push(if p.saved { ("unsave", "Bỏ lưu bài viết", false) } else { ("save", "Lưu bài viết", false) });
                    v.push(("share", "Chia sẻ lên bảng tin của tôi", false));
                    v.push(("profile", "Xem trang cá nhân", false));
                    if p.user != st.me {
                        v.push(("hide", "Ẩn bài viết", false));
                        v.push(("report", "Báo cáo bài viết", true));
                    }
                    if p.can_delete {
                        v.push(("delete", "Xoá bài viết", true));
                    }
                    v
                })
            };
            if let (Some(opts), Some(ui)) = (opts, w.upgrade()) {
                core.st.lock().unwrap().sheet_ctx = format!("post:{}", pid);
                open_sheet(&ui, "Bài viết", opts);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_sheet_pick(move |key| {
            let ctx = core.st.lock().unwrap().sheet_ctx.clone();
            if let Some(ui) = w.upgrade() {
                ui.set_sheet_open(false);
                handle_sheet(&core, &w, &ui, ctx, key.to_string());
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_profile(move |u| open_profile(core.clone(), w.clone(), u.to_string()));
    }

    // ── Bình luận ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_close_comments(move || {
            {
                let mut st = core.st.lock().unwrap();
                st.comments_pid = None;
                st.comments.clear();
                st.comment_reply = None;
            }
            if let Some(ui) = w.upgrade() {
                ui.set_comments_open(false);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_send(move |t| send_comment(core.clone(), w.clone(), t.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_like(move |id| like_comment(core.clone(), w.clone(), id.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_delete(move |id| delete_comment(core.clone(), w.clone(), id.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_reply_to(move |id| {
            let id = id.to_string();
            {
                let mut st = core.st.lock().unwrap();
                let Some(c) = st.comments.iter().find(|c| c.id == id).cloned() else { return };
                let root = if c.parent.is_empty() { c.id.clone() } else { c.parent.clone() };
                let name = story_name(&st, &c.user);
                st.comment_reply = Some((root, name));
            }
            if let Some(ui) = w.upgrade() {
                render_comments(&core, &ui);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_cancel_reply(move || {
            core.st.lock().unwrap().comment_reply = None;
            if let Some(ui) = w.upgrade() {
                render_comments(&core, &ui);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comment_expand(move |id| expand_replies(core.clone(), w.clone(), id.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_comments_load_more(move || {
            let pid = core.st.lock().unwrap().comments_pid.clone();
            if let Some(pid) = pid {
                load_comments(core.clone(), w.clone(), pid, true);
            }
        });
    }

    // ── Đăng bài ──
    {
        let core = core.clone();
        let w = w.clone();
        ui.on_open_post_compose(move || {
            if let Some(ui) = w.upgrade() {
                open_compose(&core, &ui);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pc_add_media(move || compose_add_media(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pc_remove(move |i| {
            if let Some(ui) = w.upgrade() {
                compose_remove(&core, &ui, i.max(0) as usize);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pc_post(move |t, a| compose_post(core.clone(), w.clone(), t.to_string(), a));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pc_cancel(move || {
            if let Some(ui) = w.upgrade() {
                close_compose(&core, &ui);
            }
        });
    }

    // ── Hồ sơ ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pf_close(move || {
            {
                let mut st = core.st.lock().unwrap();
                st.profile_user = None;
                st.profile = None;
                st.profile_posts.clear();
            }
            if let Some(ui) = w.upgrade() {
                ui.set_pf_open(false);
                ui.set_pf_banner(Image::default());
                ui.set_pf_posts(ModelRc::new(VecModel::from(Vec::<PostItem>::new())));
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pf_act(move |a| {
            let Some(user) = core.st.lock().unwrap().profile_user.clone() else { return };
            friend_action(core.clone(), w.clone(), user, a.to_string());
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pf_open_story(move || {
            let user = core.st.lock().unwrap().profile_user.clone();
            if let Some(u) = user {
                open_story(core.clone(), w.clone(), u);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pf_load_more(move || {
            let user = core.st.lock().unwrap().profile_user.clone();
            if let Some(u) = user {
                let (core, w) = (core.clone(), w.clone());
                thread::spawn(move || load_profile_posts(core, w, u, true));
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_pf_open_menu(move || {
            let opts: Option<Vec<(&str, &str, bool)>> = {
                let st = core.st.lock().unwrap();
                st.profile.as_ref().filter(|p| !p.is_me).map(|p| {
                    let mut v: Vec<(&str, &str, bool)> = Vec::new();
                    if p.relation == "friends" {
                        v.push(("unfriend", "Huỷ kết bạn", true));
                    }
                    v.push(if p.blocked_by_me { ("unblock", "Bỏ chặn", false) } else { ("block", "Chặn", true) });
                    v.push(("report", "Báo cáo hồ sơ", true));
                    v
                })
            };
            if let (Some(opts), Some(ui)) = (opts, w.upgrade()) {
                core.st.lock().unwrap().sheet_ctx = "profile".to_string();
                open_sheet(&ui, "Tuỳ chọn", opts);
            }
        });
    }

    // ── Bạn bè ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_fr_set_seg(move |i| {
            let need_sug = {
                let mut st = core.st.lock().unwrap();
                st.fr_seg = i;
                i == 2 && st.suggestions.is_empty()
            };
            if let Some(ui) = w.upgrade() {
                if i != 3 {
                    ui.set_fr_query("".into());
                }
                render_friends(&core, &ui);
            }
            if need_sug {
                let (core, w) = (core.clone(), w.clone());
                thread::spawn(move || {
                    load_suggestions_blocking(&core);
                    let core2 = core.clone();
                    ui_do(&w, move |ui| render_friends(&core2, &ui));
                    let urls: Vec<String> = core.st.lock().unwrap().suggestions.iter().map(|p| p.avatar.clone()).filter(|a| !a.is_empty()).collect();
                    ensure_avatars(core, w, urls);
                });
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_fr_search(move |q| search_friends(core.clone(), w.clone(), q.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_fr_act(move |user, action| {
            if action.as_str() == "open" {
                open_profile(core.clone(), w.clone(), user.to_string());
            } else {
                friend_action(core.clone(), w.clone(), user.to_string(), action.to_string());
            }
        });
    }
}
