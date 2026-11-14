//! Tải tệp đính kèm về app · mở tệp · xuất ra thư mục Tải xuống của máy · trang "Tệp đã tải".
//!
//! • Tải về `zfamily/downloads/{images,videos,files}` TRONG app (xem `downloads.rs`).
//! • TIN NHẮN THOẠI KHÔNG BAO GIỜ được tải (xem `downloads::VOICE_MSG`); tệp mp3/m4a gửi dạng TỆP thì được.
//! • Hàng đợi 1 luồng: tải lần lượt từng món, có tiến độ chung + nút Huỷ; mất mạng giữa chừng → giữ phần dở, bấm tải lại là tải tiếp.
//! • "Xuất ra Tải xuống": chép sang `Download/zFamily/` của máy (MediaStore trên Android 10+) — việc này do Java lo (`export_download`).

use super::extras::{open_list, row, set_rows};
use super::social::toast;
use super::{force_login, render_msgs_inner, ui_do, C, W};
use crate::api::ApiErr;
use crate::dlpolicy::{self, Net, Policy};
use crate::downloads::{self, Entry, Kind};
use crate::model::{DlItem, Msg};
use crate::slintui::{ActionOption, MainWindow};
use crate::{fmt, native, store};
use serde_json::json;
use slint::{ModelRc, VecModel};
use std::collections::VecDeque;
use std::sync::Mutex;
use std::thread;
use std::time::{Duration, Instant};

/// Máy chủ cho tới 1 GB/tệp (+ dư nhỏ cho phần đầu)
const MAX_BYTES: u64 = 1100 * 1024 * 1024;

#[derive(Default)]
struct Queue {
    pending: VecDeque<DlItem>,
    /// khoá `k:id` đang tải
    running: Option<String>,
    /// tăng mỗi lần bấm Huỷ → luồng tải cũ tự dừng
    gen: u64,
    done: usize,
    total: usize,
    errs: Vec<String>,
    worker: bool,
}

static Q: Mutex<Option<Queue>> = Mutex::new(None);

fn with_q<R>(f: impl FnOnce(&mut Queue) -> R) -> R {
    let mut g = Q.lock().unwrap();
    f(g.get_or_insert_with(Queue::default))
}

// ───────────────────────────── cài đặt tải (v44 · P3 phần 18) ─────────────────────────────

/// Cài đặt hiện tại của người dùng ("chỉ tải bằng Wi-Fi" + trần dung lượng mỗi tệp)
fn policy() -> Policy {
    let s = store::load();
    Policy { wifi_only: s.dl_wifi_only, cap_mb: s.dl_cap_mb }
}

/// Loại mạng đang dùng (hỏi Java). Không hỏi được → `Unknown` = không chặn.
fn net_now() -> Net {
    native::call("net_type", "").map(|s| Net::parse(&s)).unwrap_or(Net::Unknown)
}

/// Bảng "Cài đặt tải xuống" (mở từ nút "Cài đặt" của trang Tệp đã tải). Chạm 1 dòng = đổi rồi mở lại để thấy giá trị mới.
pub(super) fn open_settings(core: &C, w: &W) {
    core.st.lock().unwrap().sheet_ctx = "dls".into();
    let p = policy();
    ui_do(w, move |ui| {
        let v = vec![
            ActionOption { key: "wifi".into(), label: dlpolicy::wifi_label(&p).into(), danger: false },
            ActionOption { key: "cap".into(), label: dlpolicy::cap_row_label(&p).into(), danger: false },
        ];
        ui.set_sheet_title("Cài đặt tải xuống".into());
        ui.set_sheet_options(ModelRc::new(VecModel::from(v)));
        ui.set_sheet_open(true);
    });
}

/// Phím từ bảng có `sheet_ctx = "dls"`
pub(super) fn on_settings_sheet(core: &C, w: &W, key: &str) {
    let mut s = store::load();
    match key {
        "wifi" => s.dl_wifi_only = !s.dl_wifi_only,
        "cap" => s.dl_cap_mb = dlpolicy::next_cap(s.dl_cap_mb),
        _ => return,
    }
    store::save(&s);
    open_settings(core, w);
}

