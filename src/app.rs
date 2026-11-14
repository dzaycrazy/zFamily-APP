//! Nối giao diện Slint ↔ API HTTPS. Mọi việc mạng chạy ở luồng riêng; kết quả đẩy về luồng UI
//! bằng `upgrade_in_event_loop`. Realtime = SSE trên HTTPS (api.open_stream), không WebSocket, không HTTP thường.

use crate::api::{enc, Api, ApiErr, LoginOutcome};
use crate::imgerr::{ImgErr, MAX_BYTES};
use crate::model::{self, is_online, Conv, Msg};
use crate::slintui::{AttRow, CommentItem, ConvItem, FriendRow, MainWindow, MsgItem, PostItem, StoryItem, StoryMutedItem, StoryViewerPerson};
use crate::{blob, chunkup, fmt, imgload, media, picker, store};
use serde_json::{json, Value};
use slint::{ComponentHandle, Image, ModelRc, Rgba8Pixel, SharedPixelBuffer, VecModel, Weak};
use std::collections::{HashMap, HashSet, VecDeque};
use std::io::{BufRead, BufReader, Cursor, Read};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

mod chatops;
mod chunk; // v43: upload chia khối cho tệp > 90 MB
mod dl; // v43: tải tệp về app · xuất ra Tải xuống · trang "Tệp đã tải"
mod extras;
mod groupinfo; // P3: panel Thông tin nhóm + tin hệ thống
mod groupmore; // v42: ảnh nhóm · bị chặn · AI · biệt danh · nền · tự huỷ · thông báo · ghim · báo cáo (phần còn lại của panel)
mod groups; // P3: tạo nhóm chat (+ thêm thành viên)
mod me; // P2: hồ sơ của mình + ghi chú
mod presence; // v38: báo trạng thái online/bận lên máy chủ
mod privacy; // P4: Cài đặt → Riêng tư (prefs/me · prefs/set)
mod social;

type W = Weak<MainWindow>;
type C = Arc<Core>;

#[derive(Default)]
struct State {
    me: String,
    me_avatar: String,
    convs: Vec<Conv>,
    avatars: HashMap<String, String>, // user → đường dẫn avatar
    names: HashMap<String, String>,   // người gửi đặc biệt (AI, zFamily ✓) → tên
    presence: HashMap<String, Value>,
    cur: Option<String>,
    msgs: Vec<Msg>,
    last_seen: HashMap<String, i64>,
    abuf: HashMap<String, SharedPixelBuffer<Rgba8Pixel>>, // đường dẫn → ảnh đã giải mã
    inflight: HashSet<String>,
    // Ảnh trong khung chat: bộ nhớ đệm GIỚI HẠN (LRU theo thứ tự nạp) để RAM không phình theo độ dài cuộc trò chuyện
    ibuf: HashMap<String, SharedPixelBuffer<Rgba8Pixel>>,
    iorder: VecDeque<String>,
    // url → lý do không tải/giải mã được. Rỗng = chỉ là "ảnh quá nặng để tự xem trước" (vẫn xem được khi chạm)
    ifail: HashMap<String, String>,
    // Story: /api/story/feed trả nguyên cả nội dung từng người (không phân trang) nên giữ thẳng trong RAM
    story_feed: Vec<model::StoryFeedPerson>,
    story_open_user: Option<String>,
    story_index: usize,
    /// Story đang soạn (tệp gốc đã nhận diện, chờ tải lên — nén/thu nhỏ do máy chủ lo)
    compose: Option<media::Prep>,

    // ── Feed · Hồ sơ · Bạn bè (xem app/social.rs) ──
    /// user → tên hiển thị (`/api/account/names`)
    display: HashMap<String, String>,
    /// user → đường dẫn avatar (do Feed / Bạn bè / Hồ sơ trả về; tách khỏi `avatars` vì danh sách chat ghi đè `avatars` mỗi lần tải)
    uav: HashMap<String, String>,
    feed: Vec<model::FeedPost>,
    /// 0 = tất cả · 1 = chỉ bạn bè
    feed_scope: i32,
    feed_next: Option<i64>,
    feed_loaded: bool,
    /// ảnh bài viết đã giải mã (LRU giới hạn, tách khỏi `ibuf` của chat vì `ibuf` bị xoá mỗi lần mở đoạn chat)
    fbuf: HashMap<String, SharedPixelBuffer<Rgba8Pixel>>,
    forder: VecDeque<String>,
    ffail: HashSet<String>,
    finflight: HashSet<String>,
    profile_user: Option<String>,
    profile: Option<model::Profile>,
    profile_posts: Vec<model::FeedPost>,
    profile_next: Option<i64>,
    comments_pid: Option<String>,
    comments: Vec<model::FeedComment>,
    comments_next: Option<i64>,
    /// (id bình luận gốc, tên người được trả lời)
    comment_reply: Option<(String, String)>,
    friends: Vec<model::Person>,
    incoming: Vec<model::Person>,
    outgoing: Vec<model::Person>,
    suggestions: Vec<model::Person>,
    found: Vec<model::Person>,
    /// 0 = bạn bè · 1 = lời mời · 2 = gợi ý · 3 = kết quả tìm
    fr_seg: i32,
    /// ngữ cảnh của bảng chọn hành động đang mở: "post:<id>" · "profile" · "report"
    sheet_ctx: String,
    /// các tệp đang soạn cho bài viết mới
    fcompose: Vec<(String, media::Prep)>,

    // ── Thao tác tin nhắn (xem app/chatops.rs) ──
    /// tin đang mở menu giữ
    menu_id: Option<String>,
    /// đang sửa tin này (gửi sẽ gọi /edit)
    edit_id: Option<String>,
    /// đang trả lời tin này (gửi kèm replyTo)
    reply_id: Option<String>,
    /// (đoạn chat, người đang nhập, lúc nhận) — chỉ báo "đang nhập…"
    typing: Option<(String, String, std::time::Instant)>,
    /// lần cuối mình báo "đang nhập"
    typing_sent: Option<std::time::Instant>,

    // ── v36: thông báo · nhạc · AI · thoại · gọi (xem app/extras.rs) ──
    ex: extras::Ex,
}

/// Tối đa bao nhiêu ảnh chat giữ trong RAM (mỗi ảnh ≤ 512×512×4 ≈ 1 MB)
const IMG_CACHE_MAX: usize = 40;
/// Chỉ tự tải ảnh của N tin có ảnh gần nhất; cũ hơn thì chạm mới tải
const IMG_AUTOLOAD: usize = 24;
const THUMB_PX: u32 = 512;
/// Khung xem ảnh: giải mã tối đa cạnh dài 4096 px (≈ 50 MB RAM, vẫn trong giới hạn texture GPU của đa số máy Android)
const VIEW_PX: u32 = 4096;
/// Ảnh xem trước (thumb) lớn hơn mức này thì KHÔNG tự tải — chạm mới tải (khỏi ngốn 4G/RAM lúc mở chat)
const THUMB_MAX_BYTES: u64 = 32 * 1024 * 1024;
/// Avatar nhỏ — giữ trần thấp
const AVATAR_MAX: u64 = 8 * 1024 * 1024;
/// Đường dẫn ảnh của máy chủ. Khoá cache trong app = đường này; yêu cầu thật thêm `?w=…&fmt=jpeg` (xem `tile_path` / `view_path`)
/// để MÁY CHỦ thu nhỏ + chuyển HEIC/AVIF/TIFF → JPEG (cần `npm i sharp heic-convert` ở máy chủ): ô ảnh chat chỉ ~30 KB,
/// khung xem 4096 px ~ vài trăm KB — ảnh gốc 10 MB…1 GB không còn kéo qua tunnel. Máy chủ chưa cài sharp thì vẫn trả ảnh gốc như cũ.
/// (Đường `/api/chat/image/<id>` của bản v29 là JSON base64 — KHÔNG phải byte ảnh — đã bỏ: nó khiến app tải ảnh gốc 2 lần.)
const THUMB_PREFIX: &str = "/api/chat/image-thumb/";
/// Cạnh dài (px) ô ảnh trong bong bóng chat khi xin máy chủ
const TILE_W: u32 = 480;
/// Các cỡ xin cho khung xem, thử lần lượt (hết RAM / quá nhiều điểm ảnh thì xuống cỡ nhỏ hơn)
const VIEW_STEPS: [u32; 2] = [4096, 2048];

/// Đường tải ô ảnh nhỏ từ khoá cache `thumb_url`
fn tile_path(url: &str) -> String {
    format!("{}?w={}&fmt=jpeg", url, TILE_W)
}
/// Đường tải ảnh cho khung xem ở cỡ `w` px
fn view_path(url: &str, w: u32) -> String {
    format!("{}?w={}&fmt=jpeg", url, w)
}

fn thumb_url(id: &str) -> String {
    format!("{}{}", THUMB_PREFIX, enc(id))
}

fn cache_image(st: &mut State, url: String, b: SharedPixelBuffer<Rgba8Pixel>) {
    if st.ibuf.insert(url.clone(), b).is_none() {
        st.iorder.push_back(url);
    }
    while st.iorder.len() > IMG_CACHE_MAX {
        if let Some(old) = st.iorder.pop_front() {
            st.ibuf.remove(&old);
        }
    }
}

struct Core {
    api: Api,
    st: Mutex<State>,
    sse_gen: AtomicU64,
    list_pending: AtomicBool,
    viewer_gen: AtomicU64, // tăng mỗi lần mở/đóng khung xem ảnh → kết quả tải cũ bị bỏ, tải dở bị huỷ
    attach_busy: AtomicBool, // đang chọn/tải lên tệp đính kèm chat
    attach_cancel: AtomicBool, // người dùng bấm Huỷ khi đang gửi tệp
    feed_pending: AtomicBool, // gộp nhiều sự kiện "feed" dồn dập thành 1 lần tải lại
    post_busy: AtomicBool,    // đang chọn/tải lên bài viết mới
    story_gen: AtomicU64,  // tương tự viewer_gen nhưng cho khung xem Story (huỷ auto-advance/tải dở khi đóng/chuyển)
    tab: String,
}

// ───────────────────────────── khởi tạo + nối callback ─────────────────────────────

pub fn wire(ui: &MainWindow) {
    let saved = store::load();
    blob::purge_tmp(); // dọn tệp tải dở của lần chạy trước
    picker::purge(); // dọn tệp tạm đã chọn (đăng story / đính kèm) còn sót
    let core: C = Arc::new(Core {
        api: Api::new(),
        st: Mutex::new(State::default()),
        sse_gen: AtomicU64::new(0),
        list_pending: AtomicBool::new(false),
        viewer_gen: AtomicU64::new(0),
        story_gen: AtomicU64::new(0),
        attach_busy: AtomicBool::new(false),
        attach_cancel: AtomicBool::new(false),
        feed_pending: AtomicBool::new(false),
        post_busy: AtomicBool::new(false),
        tab: format!("app{:x}", fmt::now_ms()),
    });
    let w = ui.as_weak();
    ui.set_dark(saved.dark);

    if saved.token.is_empty() {
        ui.set_page("login".into());
    } else {
        core.api.set_token(Some(saved.token));
        ui.set_page("splash".into());
        boot(core.clone(), w.clone());
    }

    // Đăng nhập
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_login(move |acc, pw| {
            let acc = acc.trim().to_string();
            let pw = pw.to_string();
            if acc.is_empty() || pw.is_empty() {
                ui_do(&w, |ui| ui.set_login_error("Nhập tài khoản và mật khẩu".into()));
                return;
            }
            ui_do(&w, |ui| {
                ui.set_busy(true);
                ui.set_login_error("".into());
            });
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || match core.api.login(&acc, &pw) {
                LoginOutcome::Ok(tok) => {
                    core.api.set_token(Some(tok.clone()));
                    let mut s = store::load();
                    s.token = tok;
                    store::save(&s);
                    ui_do(&w, |ui| {
                        ui.set_busy(false);
                        ui.set_page("splash".into());
                    });
                    boot(core, w);
                }
                LoginOutcome::Fail(m) => ui_do(&w, move |ui| {
                    ui.set_busy(false);
                    ui.set_login_error(m.into());
                }),
            });
        });
    }

    // Mở đoạn chat
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_conv(move |id| {
            if let Some(ui) = w.upgrade() {
                open_conversation(&core, &ui, id.to_string());
            }
        });
    }

    // Xem ảnh lớn / đóng
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_view_image(move |url| open_viewer(core.clone(), w.clone(), url.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_close_viewer(move || {
            core.viewer_gen.fetch_add(1, Ordering::SeqCst); // huỷ tải dở (ảnh 1 GB không tải tiếp nền)
            if let Some(ui) = w.upgrade() {
                ui.set_viewer_open(false);
                ui.set_viewer_img(Image::default()); // thả buffer ảnh lớn
                ui.set_viewer_error("".into());
                ui.set_viewer_note("".into());
                dl::viewer_closed(); // v44: nút Tải của khung xem
                ui.set_viewer_dl(-1);
            }
        });
    }

    // Quay lại danh sách
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_back(move || {
            let prev = {
                let mut st = core.st.lock().unwrap();
                st.typing_sent = None;
                st.edit_id = None;
                st.reply_id = None;
                st.typing = None;
                st.cur.take()
            };
            if let Some(cid) = prev {
                chatops::send_typing(&core, cid, false);
            }
            ui_do(&w, |ui| {
                ui.set_mode_label("".into());
                ui.set_typing("".into());
            });
            ui_do(&w, |ui| ui.set_page("main".into()));
            refresh_list(core.clone(), w.clone());
        });
    }

    // Gửi tin
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_send(move |text| {
            let text = text.trim().to_string();
            if text.is_empty() {
                return;
            }
            let Some(cid) = core.st.lock().unwrap().cur.clone() else { return };
            // đang sửa tin → /edit · đang trả lời → /send kèm replyTo
            let (edit, reply, was_typing) = {
                let mut st = core.st.lock().unwrap();
                (st.edit_id.take(), st.reply_id.take(), st.typing_sent.take().is_some())
            };
            if was_typing {
                chatops::send_typing(&core, cid.clone(), false);
            }
            ui_do(&w, |ui| {
                ui.set_draft("".into());
                ui.set_chat_error("".into());
                ui.set_mode_label("".into());
            });
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                let (path, body) = match &edit {
                    Some(id) => ("/api/chat/edit", json!({ "conversationId": cid, "messageId": id, "text": text })),
                    None => {
                        let mut b = json!({ "conversationId": cid, "text": text });
                        if let Some(r) = &reply {
                            b["replyTo"] = json!(r);
                        }
                        if let Some(extra) = extras::ai_fields(&core) {
                            if let (Some(bo), Some(eo)) = (b.as_object_mut(), extra.as_object()) {
                                for (k, v) in eo {
                                    bo.insert(k.clone(), v.clone());
                                }
                            }
                        }
                        ("/api/chat/send", b)
                    }
                };
                let scroll = edit.is_none();
                match core.api.post(path, &body) {
                    Ok(j) => {
                        let list: Vec<Msg> = match j.get("messages").and_then(|m| m.as_array()) {
                            Some(a) => a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect(),
                            None => serde_json::from_value::<Msg>(j["message"].clone()).ok().into_iter().collect(),
                        };
                        let show = {
                            let mut st = core.st.lock().unwrap();
                            let same = st.cur.as_deref() == Some(cid.as_str());
                            if same {
                                for m in list {
                                    merge_msg(&mut st, m);
                                }
                            }
                            same
                        };
                        if show {
                            let core2 = core.clone();
                            ui_do(&w, move |ui| render_msgs_inner(&core2, &ui, scroll));
                        }
                        refresh_list_soon(core, w);
                    }
                    Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
                    Err(e) => {
                        let m = e.text();
                        let label = if edit.is_some() { "Đang sửa tin nhắn" } else if reply.is_some() { "Đang trả lời" } else { "" };
                        {
                            let mut st = core.st.lock().unwrap();
                            st.edit_id = edit.clone();
                            st.reply_id = reply.clone();
                        }
                        ui_do(&w, move |ui| {
                            ui.set_draft(text.into()); // trả lại chữ đã gõ — không mất tin
                            ui.set_chat_error(m.into());
                            ui.set_mode_label(label.into());
                        });
                    }
                }
            });
        });
    }

    // Đăng xuất
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_logout(move || {
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                let _ = core.api.post("/api/logout", &json!({}));
                force_login(core, w, "");
            });
        });
    }

    // Sáng / tối
    {
        ui.on_toggle_theme({
            let w = w.clone();
            move || {
                if let Some(ui) = w.upgrade() {
                    let d = !ui.get_dark();
                    ui.set_dark(d);
                    let mut s = store::load();
                    s.dark = d;
                    store::save(&s);
                }
            }
        });
    }

    // Chạm vào dải "mất kết nối" → thử tải lại
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_reload(move || {
            refresh_list(core.clone(), w.clone());
            refresh_story_feed(core.clone(), w.clone());
        });
    }

    // ── Story ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_story(move |user| open_story(core.clone(), w.clone(), user.to_string()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_close_story(move || close_story(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_next(move || {
            let (user, gen) = {
                let st = core.st.lock().unwrap();
                (st.story_open_user.clone(), core.story_gen.load(Ordering::SeqCst))
            };
            if let Some(u) = user {
                story_step(core.clone(), w.clone(), gen, u, 1);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_prev(move || {
            let (user, gen) = {
                let st = core.st.lock().unwrap();
                (st.story_open_user.clone(), core.story_gen.load(Ordering::SeqCst))
            };
            if let Some(u) = user {
                story_step(core.clone(), w.clone(), gen, u, -1);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_react(move |emoji| {
            let emoji = emoji.to_string();
            let target = {
                let st = core.st.lock().unwrap();
                st.story_open_user.clone().and_then(|u| {
                    st.story_feed
                        .iter()
                        .find(|p| p.user == u)
                        .and_then(|p| p.stories.get(st.story_index))
                        .map(|s| s.id.clone())
                })
            };
            let Some(sid) = target else { return };
            if let Some(ui) = w.upgrade() {
                ui.set_story_my_reaction(emoji.clone().into());
            }
            let core = core.clone();
            thread::spawn(move || {
                let _ = core.api.post("/api/story/react", &json!({ "id": sid, "emoji": emoji }));
            });
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_story_viewers(move || load_story_viewers(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_close_story_viewers(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_story_viewers_open(false);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_toggle_mute(move || {
            let Some(user) = core.st.lock().unwrap().story_open_user.clone() else { return };
            let next_muted = {
                let st = core.st.lock().unwrap();
                st.story_feed.iter().find(|p| p.user == user).map(|p| !p.muted).unwrap_or(true)
            };
            if let Some(ui) = w.upgrade() {
                ui.set_story_muted(next_muted);
            }
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                let _ = core.api.post("/api/story/mute", &json!({ "user": user, "muted": next_muted }));
                refresh_story_feed(core, w);
            });
        });
    }
    {
        let core = core.clone();
        ui.on_story_report(move || {
            let target = {
                let st = core.st.lock().unwrap();
                st.story_open_user.clone().and_then(|u| {
                    st.story_feed
                        .iter()
                        .find(|p| p.user == u)
                        .and_then(|p| p.stories.get(st.story_index))
                        .map(|s| s.id.clone())
                })
            };
            let Some(sid) = target else { return };
            let core = core.clone();
            thread::spawn(move || {
                let _ = core.api.post("/api/story/report", &json!({ "id": sid }));
            });
        });
    }

    // ── Story: đăng mới · quản lý tin của mình · cài đặt ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_add(move || story_add(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_compose_cancel(move || compose_cancel(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_compose_post(move |caption, aud| compose_post(core.clone(), w.clone(), caption.to_string(), aud));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_delete(move || story_delete(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_story_cycle_audience(move || story_cycle_audience(core.clone(), w.clone()));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_story_settings(move || open_story_settings(core.clone(), w.clone()));
    }
    {
        let w = w.clone();
        ui.on_close_story_settings(move || {
            if let Some(ui) = w.upgrade() {
                ui.set_ss_open(false);
            }
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ss_set_audience(move |a| {
            let prev = w.upgrade().map(|ui| ui.get_ss_audience()).unwrap_or(0);
            if let Some(ui) = w.upgrade() {
                ui.set_ss_audience(a);
            }
            let mode = if a == 1 { "all" } else { "friends" };
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                match core.api.post("/api/story/settings", &json!({ "audience": { "mode": mode, "users": [] } })) {
                    Ok(_) => refresh_story_feed(core, w),
                    Err(_) => ui_do(&w, move |ui| ui.set_ss_audience(prev)), // máy chủ từ chối → trả lại lựa chọn cũ
                }
            });
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ss_set_dot(move |d| {
            let prev = w.upgrade().map(|ui| ui.get_ss_dot()).unwrap_or(true);
            if let Some(ui) = w.upgrade() {
                ui.set_ss_dot(d);
            }
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                if core.api.post("/api/story/settings", &json!({ "dot": d })).is_err() {
                    ui_do(&w, move |ui| ui.set_ss_dot(prev));
                }
            });
        });
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_ss_unmute(move |user| {
            let user = user.to_string();
            let (core, w) = (core.clone(), w.clone());
            thread::spawn(move || {
                let _ = core.api.post("/api/story/mute", &json!({ "user": user, "muted": false }));
                load_muted(core.clone(), w.clone());
                refresh_story_feed(core, w);
            });
        });
    }

    // ── Đính kèm tệp trong chat ──
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_attach(move || attach(core.clone(), w.clone()));
    }

    // ── Feed · Hồ sơ · Bạn bè ──
    social::wire(ui, &core, &w);
    extras::wire(ui, &core, &w);
    chatops::wire(ui, &core, &w);
    dl::wire(ui, &core, &w);
    {
        let core = core.clone();
        ui.on_attach_cancel(move || core.attach_cancel.store(true, Ordering::SeqCst));
    }
    me::wire(ui, &core, &w);
    groups::wire(ui, &core, &w);
    groupinfo::wire(ui, &core, &w);
    privacy::wire(ui, &core, &w);
}

// ───────────────────────────── tiện ích ─────────────────────────────

fn ui_do<F: FnOnce(MainWindow) + Send + 'static>(w: &W, f: F) {
    let _ = w.upgrade_in_event_loop(f);
}

fn str_map(v: &Value) -> HashMap<String, String> {
    v.as_object()
        .map(|o| o.iter().filter_map(|(k, v)| v.as_str().map(|s| (k.clone(), s.to_string()))).collect())
        .unwrap_or_default()
}

fn merge_msg(st: &mut State, m: Msg) {
    match st.msgs.iter().position(|x| x.id == m.id) {
        Some(i) => st.msgs[i] = m,
        None => st.msgs.push(m),
    }
    st.msgs.sort_by_key(|m| m.time);
}

fn decode(b: &[u8], max: u32) -> Option<SharedPixelBuffer<Rgba8Pixel>> {
    let im = image::load_from_memory(b).ok()?.thumbnail(max, max).to_rgba8();
    let (w, h) = im.dimensions();
    Some(SharedPixelBuffer::<Rgba8Pixel>::clone_from_slice(im.as_raw(), w, h))
}

/// Bản dùng được qua luồng khác (`Image` của Slint không `Send` — chỉ dựng `Image` bên trong `ui_do`).
fn img_buf(st: &State, url: &str) -> Option<SharedPixelBuffer<Rgba8Pixel>> {
    st.abuf.get(url).cloned()
}

fn buf_img(b: Option<SharedPixelBuffer<Rgba8Pixel>>) -> (Image, bool) {
    match b {
        Some(b) => (Image::from_rgba8(b), true),
        None => (Image::default(), false),
    }
}

fn img(st: &State, url: &str) -> (Image, bool) {
    match st.abuf.get(url) {
        Some(b) => (Image::from_rgba8(b.clone()), true),
        None => (Image::default(), false),
    }
}

fn initial(s: &str) -> String {
    s.chars().next().map(|c| c.to_uppercase().to_string()).unwrap_or_else(|| "?".into())
}

fn other_member(st: &State, c: &Conv) -> String {
    c.members.iter().find(|m| **m != st.me).cloned().unwrap_or_else(|| "Đoạn chat".into())
}

fn conv_title(st: &State, c: &Conv) -> String {
    match c.kind.as_str() {
        "official" => "zFamily".into(),
        "ai" => "AI".into(),
        _ => c.name.clone().filter(|n| !n.is_empty()).unwrap_or_else(|| other_member(st, c)),
    }
}

fn conv_avatar_url(st: &State, c: &Conv) -> String {
    match c.kind.as_str() {
        "dm" => st.avatars.get(&other_member(st, c)).cloned().unwrap_or_default(),
        "group" => c.avatar_url.clone().unwrap_or_default(),
        _ => String::new(),
    }
}

fn conv_online(st: &State, c: &Conv) -> bool {
    c.kind == "dm" && st.presence.get(&other_member(st, c)).map(is_online).unwrap_or(false)
}

fn preview(st: &State, c: &Conv) -> String {
    let Some(l) = &c.last_message else { return "Chưa có tin nhắn".into() };
    let body = if l.deleted {
        "Tin nhắn đã thu hồi".to_string()
    } else if !l.text.is_empty() {
        l.text.replace('\n', " ")
    } else if l.has_voice {
        "Tin nhắn thoại".into()
    } else if let Some(loc) = &l.location {
        if loc.get("kind").and_then(|x| x.as_str()) == Some("live") { "Live Location".into() } else { "Vị trí".into() }
    } else if l.has_image {
        "Ảnh".into()
    } else if l.has_video {
        "Video".into()
    } else if l.has_file {
        "Tệp đính kèm".into()
    } else if l.att_count > 0 {
        "Tệp đính kèm".into()
    } else if l.call.is_some() || l.group_call.is_some() {
        "Cuộc gọi".into()
    } else if let Some(s) = &l.system {
        groupinfo::system_text(st, &l.from, s)
    } else if let Some(t) = &l.official_title {
        t.clone()
    } else {
        "…".into()
    };
    if l.from == st.me && !l.from.is_empty() {
        format!("Bạn: {}", body)
    } else if c.kind == "group" && !l.from.is_empty() {
        format!("{}: {}", st.names.get(&l.from).unwrap_or(&l.from), body)
    } else {
        body
    }
}

// ───────────────────────────── vẽ giao diện (luồng UI) ─────────────────────────────

fn render_list(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let items: Vec<ConvItem> = st
        .convs
        .iter()
        .map(|c| {
            let title = conv_title(&st, c);
            let (avatar, has_avatar) = img(&st, &conv_avatar_url(&st, c));
            let last_t = c.last_message.as_ref().map(|l| l.time).unwrap_or(c.last_activity);
            ConvItem {
                id: c.id.clone().into(),
                initial: initial(&title).into(),
                title: title.into(),
                preview: preview(&st, c).into(),
                time: fmt::list_time(last_t).into(),
                unread: if c.marked_unread { c.unread_count.max(1) as i32 } else { c.unread_count as i32 },
                avatar,
                has_avatar,
                pinned: c.pinned_at > 0,
                online: conv_online(&st, c),
            }
        })
        .collect();
    ui.set_convs(ModelRc::new(VecModel::from(items)));
}

fn render_head(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let Some(cid) = st.cur.clone() else { return };
    let Some(c) = st.convs.iter().find(|c| c.id == cid) else { return };
    let title = conv_title(&st, c);
    let (avatar, has) = img(&st, &conv_avatar_url(&st, c));
    ui.set_chat_initial(initial(&title).into());
    ui.set_chat_avatar(avatar);
    ui.set_chat_has_avatar(has);
    let sub: String = if c.kind == "group" {
        format!("{} thành viên", c.members.len())
    } else if conv_online(&st, c) {
        "Đang hoạt động".to_string()
    } else {
        String::new()
    };
    ui.set_chat_sub(sub.into());
    ui.set_can_send(c.can_send());
    let (bg, has_bg) = groupmore::chat_bg(c); // nền chung của đoạn chat (màu sẵn có)
    ui.set_chat_bg(bg);
    ui.set_chat_has_bg(has_bg);
    ui.set_chat_title(title.into());
    drop(st);
    extras::sync_chat(core, ui);
}

fn render_me(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let (avatar, has) = img(&st, &st.me_avatar);
    ui.set_me_avatar(avatar);
    ui.set_me_has_avatar(has);
}

fn render_all(core: &C, ui: &MainWindow) {
    render_list(core, ui);
    render_head(core, ui);
    render_me(core, ui);
    groupinfo::sync(core, ui); // panel Thông tin nhóm (nếu đang mở)
}

fn render_msgs(core: &C, ui: &MainWindow) {
    render_msgs_inner(core, ui, true);
}

/// `scroll = false` khi chỉ cập nhật ảnh/nhãn — không giật người đọc đang cuộn lên xem tin cũ
fn render_msgs_inner(core: &C, ui: &MainWindow, scroll: bool) {
    let st = core.st.lock().unwrap();
    // chỉ N tin có ảnh gần nhất được tự tải
    let auto: HashSet<&str> = st
        .msgs
        .iter()
        .rev()
        .filter(|m| !m.deleted && !m.image_ids().is_empty())
        .take(IMG_AUTOLOAD)
        .map(|m| m.id.as_str())
        .collect();
    let group = st
        .cur
        .as_ref()
        .and_then(|id| st.convs.iter().find(|c| &c.id == id))
        .map(|c| c.kind == "group")
        .unwrap_or(false);
    let others_seen = st.last_seen.iter().filter(|(u, _)| **u != st.me).map(|(_, t)| *t).max().unwrap_or(0);
    let last_mine = st.msgs.iter().rposition(|m| m.from == st.me);
    let mut items: Vec<MsgItem> = Vec::with_capacity(st.msgs.len());
    let mut prev_time = 0i64;
    let mut prev_from = String::new();
    for (i, m) in st.msgs.iter().enumerate() {
        let mine = m.from == st.me;
        let new_day = prev_time == 0 || !fmt::same_day(prev_time, m.time);
        let kind = if m.deleted {
            "deleted"
        } else if m.system.is_some() {
            "system"
        } else {
            "text"
        };
        let text = if m.deleted {
            "Tin nhắn đã thu hồi".to_string()
        } else if let Some(s) = m.system.as_ref().filter(|_| m.text.is_empty()) {
            groupinfo::system_text(&st, &m.from, s)
        } else {
            m.text.clone()
        };
        let ids = if m.deleted { Vec::new() } else { m.image_ids() };
        // Ảnh: 0 = không có · 1 = đang tải · 2 = đã có · 3 = chạm để tải · 4 = lỗi (kèm lý do)
        let (img, img_state, img_url, img_err) = match ids.first() {
            None => (Image::default(), 0, String::new(), String::new()),
            Some(first) => {
                let url = thumb_url(first);
                match st.ibuf.get(&url) {
                    Some(b) => (Image::from_rgba8(b.clone()), 2, url, String::new()),
                    None => match st.ifail.get(&url) {
                        Some(r) if r.is_empty() => (Image::default(), 3, url, String::new()),
                        Some(r) => (Image::default(), 4, url, r.clone()),
                        None if !auto.contains(m.id.as_str()) => (Image::default(), 3, url, String::new()),
                        None => (Image::default(), 1, url, String::new()),
                    },
                }
            }
        };
        let (media, media_url, media_label) = extras::media_for(m);
        // Tệp đính kèm: mỗi tệp 1 hàng có trạng thái Tải / … / Mở (ảnh + video đi đường riêng; thoại KHÔNG có hàng tải)
        let att_rows: Vec<AttRow> = m
            .downloadables()
            .into_iter()
            .filter(|d| d.k == "file")
            .map(|d| AttRow {
                ext: dl::ext_badge(&d.name).into(),
                size: (if d.size > 0 { fmt::bytes(d.size) } else { String::new() }).into(),
                state: dl::state_of(&d.k, &d.id),
                name: (if d.name.is_empty() { "Tệp".to_string() } else { d.name }).into(),
            })
            .collect();
        let mut extra = if m.deleted || !media.is_empty() || !att_rows.is_empty() { String::new() } else { m.attachment_label() };
        if m.expired && ids.is_empty() && !m.deleted {
            extra = "Ảnh xem một lần đã hết hạn".into();
        }
        // v44: lời trả lời Story / Ghi chú → khung trích dẫn riêng ("X đã trả lời tin của bạn" + nội dung đã chụp); không thì trích dẫn thường
        let quote = if m.deleted { None } else { m.story_note_quote(&st.me, &|u: &str| st.names.get(u).cloned().unwrap_or_else(|| u.to_string())) };
        let reply = match &m.reply_to {
            _ if quote.is_some() => quote.clone().unwrap_or_default(),
            Some(r) if !m.deleted => {
                let who = r.get("from").and_then(|x| x.as_str()).unwrap_or("");
                let t: String = r.get("text").and_then(|x| x.as_str()).unwrap_or("").chars().take(80).collect();
                let has_loc = r.get("hasLocation").and_then(|x| x.as_bool()).unwrap_or(false);
                format!("{}: {}", st.names.get(who).map(|s| s.as_str()).unwrap_or(who), if !t.is_empty() { t.as_str() } else if has_loc { "Vị trí" } else { "Tệp đính kèm" })
            }
            _ => String::new(),
        };
        items.push(MsgItem {
            id: m.id.clone().into(),
            text: text.into(),
            time: fmt::clock(m.time).into(),
            mine,
            sender: st.names.get(&m.from).cloned().unwrap_or_else(|| m.from.clone()).into(),
            show_sender: group && !mine && kind != "system" && (new_day || prev_from != m.from),
            reply: reply.into(),
            kind: kind.into(),
            extra: extra.into(),
            img,
            img_state,
            img_err: img_err.into(),
            img_url: img_url.into(),
            img_more: ids.len().saturating_sub(1) as i32,
            media: media.into(),
            media_url: media_url.into(),
            media_label: media_label.into(),
            atts: ModelRc::new(VecModel::from(att_rows)),
            reactions: m.reactions_text().into(),
            edited: m.edited_at.is_some() && !m.deleted,
            day: (if new_day { fmt::day_label(m.time) } else { String::new() }).into(),
            seen: Some(i) == last_mine && others_seen >= m.time,
        });
        prev_time = m.time;
        prev_from = m.from.clone();
    }
    drop(st);
    ui.set_msgs(ModelRc::new(VecModel::from(items)));
    if !scroll {
        return;
    }
    // Layout cập nhật xong rồi mới cuộn xuống đáy được
    let w = ui.as_weak();
    slint::Timer::single_shot(Duration::from_millis(60), move || {
        if let Some(ui) = w.upgrade() {
            ui.invoke_scroll_bottom();
        }
    });
}

// ───────────────────────────── luồng dữ liệu ─────────────────────────────

/// Vào app: lấy hồ sơ của mình, mở danh sách, bật realtime. Mất mạng → thử lại, không văng ra đăng nhập.
fn boot(core: C, w: W) {
    thread::spawn(move || loop {
        match core.api.get("/api/account/me") {
            Ok(me) => {
                let user = me["user"].as_str().unwrap_or("").to_string();
                let display = me["displayName"].as_str().filter(|s| !s.is_empty()).unwrap_or(&user).to_string();
                let email = me["email"].as_str().unwrap_or("").to_string();
                let ini = initial(&display);
                let avatar = me["avatar"].as_str().unwrap_or("").to_string();
                {
                    let mut st = core.st.lock().unwrap();
                    st.me = user.clone();
                    st.me_avatar = avatar.clone();
                }
                ui_do(&w, move |ui| {
                    ui.set_me_name(display.into());
                    ui.set_me_initial(ini.into());
                    ui.set_me_user(user.into());
                    ui.set_me_email(email.into());
                    ui.set_splash_msg("".into());
                    ui.set_tab(0);
                    ui.set_page("main".into());
                });
                ensure_avatars(core.clone(), w.clone(), vec![avatar]);
                refresh_list(core.clone(), w.clone());
                refresh_story_feed(core.clone(), w.clone());
                poll_story_dot(core.clone(), w.clone());
                social::on_boot(core.clone(), w.clone());
                extras::on_boot(core.clone(), w.clone());
                start_sse(core, w);
                return;
            }
            Err(ApiErr::Unauthorized) => return force_login(core, w, ""),
            Err(_) => {
                if core.api.token().is_none() {
                    return;
                }
                ui_do(&w, |ui| ui.set_splash_msg("Đang chờ kết nối mạng…".into()));
                thread::sleep(Duration::from_secs(3));
            }
        }
    });
}

fn force_login(core: C, w: W, msg: &str) {
    core.sse_gen.fetch_add(1, Ordering::SeqCst); // dừng luồng realtime cũ
    core.api.set_token(None);
    let mut s = store::load();
    s.token.clear();
    store::save(&s);
    {
        let mut st = core.st.lock().unwrap();
        let abuf = std::mem::take(&mut st.abuf); // giữ cache ảnh, bỏ mọi thứ còn lại
        *st = State::default();
        st.abuf = abuf;
    }
    me::reset();
    let msg = msg.to_string();
    ui_do(&w, move |ui| {
        ui.set_ep_open(false);
        ui.set_note_open(false);
        ui.set_note_viewers_open(false);
        ui.set_convs(ModelRc::new(VecModel::from(Vec::<ConvItem>::new())));
        ui.set_msgs(ModelRc::new(VecModel::from(Vec::<MsgItem>::new())));
        ui.set_story_feed(ModelRc::new(VecModel::from(Vec::<StoryItem>::new())));
        ui.set_story_viewer_open(false);
        ui.set_story_viewers_open(false);
        ui.set_compose_open(false);
        ui.set_ss_open(false);
        ui.set_story_img(Image::default());
        ui.set_splash_msg("".into());
        ui.set_busy(false);
        ui.set_viewer_open(false);
        ui.set_viewer_img(Image::default());
        dl::viewer_closed();
        ui.set_viewer_dl(-1);
        social::reset_ui(&ui);
        ui.set_login_error(msg.into());
        ui.set_page("login".into());
    });
}

/// Mở 1 đoạn chat — CHỈ gọi trên luồng giao diện (callback hoặc trong `ui_do`).
fn open_conversation(core: &C, ui: &MainWindow, id: String) {
    {
        let mut st = core.st.lock().unwrap();
        st.cur = Some(id);
        st.msgs.clear();
        st.last_seen.clear();
        st.ibuf.clear();
        st.iorder.clear();
        st.ifail.clear();
    }
    ui.set_msgs(ModelRc::new(VecModel::from(Vec::<MsgItem>::new())));
    ui.set_chat_error("".into());
    ui.set_draft("".into());
    chatops::reset(core, ui);
    render_head(core, ui);
    ui.set_page("chat".into());
    let (core, w) = (core.clone(), ui.as_weak());
    thread::spawn(move || load_messages(core, w));
}

fn refresh_list(core: C, w: W) {
    thread::spawn(move || load_list(core, w));
}

/// Tải danh sách đoạn chat ngay trong luồng gọi (không tự tạo luồng mới)
fn load_list(core: C, w: W) {
    match core.api.get("/api/chat/conversations") {
        Ok(j) => {
            let convs: Vec<Conv> = j["conversations"]
                .as_array()
                .map(|a| a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect())
                .unwrap_or_default();
            let urls: Vec<String> = {
                let mut st = core.st.lock().unwrap();
                st.convs = convs;
                st.avatars = str_map(&j["avatars"]);
                st.names = str_map(&j["names"]);
                st.presence = j["presence"]
                    .as_object()
                    .map(|o| o.iter().map(|(k, v)| (k.clone(), v.clone())).collect())
                    .unwrap_or_default();
                let v: Vec<String> = st.convs.iter().map(|c| conv_avatar_url(&st, c)).collect();
                v
            };
            let core2 = core.clone();
            ui_do(&w, move |ui| render_all(&core2, &ui));
            ensure_avatars(core, w, urls);
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(_) => {}
    }
}

/// Gộp nhiều sự kiện dồn dập thành 1 lần tải danh sách
fn refresh_list_soon(core: C, w: W) {
    if core.list_pending.swap(true, Ordering::SeqCst) {
        return;
    }
    thread::spawn(move || {
        thread::sleep(Duration::from_millis(350));
        core.list_pending.store(false, Ordering::SeqCst);
        refresh_list(core, w);
    });
}

fn load_messages(core: C, w: W) {
    let Some(cid) = core.st.lock().unwrap().cur.clone() else { return };
    match core.api.get(&format!("/api/chat/messages?conversationId={}", enc(&cid))) {
        Ok(j) => {
            let mut msgs: Vec<Msg> = j["messages"]
                .as_array()
                .map(|a| a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect())
                .unwrap_or_default();
            msgs.sort_by_key(|m| m.time);
            {
                let mut st = core.st.lock().unwrap();
                if st.cur.as_deref() != Some(cid.as_str()) {
                    return; // người dùng đã sang đoạn khác trong lúc chờ
                }
                st.msgs = msgs;
                st.last_seen = j["lastSeen"]
                    .as_object()
                    .map(|o| o.iter().filter_map(|(k, v)| v.as_i64().map(|t| (k.clone(), t))).collect())
                    .unwrap_or_default();
            }
            let core2 = core.clone();
            ui_do(&w, move |ui| render_msgs(&core2, &ui));
            ensure_chat_images(core.clone(), w.clone());
            mark_seen(core, w, cid);
        }
        Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
        Err(e) => {
            let m = e.text();
            ui_do(&w, move |ui| ui.set_chat_error(m.into()));
        }
    }
}

fn mark_seen(core: C, w: W, cid: String) {
    if core.api.post("/api/chat/seen", &json!({ "conversationId": cid })).is_ok() {
        refresh_list_soon(core, w);
    }
}

/// Tải avatar tuần tự trong 1 luồng (không mở hàng chục kết nối cùng lúc). Chỉ nhận đường dẫn của máy chủ.
fn ensure_avatars(core: C, w: W, urls: Vec<String>) {
    let todo: Vec<String> = {
        let mut st = core.st.lock().unwrap();
        let mut seen = HashSet::new();
        let v: Vec<String> = urls
            .into_iter()
            .filter(|u| u.starts_with('/') && seen.insert(u.clone()))
            .filter(|u| !st.abuf.contains_key(u) && st.inflight.insert(u.clone()))
            .collect();
        v
    };
    if todo.is_empty() {
        return;
    }
    thread::spawn(move || {
        for u in todo {
            let buf = core.api.get_bytes(&u, AVATAR_MAX).ok().and_then(|b| decode(&b, 160));
            {
                let mut st = core.st.lock().unwrap();
                st.inflight.remove(&u);
                if let Some(b) = buf {
                    st.abuf.insert(u, b);
                }
            }
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                render_all(&core2, &ui);
                social::fill_avatars(&core2, &ui); // bảng tin / bạn bè / bình luận / hồ sơ: chỉ gắn avatar vào đúng hàng, không dựng lại danh sách
            });
        }
    });
}

/// Tải nền ảnh của các tin gần nhất (từng ảnh một, ảnh mới nhất trước). Xong ảnh nào cập nhật đúng hàng đó —
/// không dựng lại cả danh sách, không cuộn.
fn ensure_chat_images(core: C, w: W) {
    let todo: Vec<String> = {
        let mut st = core.st.lock().unwrap();
        let urls: Vec<String> = st
            .msgs
            .iter()
            .rev()
            .filter(|m| !m.deleted)
            .filter_map(|m| m.image_ids().into_iter().next())
            .take(IMG_AUTOLOAD)
            .map(|id| thumb_url(&id))
            .collect();
        urls.into_iter()
            .filter(|u| !st.ibuf.contains_key(u) && !st.ifail.contains_key(u) && st.inflight.insert(u.clone()))
            .collect()
    };
    if todo.is_empty() {
        return;
    }
    thread::spawn(move || {
        for u in todo {
            let res = fetch_decode(&core, &tile_path(&u), THUMB_MAX_BYTES, THUMB_PX);
            {
                let mut st = core.st.lock().unwrap();
                st.inflight.remove(&u);
                match &res {
                    Ok(b) => cache_image(&mut st, u.clone(), b.clone()),
                    Err(e) => {
                        st.ifail.insert(u.clone(), e.tile_note());
                    }
                }
            }
            ui_do(&w, move |ui| match res {
                Ok(b) => apply_image(&ui, &u, b),
                Err(e) => apply_image_err(&ui, &u, &e.tile_note()),
            });
        }
    });
}

/// Tải + giải mã một ảnh (không báo tiến độ, không huỷ) — dùng cho ảnh xem trước trong bong bóng
fn fetch_decode(core: &C, path: &str, max_bytes: u64, side: u32) -> Result<SharedPixelBuffer<Rgba8Pixel>, ImgErr> {
    let blob = core.api.get_blob(path, max_bytes, &mut |_, _| true)?;
    imgload::decode_blob(&blob, side)
}

/// Gắn ảnh vừa tải vào đúng các hàng đang chờ ảnh đó
fn apply_image(ui: &MainWindow, url: &str, b: SharedPixelBuffer<Rgba8Pixel>) {
    use slint::Model;
    let model = ui.get_msgs();
    for i in 0..model.row_count() {
        if let Some(mut row) = model.row_data(i) {
            if row.img_url.as_str() == url && row.img_state != 2 {
                row.img = Image::from_rgba8(b.clone());
                row.img_state = 2;
                model.set_row_data(i, row);
            }
        }
    }
}

fn apply_image_err(ui: &MainWindow, url: &str, reason: &str) {
    use slint::Model;
    let model = ui.get_msgs();
    for i in 0..model.row_count() {
        if let Some(mut row) = model.row_data(i) {
            if row.img_url.as_str() == url && row.img_state != 2 {
                row.img_state = if reason.is_empty() { 3 } else { 4 };
                row.img_err = reason.into();
                model.set_row_data(i, row);
            }
        }
    }
}

fn progress_text(got: u64, total: Option<u64>) -> String {
    match total {
        Some(t) if t > 0 => format!("Đang tải ảnh… {}% ({} / {})", got * 100 / t, fmt::bytes(got), fmt::bytes(t)),
        _ => format!("Đang tải ảnh… {}", fmt::bytes(got)),
    }
}

/// Xem ảnh lớn: ưu tiên ảnh GỐC (tới 1 GB, tải xuống đĩa chứ không nhét RAM, có % tiến độ, đóng khung là huỷ ngay);
/// ảnh gốc không mở được thì rơi về bản thu nhỏ của máy chủ; cả hai đều hỏng thì hiện LÝ DO cụ thể.
/// Giải mã tối đa 1600 px, đóng khung là trả RAM.
fn open_viewer(core: C, w: W, url: String) {
    let gen = core.viewer_gen.fetch_add(1, Ordering::SeqCst) + 1;
    // v44: nút Tải trong khung xem — chỉ hiện với ảnh của 1 tin chat còn tải được (-1 = ẩn)
    let dl_state = dl::viewer_opened(&core, &url);
    ui_do(&w, move |ui| {
        ui.set_viewer_img(Image::default());
        ui.set_viewer_error("".into());
        ui.set_viewer_note("".into());
        ui.set_viewer_status("Đang tải ảnh…".into());
        ui.set_viewer_loading(true);
        ui.set_viewer_dl(dl_state);
        ui.set_viewer_open(true);
    });
    thread::spawn(move || {
        let res = load_full(&core, &w, &url, gen);
        if let Err(ImgErr::Auth) = &res {
            if core.viewer_gen.load(Ordering::SeqCst) == gen {
                force_login(core, w, "Phiên đăng nhập đã hết hạn");
            }
            return;
        }
        let core2 = core.clone();
        ui_do(&w, move |ui| {
            // người dùng đã đóng / mở ảnh khác trong lúc chờ → bỏ kết quả cũ
            if core2.viewer_gen.load(Ordering::SeqCst) != gen || !ui.get_viewer_open() {
                return;
            }
            match res {
                Ok((b, note)) => {
                    ui.set_viewer_img(Image::from_rgba8(b));
                    ui.set_viewer_note(note.into());
                }
                Err(ImgErr::Cancelled) => {}
                Err(e) => ui.set_viewer_error(e.reason().into()),
            }
            ui.set_viewer_loading(false);
        });
    });
}

fn load_full(core: &C, w: &W, thumb: &str, gen: u64) -> Result<(SharedPixelBuffer<Rgba8Pixel>, String), ImgErr> {
    let alive = || core.viewer_gen.load(Ordering::SeqCst) == gen;
    let try_path = |path: &str| -> Result<SharedPixelBuffer<Rgba8Pixel>, ImgErr> {
        let mut last = Instant::now();
        let mut hook = |got: u64, total: Option<u64>| -> bool {
            if last.elapsed() >= Duration::from_millis(200) {
                last = Instant::now();
                let txt = progress_text(got, total);
                ui_do(w, move |ui| ui.set_viewer_status(txt.into()));
            }
            alive()
        };
        let blob = core.api.get_blob(path, MAX_BYTES, &mut hook)?;
        if !alive() {
            return Err(ImgErr::Cancelled);
        }
        ui_do(w, |ui| ui.set_viewer_status("Đang giải mã ảnh…".into()));
        imgload::decode_blob(&blob, VIEW_PX)
    };

    let id = thumb.strip_prefix(THUMB_PREFIX).unwrap_or("");
    if id.is_empty() {
        return try_path(thumb).map(|b| (b, String::new()));
    }
    // Xin máy chủ bản 4096 px (JPEG, đã xoay đúng chiều, HEIC/AVIF/TIFF đã chuyển). Hết RAM / quá nhiều điểm ảnh → xuống 2048 px.
    // Máy chủ chưa cài sharp: trả ảnh gốc → vẫn giải mã được nếu ≤ 80 MP, quá thì báo lý do + cách khắc phục.
    let mut last: Option<ImgErr> = None;
    for (n, w) in VIEW_STEPS.iter().enumerate() {
        match try_path(&view_path(thumb, *w)) {
            Ok(b) => {
                let note = if n == 0 {
                    String::new()
                } else {
                    format!("Đang hiện bản {} px (ảnh lớn hơn khả năng giải mã của máy)", w)
                };
                return Ok((b, note));
            }
            Err(ImgErr::NoMemory) | Err(ImgErr::TooManyPixels(..)) if n + 1 < VIEW_STEPS.len() => {
                last = Some(ImgErr::NoMemory);
                continue;
            }
            Err(e) => return Err(e),
        }
    }
    Err(last.unwrap_or(ImgErr::Corrupt))
}

// ───────────────────────────── realtime (SSE qua HTTPS) ─────────────────────────────

fn start_sse(core: C, w: W) {
    let gen = core.sse_gen.fetch_add(1, Ordering::SeqCst) + 1;
    presence::start_ticker(core.clone(), gen); // v38: nhắc "đang dùng" mỗi 25 giây
    thread::spawn(move || {
        let mut backoff = 1u64;
        while core.sse_gen.load(Ordering::SeqCst) == gen {
            match core.api.open_stream(&format!("/api/chat/stream?tab={}", core.tab)) {
                Ok(reader) => {
                    backoff = 1;
                    ui_do(&w, |ui| ui.set_offline(false));
                    presence::on_sse_open(&core); // v38: luồng vừa mở → báo trạng thái ngay
                    for line in BufReader::new(reader).lines() {
                        if core.sse_gen.load(Ordering::SeqCst) != gen {
                            return;
                        }
                        let Ok(line) = line else { break };
                        if let Some(data) = line.strip_prefix("data:") {
                            if let Ok(ev) = serde_json::from_str::<Value>(data.trim()) {
                                on_event(&core, &w, &ev);
                            }
                        }
                    }
                }
                Err(ApiErr::Unauthorized) => return force_login(core, w, "Phiên đăng nhập đã hết hạn"),
                Err(_) => {}
            }
            if core.sse_gen.load(Ordering::SeqCst) != gen {
                return;
            }
            ui_do(&w, |ui| ui.set_offline(true));
            thread::sleep(Duration::from_secs(backoff));
            backoff = (backoff * 2).min(15);
        }
    });
}

fn on_event(core: &C, w: &W, ev: &Value) {
    if extras::on_event(core, w, ev) {
        return;
    }
    let kind = ev["type"].as_str().unwrap_or("");
    match kind {
        "message" => {
            let Ok(m) = serde_json::from_value::<Msg>(ev["message"].clone()) else { return };
            let (is_cur, from_other) = {
                let mut st = core.st.lock().unwrap();
                let cur = st.cur.as_deref() == Some(m.conversation_id.as_str());
                let other = m.from != st.me;
                if cur {
                    merge_msg(&mut st, m.clone());
                }
                (cur, other)
            };
            if is_cur {
                let core2 = core.clone();
                ui_do(w, move |ui| render_msgs(&core2, &ui));
                ensure_chat_images(core.clone(), w.clone());
                if from_other {
                    let (c, w2, cid) = (core.clone(), w.clone(), m.conversation_id.clone());
                    thread::spawn(move || mark_seen(c, w2, cid));
                }
            }
            if !is_cur && from_other {
                extras::notify_message(core, &m);
            }
            refresh_list_soon(core.clone(), w.clone());
        }
        "seen" => {
            let cid = ev["conversationId"].as_str().unwrap_or("");
            let user = ev["user"].as_str().unwrap_or("").to_string();
            let time = ev["time"].as_i64().unwrap_or(0);
            let is_cur = {
                let mut st = core.st.lock().unwrap();
                let cur = st.cur.as_deref() == Some(cid);
                if cur && !user.is_empty() {
                    st.last_seen.insert(user, time);
                }
                cur
            };
            if is_cur {
                let core2 = core.clone();
                ui_do(w, move |ui| render_msgs(&core2, &ui));
            }
        }
        "conversation_removed" => {
            let cid = ev["conversationId"].as_str().or_else(|| ev["id"].as_str()).unwrap_or("");
            let was_cur = {
                let mut st = core.st.lock().unwrap();
                let cur = st.cur.as_deref() == Some(cid);
                if cur {
                    st.cur = None;
                }
                cur
            };
            if was_cur {
                ui_do(w, |ui| {
                    ui.set_gi_open(false); // bị xoá khỏi nhóm / nhóm bị giải tán khi đang xem Thông tin nhóm
                    ui.set_page("main".into());
                });
            }
            refresh_list_soon(core.clone(), w.clone());
        }
        "message_update" | "message_reaction" => {
            if core.st.lock().unwrap().cur.is_some() {
                let (c, w2) = (core.clone(), w.clone());
                thread::spawn(move || load_messages(c, w2));
            }
            refresh_list_soon(core.clone(), w.clone());
        }
        "conversation_new" | "conversation_update" | "pet_update" | "official" | "dm" | "group" | "ai" => {
            refresh_list_soon(core.clone(), w.clone());
        }
        "typing" => chatops::on_typing_event(core, w, ev, true),
        "stop_typing" => chatops::on_typing_event(core, w, ev, false),
        "feed" => social::on_feed_event(core, w, ev),
        "friend_request" | "friend_accept" | "friend_removed" => social::refresh_friends_soon(core.clone(), w.clone()),
        _ => {} // presence, ai_models… — chưa dùng
    }
}

// ───────────────────────────── Story (/api/story/*) ─────────────────────────────
// Máy chủ KHÔNG đẩy SSE riêng cho story mới — chỉ có `/api/story/dot` (nhẹ, định kỳ).
// Nên: tải lại cả rail lúc boot/pull-to-reload, rồi dò "dot" mỗi 25s, có tin mới mới tải lại feed đầy đủ.
// Story KHÔNG có `?w=` thu nhỏ như ảnh chat (xem story.js của máy chủ) → tải thẳng `image`, không qua `tile_path`.
// Video: README của app đã nói thẳng — app CHƯA phát được video ở bất kỳ đâu (kể cả trong chat). Story video vì vậy
// chỉ hiện nhãn, auto-advance sau ít giây — khớp với mức "video/tệp trong chat hiện nhãn, chưa phát được" đã ghi.

const STORY_SLIDE_MS: u64 = 5000;
// video story: giữ lâu để kịp bấm "Phát video" (phát xong ở màn riêng; chạm trái/phải vẫn qua tin ngay)
const STORY_VIDEO_LABEL_MS: u64 = 90_000;
/// Story là nội dung người dùng tự đăng (không có bản thu nhỏ máy chủ) — trần rộng hơn avatar nhưng không tới mức ảnh chat gốc (1 GB)
const STORY_MAX_BYTES: u64 = 120 * 1024 * 1024;
const STORY_VIEW_PX: u32 = 2048;
const STORY_DOT_POLL_SECS: u64 = 25;

fn story_name(st: &State, user: &str) -> String {
    st.names.get(user).or_else(|| st.display.get(user)).cloned().filter(|s| !s.is_empty()).unwrap_or_else(|| user.to_string())
}

fn render_story_feed(core: &C, ui: &MainWindow) {
    let st = core.st.lock().unwrap();
    let items: Vec<StoryItem> = st
        .story_feed
        .iter()
        .map(|p| {
            let name = story_name(&st, &p.user);
            let (avatar, has_avatar) = img(&st, &p.avatar);
            let is_me = p.user == st.me;
            StoryItem {
                user: p.user.clone().into(),
                avatar,
                has_avatar,
                initial: initial(&name).into(),
                name: name.into(),
                is_me,
                has_unseen: !p.all_seen,
                muted: p.muted,
            }
        })
        .collect();
    ui.set_story_feed(ModelRc::new(VecModel::from(items)));
}

fn refresh_story_feed(core: C, w: W) {
    thread::spawn(move || match core.api.get("/api/story/feed") {
        Ok(j) => {
            let feed: Vec<model::StoryFeedPerson> = j["feed"]
                .as_array()
                .map(|a| a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect())
                .unwrap_or_default();
            let urls: Vec<String> = {
                let mut st = core.st.lock().unwrap();
                st.story_feed = feed;
                st.story_feed.iter().map(|p| p.avatar.clone()).filter(|a| !a.is_empty()).collect()
            };
            let core2 = core.clone();
            ui_do(&w, move |ui| render_story_feed(&core2, &ui));
            ensure_avatars(core, w, urls);
        }
        Err(ApiErr::Unauthorized) => {} // phiên hết hạn đã được refresh_list/SSE xử lý đăng xuất
        Err(_) => {}
    });
}

/// Dò "có tin mới" — endpoint máy chủ ghi rõ là nhẹ, gọi định kỳ được. Tự dừng khi đăng xuất (hết token).
fn poll_story_dot(core: C, w: W) {
    thread::spawn(move || loop {
        thread::sleep(Duration::from_secs(STORY_DOT_POLL_SECS));
        if core.api.token().is_none() {
            return;
        }
        match core.api.get("/api/story/dot") {
            Ok(j) if j["dot"].as_bool() == Some(true) => refresh_story_feed(core.clone(), w.clone()),
            Err(ApiErr::Unauthorized) => return,
            _ => {}
        }
    });
}

fn open_story(core: C, w: W, user: String) {
    let gen = core.story_gen.fetch_add(1, Ordering::SeqCst) + 1;
    let (owner_name, avatar_url, is_own, muted, count) = {
        let st = core.st.lock().unwrap();
        let p = st.story_feed.iter().find(|p| p.user == user);
        (
            story_name(&st, &user),
            p.map(|p| p.avatar.clone()).unwrap_or_default(),
            user == st.me,
            p.map(|p| p.muted).unwrap_or(false),
            p.map(|p| p.stories.len()).unwrap_or(0),
        )
    };
    if is_own && count == 0 {
        // chưa có tin nào → chạm "Tin của bạn" = đăng tin mới
        story_add(core, w);
        return;
    }
    let owner_buf = {
        let st = core.st.lock().unwrap();
        img_buf(&st, &avatar_url)
    };
    {
        let mut st = core.st.lock().unwrap();
        st.story_open_user = Some(user.clone());
        st.story_index = 0;
    }
    let owner_initial = initial(&owner_name);
    ui_do(&w, move |ui| {
        let (owner_img, owner_has) = buf_img(owner_buf);
        ui.set_story_owner_name(owner_name.into());
        ui.set_story_owner_avatar(owner_img);
        ui.set_story_owner_has_avatar(owner_has);
        ui.set_story_owner_initial(owner_initial.into());
        ui.set_story_is_own(is_own);
        ui.set_story_muted(muted);
        ui.set_story_count(count as i32);
        ui.set_story_viewers_open(false);
        ui.set_story_viewer_open(true);
    });
    if count == 0 {
        return;
    }
    load_story_slide(core, w, gen, user, 0);
}

fn close_story(core: C, w: W) {
    core.story_gen.fetch_add(1, Ordering::SeqCst); // huỷ auto-advance / tải ảnh dở
    core.st.lock().unwrap().story_open_user = None;
    ui_do(&w, |ui| {
        ui.set_story_viewer_open(false);
        ui.set_story_viewers_open(false);
        ui.set_story_img(Image::default());
    });
}

/// Chuyển slide trong đúng bộ story của 1 người. `dir`: +1 kế tiếp, -1 trước đó.
/// Hết slide cuối (hoặc lùi trước slide đầu) → đóng khung xem (chưa tự chuyển sang người kế tiếp trong rail — làm ở bản sau).
fn story_step(core: C, w: W, gen: u64, user: String, dir: i32) {
    if core.story_gen.load(Ordering::SeqCst) != gen {
        return;
    }
    let (idx, count) = {
        let st = core.st.lock().unwrap();
        let count = st.story_feed.iter().find(|p| p.user == user).map(|p| p.stories.len()).unwrap_or(0);
        (st.story_index as i32, count as i32)
    };
    let next = idx + dir;
    if next < 0 {
        return; // đã ở slide đầu, chạm trái không làm gì
    }
    if next >= count {
        if dir > 0 {
            // hết tin của người này → sang người kế tiếp có tin (bỏ qua người đã tắt tin — họ nằm cuối rail)
            let nxt = {
                let st = core.st.lock().unwrap();
                st.story_feed.iter().position(|p| p.user == user).and_then(|i| {
                    st.story_feed[i + 1..].iter().find(|p| !p.muted && !p.stories.is_empty()).map(|p| p.user.clone())
                })
            };
            if let Some(u) = nxt {
                open_story(core, w, u);
                return;
            }
        }
        close_story(core, w);
        return;
    }
    load_story_slide(core, w, gen, user, next as usize);
}

fn schedule_story_advance(core: C, w: W, gen: u64, user: String, idx: usize, ms: u64) {
    thread::spawn(move || {
        thread::sleep(Duration::from_millis(ms));
        if core.story_gen.load(Ordering::SeqCst) != gen {
            return;
        }
        // chỉ tự chuyển nếu người dùng chưa tự vuốt sang slide khác trong lúc chờ
        let still = core.st.lock().unwrap().story_index == idx;
        if still {
            story_step(core, w, gen, user, 1);
        }
    });
}

fn load_story_slide(core: C, w: W, gen: u64, user: String, idx: usize) {
    let story = {
        let st = core.st.lock().unwrap();
        st.story_feed.iter().find(|p| p.user == user).and_then(|p| p.stories.get(idx).cloned())
    };
    let Some(s) = story else { return };
    core.st.lock().unwrap().story_index = idx;

    let is_video = s.kind == "video";
    let caption = s.caption.clone();
    let time = fmt::ago(s.created_at);
    let my_reaction = s.my_reaction.clone().unwrap_or_default();
    let aud_label = match s.audience.as_ref().and_then(|a| a["mode"].as_str()) {
        Some("all") => "Mọi người",
        Some("custom") => "Tuỳ chọn",
        _ => "Bạn bè",
    };
    ui_do(&w, move |ui| {
        ui.set_story_audience_label(aud_label.into());
        ui.set_story_index(idx as i32);
        ui.set_story_img(Image::default());
        ui.set_story_has_img(false);
        ui.set_story_loading(!is_video);
        ui.set_story_is_video(is_video);
        ui.set_story_caption(caption.into());
        ui.set_story_time(time.into());
        ui.set_story_my_reaction(my_reaction.into());
    });

    // Đánh dấu đã xem — không chặn hiển thị, cứ bắn đi song song
    {
        let core2 = core.clone();
        let sid = s.id.clone();
        thread::spawn(move || {
            let _ = core2.api.post("/api/story/seen", &json!({ "storyId": sid }));
        });
    }

    if is_video {
        let path = s.image.clone();
        ui_do(&w, move |ui| ui.global::<crate::slintui::Media>().set_story_video(path.into()));
        schedule_story_advance(core, w, gen, user, idx, STORY_VIDEO_LABEL_MS);
        return;
    }
    let path = s.image.clone();
    let (core2, w2, user2) = (core.clone(), w.clone(), user.clone());
    thread::spawn(move || {
        let res = fetch_decode(&core2, &path, STORY_MAX_BYTES, STORY_VIEW_PX);
        if core2.story_gen.load(Ordering::SeqCst) != gen {
            return; // người dùng đã đóng/chuyển slide trong lúc tải
        }
        match res {
            Ok(b) => ui_do(&w2, move |ui| {
                if ui.get_story_index() == idx as i32 {
                    ui.set_story_img(Image::from_rgba8(b));
                    ui.set_story_has_img(true);
                    ui.set_story_loading(false);
                }
            }),
            Err(_) => ui_do(&w2, move |ui| {
                if ui.get_story_index() == idx as i32 {
                    ui.set_story_loading(false);
                }
            }),
        }
        schedule_story_advance(core2, w2, gen, user2, idx, STORY_SLIDE_MS);
    });
}

fn load_story_viewers(core: C, w: W) {
    let sid = {
        let st = core.st.lock().unwrap();
        st.story_open_user.clone().and_then(|u| {
            st.story_feed
                .iter()
                .find(|p| p.user == u)
                .and_then(|p| p.stories.get(st.story_index))
                .map(|s| s.id.clone())
        })
    };
    let Some(sid) = sid else { return };
    thread::spawn(move || {
        let Ok(j) = core.api.get(&format!("/api/story/viewers?id={}", enc(&sid))) else { return };
        let rows: Vec<model::StoryViewerRow> = j["viewers"]
            .as_array()
            .map(|a| a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect())
            .unwrap_or_default();
        let urls: Vec<String> = rows.iter().map(|r| r.avatar.clone()).filter(|a| !a.is_empty()).collect();
        let raw: Vec<(Option<SharedPixelBuffer<Rgba8Pixel>>, String, String, String, String)> = {
            let st = core.st.lock().unwrap();
            rows.iter()
                .map(|r| {
                    let name = story_name(&st, &r.user);
                    (
                        img_buf(&st, &r.avatar),
                        initial(&name),
                        name,
                        fmt::ago(r.seen_at),
                        r.reaction.clone().unwrap_or_default(),
                    )
                })
                .collect()
        };
        ui_do(&w, move |ui| {
            let items: Vec<StoryViewerPerson> = raw
                .into_iter()
                .map(|(b, ini, name, time, reaction)| {
                    let (avatar, has_avatar) = buf_img(b);
                    StoryViewerPerson {
                        avatar,
                        has_avatar,
                        initial: ini.into(),
                        name: name.into(),
                        time: time.into(),
                        reaction: reaction.into(),
                    }
                })
                .collect();
            ui.set_story_viewers(ModelRc::new(VecModel::from(items)));
            ui.set_story_viewers_open(true);
        });
        ensure_avatars(core, w, urls);
    });
}


// ───────────────────────────── Story: đăng mới / quản lý / cài đặt ─────────────────────────────
// Đăng story = `POST /api/story/create`, body nhị phân dạng khung: [4 byte độ dài meta, big-endian][meta JSON {caption,audience}][byte media]
// (xem Server/Story/story.js). App gửi tệp GỐC; từ server v49.90 máy chủ tự xoay + thu nhỏ ≤ 1080 px + nén JPEG (HEIC/AVIF/TIFF → JPEG);
// quá giới hạn (GIF 8 MB, video 20 MB…) thì máy chủ trả thông điệp và app hiện nguyên văn.

fn show_compose_error(w: &W, msg: String) {
    ui_do(w, move |ui| {
        ui.set_compose_img(Image::default());
        ui.set_compose_has_img(false);
        ui.set_compose_is_video(false);
        ui.set_compose_label("".into());
        ui.set_compose_busy(false);
        ui.set_compose_progress("".into());
        ui.set_compose_error(msg.into());
        ui.set_compose_open(true);
    });
}

fn story_add(core: C, w: W) {
    close_story(core.clone(), w.clone()); // đang xem tin (bấm "Thêm tin" trong menu ⋯) thì đóng khung xem trước
    let (core2, w2) = (core.clone(), w.clone());
    picker::pick(picker::Kind::Media, false, move |res| {
        let list = match res {
            Ok(l) => l,
            Err(e) => return show_compose_error(&w2, e),
        };
        let Some(p) = list.into_iter().next() else { return }; // người dùng huỷ chọn
        match media::prepare_media(&p.path) {
            Ok(prep) => {
                let label = format!("{} · {}", p.name, fmt::bytes(prep.len));
                let is_video = prep.kind == "video";
                let preview = prep.preview.clone();
                {
                    let mut st = core2.st.lock().unwrap();
                    if let Some(old) = st.compose.replace(prep) {
                        picker::discard(&old.path);
                    }
                }
                ui_do(&w2, move |ui| {
                    match preview {
                        Some(b) => {
                            ui.set_compose_img(Image::from_rgba8(b));
                            ui.set_compose_has_img(true);
                        }
                        None => {
                            ui.set_compose_img(Image::default());
                            ui.set_compose_has_img(false);
                        }
                    }
                    ui.set_compose_is_video(is_video);
                    ui.set_compose_label(label.into());
                    ui.set_compose_caption("".into());
                    ui.set_compose_audience(0);
                    ui.set_compose_busy(false);
                    ui.set_compose_error("".into());
                    ui.set_compose_progress("".into());
                    ui.set_compose_open(true);
                });
            }
            Err(msg) => {
                picker::discard(&p.path);
                show_compose_error(&w2, msg);
            }
        }
    });
}

fn compose_cancel(core: C, w: W) {
    if let Some(old) = core.st.lock().unwrap().compose.take() {
        picker::discard(&old.path);
    }
    ui_do(&w, |ui| {
        ui.set_compose_open(false);
        ui.set_compose_img(Image::default());
    });
}

fn compose_post(core: C, w: W, caption: String, audience: i32) {
    let Some(prep) = core.st.lock().unwrap().compose.clone() else {
        ui_do(&w, |ui| ui.set_compose_error("Chưa chọn ảnh/video".into()));
        return;
    };
    ui_do(&w, |ui| {
        ui.set_compose_busy(true);
        ui.set_compose_error("".into());
        ui.set_compose_progress("Đang tải lên… 0%".into());
    });
    thread::spawn(move || {
        let meta = json!({
            "caption": caption.trim().chars().take(200).collect::<String>(),
            "audience": { "mode": if audience == 1 { "all" } else { "friends" }, "users": [] }
        });
        let meta_b = serde_json::to_vec(&meta).unwrap_or_default();
        let mut head = (meta_b.len() as u32).to_be_bytes().to_vec();
        head.extend_from_slice(&meta_b);
        let total = head.len() as u64 + prep.len;
        let body: Box<dyn Read> = match std::fs::File::open(&prep.path) {
            Ok(f) => Box::new(Cursor::new(head).chain(f)),
            Err(_) => {
                ui_do(&w, |ui| {
                    ui.set_compose_busy(false);
                    ui.set_compose_progress("".into());
                    ui.set_compose_error("Không đọc được tệp đã chọn".into());
                });
                return;
            }
        };
        let mut last = Instant::now();
        let w2 = w.clone();
        let mut hook = |sent: u64| -> bool {
            if last.elapsed() >= Duration::from_millis(250) {
                last = Instant::now();
                let t = format!("Đang tải lên… {}% ({} / {})", sent * 100 / total.max(1), fmt::bytes(sent), fmt::bytes(total));
                ui_do(&w2, move |ui| ui.set_compose_progress(t.into()));
            }
            true
        };
        match core.api.upload("/api/story/create", "application/octet-stream", total, body, &mut hook) {
            Ok(_) => {
                if let Some(old) = core.st.lock().unwrap().compose.take() {
                    picker::discard(&old.path);
                }
                ui_do(&w, |ui| {
                    ui.set_compose_open(false);
                    ui.set_compose_img(Image::default());
                    ui.set_compose_busy(false);
                    ui.set_compose_progress("".into());
                });
                refresh_story_feed(core, w);
            }
            Err(ApiErr::Unauthorized) => force_login(core, w, "Phiên đăng nhập đã hết hạn"),
            Err(e) => {
                let m = e.text();
                ui_do(&w, move |ui| {
                    ui.set_compose_busy(false);
                    ui.set_compose_progress("".into());
                    ui.set_compose_error(m.into());
                });
            }
        }
    });
}

/// id story + quyền xem hiện tại của story ĐANG XEM (chỉ tin của mình có quyền xem)
fn current_story_id(core: &C) -> Option<String> {
    let st = core.st.lock().unwrap();
    st.story_open_user.clone().and_then(|u| {
        st.story_feed.iter().find(|p| p.user == u).and_then(|p| p.stories.get(st.story_index)).map(|s| s.id.clone())
    })
}

fn story_delete(core: C, w: W) {
    let Some(sid) = current_story_id(&core) else { return };
    close_story(core.clone(), w.clone());
    thread::spawn(move || {
        let _ = core.api.delete(&format!("/api/story/{}", enc(&sid)));
        refresh_story_feed(core, w);
    });
}

fn story_cycle_audience(core: C, w: W) {
    let target = {
        let st = core.st.lock().unwrap();
        st.story_open_user.clone().and_then(|u| {
            st.story_feed.iter().find(|p| p.user == u).and_then(|p| p.stories.get(st.story_index)).map(|s| {
                (s.id.clone(), s.audience.as_ref().and_then(|a| a["mode"].as_str()).unwrap_or("friends").to_string())
            })
        })
    };
    let Some((sid, mode)) = target else { return };
    let next = if mode == "friends" { "all" } else { "friends" }; // "Tuỳ chọn" cũng quay về Bạn bè (chọn từng người cần màn Bạn bè)
    {
        let mut guard = core.st.lock().unwrap();
        let st = &mut *guard;
        let idx = st.story_index;
        if let Some(u) = st.story_open_user.clone() {
            if let Some(s) = st.story_feed.iter_mut().find(|p| p.user == u).and_then(|p| p.stories.get_mut(idx)) {
                s.audience = Some(json!({ "mode": next, "users": [] }));
            }
        }
    }
    let label = if next == "all" { "Mọi người" } else { "Bạn bè" };
    ui_do(&w, move |ui| ui.set_story_audience_label(label.into()));
    thread::spawn(move || {
        if core.api.post("/api/story/audience", &json!({ "id": sid, "audience": { "mode": next, "users": [] } })).is_err() {
            refresh_story_feed(core, w); // lỗi → đồng bộ lại theo máy chủ
        }
    });
}

fn open_story_settings(core: C, w: W) {
    close_story(core.clone(), w.clone());
    ui_do(&w, |ui| {
        ui.set_ss_busy(true);
        ui.set_ss_open(true);
    });
    thread::spawn(move || {
        if let Ok(j) = core.api.get("/api/story/settings") {
            let a = match j["settings"]["audience"]["mode"].as_str().unwrap_or("friends") {
                "all" => 1,
                "custom" => 2,
                _ => 0,
            };
            let dot = j["settings"]["dot"].as_bool().unwrap_or(true);
            ui_do(&w, move |ui| {
                ui.set_ss_audience(a);
                ui.set_ss_dot(dot);
            });
        }
        load_muted(core, w);
    });
}

/// "Tin bạn đã tắt" (`GET /api/story/muted`) — chạy trong luồng nền của người gọi
fn load_muted(core: C, w: W) {
    let rows: Vec<(String, String)> = match core.api.get("/api/story/muted") {
        Ok(j) => j["users"]
            .as_array()
            .map(|a| {
                a.iter()
                    .map(|u| (u["user"].as_str().unwrap_or("").to_string(), u["avatar"].as_str().unwrap_or("").to_string()))
                    .collect()
            })
            .unwrap_or_default(),
        Err(_) => Vec::new(),
    };
    let urls: Vec<String> = rows.iter().map(|r| r.1.clone()).filter(|a| !a.is_empty()).collect();
    let raw: Vec<(String, Option<SharedPixelBuffer<Rgba8Pixel>>, String, String)> = {
        let st = core.st.lock().unwrap();
        rows.iter()
            .map(|(u, a)| {
                let name = story_name(&st, u);
                (u.clone(), img_buf(&st, a), initial(&name), name)
            })
            .collect()
    };
    ui_do(&w, move |ui| {
        let items: Vec<StoryMutedItem> = raw
            .into_iter()
            .map(|(u, b, ini, name)| {
                let (avatar, has_avatar) = buf_img(b);
                StoryMutedItem { user: u.into(), avatar, has_avatar, initial: ini.into(), name: name.into() }
            })
            .collect();
        ui.set_ss_muted(ModelRc::new(VecModel::from(items)));
        ui.set_ss_busy(false);
    });
    ensure_avatars(core, w, urls);
}

// ───────────────────────────── Đính kèm tệp trong chat ─────────────────────────────
// Mỗi tệp: `POST /api/chat/upload-raw?k=img|video|file&name=&mime=` (byte thô → {id}); xong tất cả: 1 `POST /api/chat/send`
// với `attachments:[{k,id}]` (khay hỗn hợp của máy chủ — xem Server/Chat/chat.js). Cloudflare Free từ chối request > 100 MB nên
// tệp ≤ 90 MB gửi 1 request; LỚN HƠN (tới 1 GB) đi đường chia khối `upload-part` + `upload-finish` (xem `app/chunk.rs`).

fn attach(core: C, w: W) {
    let Some(cid) = core.st.lock().unwrap().cur.clone() else { return };
    if core.attach_busy.swap(true, Ordering::SeqCst) {
        return;
    }
    core.attach_cancel.store(false, Ordering::SeqCst);
    ui_do(&w, |ui| ui.set_chat_error("".into()));
    let (core2, w2) = (core.clone(), w.clone());
    picker::pick(picker::Kind::Any, true, move |res| match res {
        Ok(list) if !list.is_empty() => send_attachments(core2, w2, cid, list),
        Ok(_) => core2.attach_busy.store(false, Ordering::SeqCst), // huỷ chọn
        Err(e) => {
            core2.attach_busy.store(false, Ordering::SeqCst);
            ui_do(&w2, move |ui| ui.set_chat_error(e.into()));
        }
    });
}

fn apply_send_result(core: &C, w: &W, cid: &str, j: &Value) {
    let list: Vec<Msg> = match j.get("messages").and_then(|m| m.as_array()) {
        Some(a) => a.iter().filter_map(|v| serde_json::from_value(v.clone()).ok()).collect(),
        None => serde_json::from_value::<Msg>(j["message"].clone()).ok().into_iter().collect(),
    };
    let show = {
        let mut st = core.st.lock().unwrap();
        let same = st.cur.as_deref() == Some(cid);
        if same {
            for m in list {
                merge_msg(&mut st, m);
            }
        }
        same
    };
    if show {
        let core2 = core.clone();
        ui_do(w, move |ui| render_msgs(&core2, &ui));
        ensure_chat_images(core.clone(), w.clone());
    }
    refresh_list_soon(core.clone(), w.clone());
}

fn send_attachments(core: C, w: W, cid: String, list: Vec<picker::Picked>) {
    let n = list.len();
    let mut atts: Vec<Value> = Vec::new();
    let mut errs: Vec<String> = Vec::new();
    let mut expired = false;
    for (i, p) in list.iter().enumerate() {
        let len = std::fs::metadata(&p.path).map(|m| m.len()).unwrap_or(0);
        if len == 0 {
            errs.push(format!("{}: tệp rỗng hoặc không đọc được", p.name));
            continue;
        }
        if let Err(m) = chunkup::check_len(len) {
            errs.push(format!("{} ({}): {}", p.name, fmt::bytes(len), m));
            continue;
        }
        let Ok(file) = std::fs::File::open(&p.path) else {
            errs.push(format!("{}: không đọc được tệp", p.name));
            continue;
        };
        let (k, mime) = media::chat_kind(&p.path, &p.name);
        if len > chunkup::SINGLE_MAX {
            // tệp lớn: chia khối, tiếp tục được khi rớt mạng, có nút Huỷ
            drop(file);
            let w2 = w.clone();
            let mut prog = |ph: chunk::Phase| {
                let t = match ph {
                    chunk::Phase::Sending(sent, tot) => format!("Đang gửi {}/{} · {}% ({} / {})", i + 1, n, sent * 100 / tot.max(1), fmt::bytes(sent), fmt::bytes(tot)),
                    chunk::Phase::Merging => format!("Máy chủ đang ghép tệp {}/{}…", i + 1, n),
                };
                ui_do(&w2, move |ui| ui.set_attach_status(t.into()));
            };
            match chunk::upload(&core, &p.path, k, &p.name, &mime, len, &core.attach_cancel, &mut prog) {
                Ok(id) => atts.push(json!({ "k": k, "id": id })),
                Err(ApiErr::Cancelled) => {
                    errs.push("Đã huỷ gửi tệp".into());
                    break;
                }
                Err(ApiErr::Unauthorized) => {
                    expired = true;
                    break;
                }
                Err(e) => errs.push(format!("{}: {}", p.name, e.text())),
            }
            continue;
        }
        let path = format!("/api/chat/upload-raw?k={}&name={}&mime={}", k, enc(&p.name), enc(&mime));
        let mut last = Instant::now();
        let w2 = w.clone();
        let mut hook = |sent: u64| -> bool {
            if last.elapsed() >= Duration::from_millis(250) {
                last = Instant::now();
                let t = format!("Đang gửi {}/{} · {}% ({})", i + 1, n, sent * 100 / len.max(1), fmt::bytes(len));
                ui_do(&w2, move |ui| ui.set_attach_status(t.into()));
            }
            true
        };
        match core.api.upload(&path, &mime, len, file, &mut hook) {
            Ok(j) => match j["id"].as_str() {
                Some(id) => atts.push(json!({ "k": k, "id": id })),
                None => errs.push(format!("{}: máy chủ không trả id tệp", p.name)),
            },
            Err(ApiErr::Unauthorized) => {
                expired = true;
                break;
            }
            Err(e) => errs.push(format!("{}: {}", p.name, e.text())),
        }
    }
    for p in &list {
        picker::discard(&p.path);
    }
    if expired {
        core.attach_busy.store(false, Ordering::SeqCst);
        ui_do(&w, |ui| ui.set_attach_status("".into()));
        return force_login(core, w, "Phiên đăng nhập đã hết hạn");
    }
    if !atts.is_empty() {
        ui_do(&w, |ui| ui.set_attach_status("Đang gửi tin…".into()));
        match core.api.post("/api/chat/send", &json!({ "conversationId": cid, "text": "", "attachments": atts })) {
            Ok(j) => apply_send_result(&core, &w, &cid, &j),
            Err(ApiErr::Unauthorized) => {
                core.attach_busy.store(false, Ordering::SeqCst);
                ui_do(&w, |ui| ui.set_attach_status("".into()));
                return force_login(core, w, "Phiên đăng nhập đã hết hạn");
            }
            Err(e) => errs.push(e.text()),
        }
    }
    core.attach_busy.store(false, Ordering::SeqCst);
    let msg = errs.join("\n");
    ui_do(&w, move |ui| {
        ui.set_attach_status("".into());
        ui.set_chat_error(msg.into());
    });
}