/// Món đang chờ / đang tải? (để bong bóng hiện "Đang tải…")
pub(super) fn is_busy(k: &str, id: &str) -> bool {
    let key = downloads::key_of(k, id);
    with_q(|q| q.running.as_deref() == Some(key.as_str()) || q.pending.iter().any(|i| downloads::key_of(&i.k, &i.id) == key))
}

/// 0 = chưa tải · 1 = đang tải / chờ · 2 = đã tải
pub(super) fn state_of(k: &str, id: &str) -> i32 {
    if downloads::find(k, id).is_some() {
        2
    } else if is_busy(k, id) {
        1
    } else {
        0
    }
}

// ───────────────────────────── hàng đợi tải ─────────────────────────────

/// Thêm các món vào hàng đợi tải (bỏ món đã tải / đang chờ). Tự khởi động luồng tải nếu chưa chạy.
pub(super) fn enqueue(core: &C, w: &W, items: Vec<DlItem>) {
    if !downloads::ready() {
        return toast(w, "Chưa có thư mục lưu tệp trên máy".into());
    }
    let mut added = 0usize;
    let pol = policy();
    for it in items {
        // luật cứng: không bao giờ tải thoại / loại lạ
        if let Err(e) = downloads::source_path(&it.k, &it.id) {
            toast(w, e);
            continue;
        }
        // cài đặt: tệp đã biết cỡ mà vượt trần → báo ngay (cỡ chưa biết thì máy chủ báo lúc bắt đầu tải)
        if downloads::find(&it.k, &it.id).is_none() {
            if let Err(m) = dlpolicy::check_size(&pol, it.size) {
                toast(w, m);
                continue;
            }
        }
        if downloads::find(&it.k, &it.id).is_some() || is_busy(&it.k, &it.id) {
            continue;
        }
        with_q(|q| {
            q.pending.push_back(it);
            q.total += 1;
        });
        added += 1;
    }
    if added == 0 {
        return;
    }
    let start = with_q(|q| !std::mem::replace(&mut q.worker, true));
    if start {
        let (core, w) = (core.clone(), w.clone());
        thread::spawn(move || worker(core, w));
    }
    push_status(w, "Đang chuẩn bị tải…".into());
}

fn push_status(w: &W, text: String) {
    ui_do(w, move |ui| ui.set_dl_status(text.into()));
}

fn worker(core: C, w: W) {
    let my_gen = with_q(|q| q.gen);
    loop {
        let next = with_q(|q| {
            if q.gen != my_gen {
                return None;
            }
            let n = q.pending.pop_front();
            q.running = n.as_ref().map(|i| downloads::key_of(&i.k, &i.id));
            n
        });
        let Some(it) = next else { break };
        // "chỉ tải bằng Wi-Fi": kiểm tra TRƯỚC mỗi món (đang tải dở mà chuyển sang 4G → dừng cả hàng, giữ phần dở để tải tiếp)
        if let Err(m) = dlpolicy::check_net(&policy(), net_now()) {
            with_q(|q| *q = Queue { gen: q.gen, ..Queue::default() });
            push_status(&w, String::new());
            toast(&w, m);
            let core2 = core.clone();
            ui_do(&w, move |ui| {
                render_msgs_inner(&core2, &ui, false);
                sync_viewer(&ui);
            });
            return;
        }
        let (idx, total) = with_q(|q| (q.done + 1, q.total));
        let label: String = it.name.chars().take(28).collect();
        let res = fetch_one(&core, &w, &it, my_gen, idx, total, &label);
        // Bấm Huỷ: `cancel()` đã đặt lại toàn bộ trạng thái → luồng cũ thoát lặng lẽ, không đụng tới lượt tải mới
        if with_q(|q| q.gen) != my_gen {
            return;
        }
        match res {
            Ok(_) => with_q(|q| q.done += 1),
            Err(ApiErr::Cancelled) => {}
            Err(ApiErr::Unauthorized) => {
                with_q(|q| *q = Queue::default());
                push_status(&w, String::new());
                return force_login(core, w, "Phiên đăng nhập đã hết hạn");
            }
            Err(e) => with_q(|q| {
                q.errs.push(format!("{}: {}", if it.name.is_empty() { it.k.clone() } else { it.name.clone() }, e.text()));
                q.done += 1;
            }),
        }
        let core2 = core.clone();
        ui_do(&w, move |ui| {
            render_msgs_inner(&core2, &ui, false); // bong bóng đổi "Tải" → "Mở"
            sync_viewer(&ui); // nút Tải trong khung xem ảnh cũng đổi theo
        });
    }
    let (done, errs) = with_q(|q| {
        let r = (q.done, std::mem::take(&mut q.errs));
        *q = Queue { gen: q.gen, ..Queue::default() };
        r
    });
    push_status(&w, String::new());
    let core2 = core.clone();
    ui_do(&w, move |ui| {
        render_msgs_inner(&core2, &ui, false);
        refresh_page(&ui);
        sync_viewer(&ui);
    });
    if !errs.is_empty() {
        toast(&w, errs.join("\n"));
    } else if done > 0 {
        toast(&w, format!("Đã tải {} tệp · xem ở Hồ sơ → Tệp đã tải", done));
    }
}

fn fetch_one(core: &C, w: &W, it: &DlItem, gen: u64, idx: usize, total: usize, label: &str) -> Result<Entry, ApiErr> {
    let path = downloads::source_path(&it.k, &it.id).map_err(|m| ApiErr::Server(400, m))?;
    downloads::check_source(&path).map_err(|m| ApiErr::Server(400, m))?; // chốt chặn thứ 2: không bao giờ tải đường thoại
    let part = downloads::part_path(&it.k, &it.id).ok_or_else(|| ApiErr::Disk("không có thư mục tạm".into()))?;
    let mut last = Instant::now() - Duration::from_secs(1);
    let w2 = w.clone();
    let label = label.to_string();
    let mut hook = |got: u64, tot: Option<u64>| -> bool {
        if with_q(|q| q.gen) != gen {
            return false;
        }
        if last.elapsed() >= Duration::from_millis(250) {
            last = Instant::now();
            let pct = tot.filter(|t| *t > 0).map(|t| format!(" · {}%", got * 100 / t)).unwrap_or_default();
            let t = format!("Đang tải {}/{} {}{} ({})", idx, total, label, pct, fmt::bytes(got));
            push_status(&w2, t);
        }
        true
    };
    // trần của người dùng (nếu có) thay cho trần cứng; vượt trần → báo bằng câu rõ ràng thay vì "Tệp quá lớn"
    let pol = policy();
    let f = core.api.download_to(&path, &part, dlpolicy::effective_max(&pol, MAX_BYTES), &mut hook).map_err(|e| match e {
        ApiErr::TooBig(n) if dlpolicy::cap_bytes(&pol).map_or(false, |c| n > c) => ApiErr::Server(413, dlpolicy::too_big_text(&pol, n)),
        other => other,
    })?;
    // tên: ưu tiên tên trong tin, rồi tên máy chủ gợi ý
    let name = if !it.name.is_empty() { it.name.clone() } else { f.filename.clone().unwrap_or_default() };
    let mime = if it.mime.is_empty() { String::new() } else { it.mime.clone() };
    downloads::finish(&it.k, &it.id, &name, &mime, &part).map_err(ApiErr::Disk)
}

/// Bấm Huỷ ở dải tiến độ
pub(super) fn cancel(w: &W) {
    let running = with_q(|q| {
        let r = q.running.take();
        *q = Queue { gen: q.gen + 1, ..Queue::default() };
        r
    });
    if let Some(key) = running {
        if let Some((k, id)) = key.split_once(':') {
            downloads::discard_part(k, id);
        }
    }
    push_status(w, String::new());
    toast(w, "Đã huỷ tải".into());
    ui_do(w, |ui| sync_viewer(&ui));
}

// ───────────────────────────── chạm / menu trong khung chat ─────────────────────────────

/// Chạm bong bóng có tệp: 1 tệp → mở nếu đã tải, chưa thì tải · nhiều món → bảng chọn
pub(super) fn on_att_tap(core: &C, w: &W, msg: &Msg) {
    let items = msg.downloadables();
    let files: Vec<DlItem> = items.iter().filter(|i| i.k == "file").cloned().collect();
    match files.len() {
        0 => {}
        1 => tap_item(core, w, &files[0]),
        _ => show_item_menu(core, w, msg),
    }
}

fn tap_item(core: &C, w: &W, it: &DlItem) {
    if let Some(e) = downloads::find(&it.k, &it.id) {
        open_entry(w, &e);
    } else if is_busy(&it.k, &it.id) {
        toast(w, "Đang tải rồi — chờ chút nhé".into());
    } else {
        enqueue(core, w, vec![it.clone()]);
    }
}

/// Lựa chọn của menu giữ tin cho tin có thể tải
pub(super) fn menu_option(msg: &Msg) -> Option<(String, String)> {
    let items = msg.downloadables();
    match items.len() {
        0 => None,
        1 => Some(("dl".into(), "Tải xuống".into())),
        n => Some(("dl".into(), format!("Tải xuống ({} tệp)", n))),
    }
}

fn item_label(it: &DlItem) -> String {
    let kind = Kind::from_att(&it.k).map(|k| k.label()).unwrap_or("Tệp");
    let name = if it.name.is_empty() { String::new() } else { format!(": {}", it.name.chars().take(26).collect::<String>()) };
    let mark = match state_of(&it.k, &it.id) {
        2 => "  ✓",
        1 => "  …",
        _ => "",
    };
    format!("{}{}{}", kind, name, mark)
}

fn show_item_menu(_core: &C, w: &W, msg: &Msg) {
    let items = msg.downloadables();
    let mut v: Vec<ActionOption> = items
        .iter()
        .enumerate()
        .map(|(i, it)| ActionOption { key: format!("dl:{}", i).into(), label: item_label(it).into(), danger: false })
        .collect();
    if items.len() > 1 {
        v.insert(0, ActionOption { key: "dl:all".into(), label: "Tải tất cả".into(), danger: false });
    }
    ui_do(w, move |ui| {
        ui.set_msg_options(ModelRc::new(VecModel::from(v)));
        ui.set_msg_menu_open(true);
    });
}

/// Phím `dl` / `dl:<n>` / `dl:all` từ menu giữ tin. Trả `true` nếu đã xử lý.
pub(super) fn on_pick(core: &C, w: &W, key: &str, msg: &Msg) -> bool {
    if key != "dl" && !key.starts_with("dl:") {
        return false;
    }
    let items = msg.downloadables();
    if items.is_empty() {
        toast(w, if msg.voice.is_some() { downloads::VOICE_MSG.to_string() } else { "Tin này không có tệp để tải".into() });
        ui_do(w, |ui| ui.set_msg_menu_open(false));
        return true;
    }
    if key == "dl" && items.len() > 1 {
        show_item_menu(core, w, msg); // nhiều món → chọn
        return true;
    }
    ui_do(w, |ui| ui.set_msg_menu_open(false));
    let chosen: Vec<DlItem> = if key == "dl" || key == "dl:all" {
        items
    } else {
        key[3..].parse::<usize>().ok().and_then(|i| items.get(i).cloned()).into_iter().collect()
    };
    if chosen.len() == 1 && downloads::find(&chosen[0].k, &chosen[0].id).is_some() {
        // đã tải rồi → mở luôn thay vì tải lại
        if let Some(e) = downloads::find(&chosen[0].k, &chosen[0].id) {
            open_entry(w, &e);
        }
        return true;
    }
    enqueue(core, w, chosen);
    true
}

// ───────────────────────────── mở / xuất ─────────────────────────────

pub(super) fn open_entry(w: &W, e: &Entry) {
    let Some(p) = downloads::abs_path(e) else { return toast(w, "Không tìm thấy tệp".into()) };
    let arg = json!({ "path": p.to_string_lossy(), "mime": mime_of(e), "name": e.name }).to_string();
    let w = w.clone();
    thread::spawn(move || {
        if let Err(m) = native::call("open_file", &arg) {
            toast(&w, m);
        }
    });
}

fn mime_of(e: &Entry) -> String {
    if !e.mime.is_empty() {
        return e.mime.clone();
    }
    let ext = downloads::split_ext(&e.name).1.trim_start_matches('.').to_ascii_lowercase();
    match ext.as_str() {
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "mp4" => "video/mp4",
        "mov" => "video/quicktime",
        "webm" => "video/webm",
        "mp3" => "audio/mpeg",
        "m4a" => "audio/mp4",
        "wav" => "audio/wav",
        "pdf" => "application/pdf",
        "zip" => "application/zip",
        "txt" => "text/plain",
        _ => "*/*",
    }
    .to_string()
}

/// Chép 1 món ra thư mục Tải xuống của máy (`Download/zFamily/`)
pub(super) fn export_entry(w: &W, key: String) {
    let w = w.clone();
    thread::spawn(move || {
        let Some(e) = downloads::list().into_iter().find(|e| e.key == key) else { return toast(&w, "Không tìm thấy tệp".into()) };
        let Some(p) = downloads::abs_path(&e) else { return toast(&w, "Không tìm thấy tệp".into()) };
        let arg = json!({ "path": p.to_string_lossy(), "name": e.name, "mime": mime_of(&e) }).to_string();
        match native::call("export_download", &arg) {
            Ok(shown) => {
                let shown = if shown.is_empty() { "Download/zFamily".to_string() } else { shown };
                downloads::set_exported(&e.key, &shown);
                toast(&w, format!("Đã lưu vào {}", shown));
                ui_do(&w, |ui| refresh_page(&ui));
            }
            Err(m) => toast(&w, m),
        }
    });
}

// ───────────────────────────── trang "Tệp đã tải" ─────────────────────────────

fn row_for(e: &Entry) -> crate::slintui::ListRow {
    let lead = match e.kind() {
        Kind::Image => "🖼",
        Kind::Video => "▶",
        Kind::File => "📄",
    };
    let sub = format!("{} · {} · {}", e.kind().label(), fmt::bytes(e.size), fmt::list_time(e.saved_at));
    let badge = if e.exported.is_empty() { "" } else { "✓ Tải xuống" };
    row(&e.key, &e.name, &sub, lead, badge, false, false)
}

fn fill(ui: &MainWindow) {
    let list = downloads::list();
    let rows: Vec<_> = list.iter().map(row_for).collect();
    set_rows(ui, rows);
    ui.set_lp_loading(false);
    ui.set_lp_note(format!("{} món · {} · lưu trong app (zfamily/downloads). Chạm một dòng để mở / xuất ra Tải xuống của máy.", list.len(), fmt::bytes(downloads::total_bytes())).into());
}

/// Làm mới trang nếu đang mở
pub(super) fn refresh_page(ui: &MainWindow) {
    if ui.get_lp_open() && ui.get_lp_title().as_str() == "Tệp đã tải" {
        fill(ui);
    }
}

pub(super) fn open_page(core: &C, w: &W) {
    core.st.lock().unwrap().ex.mode = "downloads".into();
    ui_do(w, |ui| {
        open_list(&ui, "downloads", "Tệp đã tải", false, "");
        ui.set_lp_action1("Xoá hết".into());
        ui.set_lp_action2("Cài đặt".into());
        ui.set_lp_empty("Chưa tải tệp nào. Giữ một tin có ảnh / video / tệp → Tải xuống".into());
        fill(&ui);
    });
}

/// Chạm 1 dòng → bảng chọn Mở / Xuất ra Tải xuống / Xoá
pub(super) fn on_row(core: &C, w: &W, key: String) {
    let Some(e) = downloads::list().into_iter().find(|e| e.key == key) else { return };
    core.st.lock().unwrap().sheet_ctx = format!("dl:{}", key);
    let title = e.name.clone();
    let exported = !e.exported.is_empty();
    ui_do(w, move |ui| {
        let mut v = vec![ActionOption { key: "open".into(), label: "Mở".into(), danger: false }];
        v.push(ActionOption { key: "export".into(), label: if exported { "Lưu lại vào Tải xuống của máy".into() } else { "Lưu vào Tải xuống của máy".into() }, danger: false });
        v.push(ActionOption { key: "delete".into(), label: "Xoá khỏi app".into(), danger: true });
        ui.set_sheet_title(title.into());
        ui.set_sheet_options(ModelRc::new(VecModel::from(v)));
        ui.set_sheet_open(true);
    });
}

/// Phím từ bảng chọn có `sheet_ctx = "dl:<khoá>"`
pub(super) fn on_sheet(w: &W, ctx: &str, key: &str) {
    let Some(k) = ctx.strip_prefix("dl:") else { return };
    match key {
        "open" => {
            if let Some(e) = downloads::list().into_iter().find(|e| e.key == k) {
                open_entry(w, &e);
            }
        }
        "export" => export_entry(w, k.to_string()),
        "delete" => {
            downloads::remove(k);
            toast(w, "Đã xoá khỏi app".into());
            ui_do(w, |ui| refresh_page(&ui));
        }
        _ => {}
    }
}

/// Nút "Xoá hết" của trang
pub(super) fn on_action(core: &C, w: &W, n: i32) {
    if n == 2 {
        return open_settings(core, w);
    }
    if n == 1 {
        let c = downloads::clear_all();
        toast(w, format!("Đã xoá {} tệp khỏi app (tệp đã lưu ra Tải xuống của máy vẫn còn)", c));
        ui_do(w, |ui| refresh_page(&ui));
    }
}

// ───────────────────────────── nút Tải trong khung xem ảnh (v44 · P3 phần 19) ─────────────────────────────

/// Ảnh đang mở trong khung xem lớn, NẾU tải được (ảnh của 1 tin chat còn nguyên, không phải xem-một-lần / thu hồi / hết hạn).
/// `None` = ảnh bảng tin / story / avatar … → khung xem không hiện nút Tải.
static VIEWER: Mutex<Option<DlItem>> = Mutex::new(None);

/// Khung xem vừa mở ảnh `url`. Trả trạng thái nút: -1 ẩn · 0 chưa tải · 1 đang tải · 2 đã tải
pub(super) fn viewer_opened(core: &C, url: &str) -> i32 {
    let item = url.strip_prefix("/api/chat/image-thumb/").filter(|id| !id.is_empty() && !id.contains(['?', '/'])).and_then(|id| {
        let st = core.st.lock().unwrap();
        // chỉ ảnh thuộc 1 tin hiện có VÀ tin đó cho phép tải (`downloadables` đã loại thu hồi / xem-một-lần / hết hạn)
        let found = st.msgs.iter().find_map(|m| m.downloadables().into_iter().find(|d| d.k == "img" && d.id == id));
        found
    });
    let st = item.as_ref().map_or(-1, |it| state_of(&it.k, &it.id));
    *VIEWER.lock().unwrap() = item;
    st
}

pub(super) fn viewer_closed() {
    *VIEWER.lock().unwrap() = None;
}

fn viewer_state() -> i32 {
    match VIEWER.lock().unwrap().as_ref() {
        Some(it) => state_of(&it.k, &it.id),
        None => -1,
    }
}

/// Cập nhật nút Tải của khung xem (gọi sau mỗi lần trạng thái tải đổi)
pub(super) fn sync_viewer(ui: &MainWindow) {
    if ui.get_viewer_open() {
        ui.set_viewer_dl(viewer_state());
    }
}

/// Bấm nút Tải trong khung xem: chưa tải → xếp hàng tải ảnh GỐC · đang tải → báo · đã tải → mở
fn on_viewer_download(core: &C, w: &W) {
    let Some(it) = VIEWER.lock().unwrap().clone() else { return };
    if let Some(e) = downloads::find(&it.k, &it.id) {
        return open_entry(w, &e);
    }
    if is_busy(&it.k, &it.id) {
        return toast(w, "Đang tải rồi — chờ chút nhé".into());
    }
    enqueue(core, w, vec![it]);
    ui_do(w, |ui| sync_viewer(&ui)); // "Đang tải…"
}

// ───────────────────────────── nối callback ─────────────────────────────

/// Đuôi tệp viết hoa, ≤ 4 ký tự, để vẽ ô nhỏ bên trái hàng tệp (không có đuôi → "TỆP")
pub(super) fn ext_badge(name: &str) -> String {
    let e = downloads::split_ext(name).1.trim_start_matches('.').to_ascii_uppercase();
    if e.is_empty() {
        "TỆP".into()
    } else {
        e.chars().take(4).collect()
    }
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_att_tap(move |id| {
            let msg = core.st.lock().unwrap().msgs.iter().find(|m| m.id == id.as_str()).cloned();
            if let Some(m) = msg {
                on_att_tap(&core, &w, &m);
            }
        });
    }
    {
        let w = w.clone();
        ui.on_dl_cancel(move || cancel(&w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_open_downloads(move || open_page(&core, &w));
    }
    {
        let (core, w) = (core.clone(), w.clone());
        ui.on_viewer_download(move || on_viewer_download(&core, &w));
    }
}
