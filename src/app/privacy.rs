//! P4 · phần 1 — Cài đặt → **Riêng tư** (7 công tắc do MÁY CHỦ chốt chặn).
//!
//!   GET  /api/prefs/me                 → { ok, prefs: { showActivity, showSeen, showTyping, allowMessages, allowCalls, findable, allowRequests, nt_* … } }
//!   POST /api/prefs/set {key, value}   → { ok, prefs }   (400 nếu giá trị không hợp lệ)
//!
//! Cách làm giống bảng "Cài đặt tải xuống" (`dl.rs`): chạm 1 dòng = đổi giá trị rồi mở lại bảng để thấy giá trị mới.
//! Luật bật/tắt/xoay vòng + chữ hiển thị nằm ở `crate::privacy` (thuần `std`, có test). Ở đây chỉ gọi mạng + hiện bảng.
//! Chưa làm: mức thông báo theo loại (`nt_<loại>`), danh sách chặn, phiên & thiết bị, sao lưu tin.

use super::social::toast;
use super::{ui_do, C, W};
use crate::privacy::{Privacy, Val, KEYS};
use crate::slintui::{ActionOption, MainWindow};
use serde_json::{json, Value};
use slint::{ModelRc, VecModel};
use std::sync::Mutex;
use std::thread;

/// Bản mới nhất lấy từ máy chủ (để biết giá trị hiện tại khi chạm 1 dòng)
static CUR: Mutex<Option<Privacy>> = Mutex::new(None);

fn parse(prefs: &Value) -> Privacy {
    let mut p = Privacy::default();
    if let Some(o) = prefs.as_object() {
        for (k, v) in o {
            if let Some(b) = v.as_bool() {
                p.set_bool(k, b);
            } else if let Some(s) = v.as_str() {
                p.set_str(k, s);
            }
        }
    }
    p
}

fn show(core: &C, w: &W, p: &Privacy) {
    core.st.lock().unwrap().sheet_ctx = "prv".into();
    let p = p.clone();
    ui_do(w, move |ui| {
        let v: Vec<ActionOption> = KEYS.iter().map(|k| ActionOption { key: (*k).into(), label: p.label(k).into(), danger: false }).collect();
        ui.set_sheet_title("Riêng tư — chạm một dòng để đổi".into());
        ui.set_sheet_options(ModelRc::new(VecModel::from(v)));
        ui.set_sheet_open(true);
    });
}

/// Mở bảng: hỏi máy chủ giá trị hiện tại rồi hiện
fn open(core: &C, w: &W) {
    let (core, w) = (core.clone(), w.clone());
    thread::spawn(move || match core.api.get("/api/prefs/me") {
        Ok(v) => {
            let p = v.get("prefs").map(parse).unwrap_or_default();
            *CUR.lock().unwrap() = Some(p.clone());
            show(&core, &w, &p);
        }
        Err(e) => toast(&w, e.text()),
    });
}

/// Phím từ bảng có `sheet_ctx = "prv"` (khoá = tên cài đặt của máy chủ)
pub(super) fn on_sheet(core: &C, w: &W, key: &str) {
    let cur = CUR.lock().unwrap().clone();
    let Some(cur) = cur else { return open(core, w) };
    let Some(val) = cur.next(key) else { return };
    let key = key.to_string();
    let (core, w) = (core.clone(), w.clone());
    thread::spawn(move || {
        let value = match &val {
            Val::B(b) => json!(b),
            Val::S(s) => json!(s),
        };
        match core.api.post("/api/prefs/set", &json!({ "key": key, "value": value })) {
            Ok(v) => {
                // máy chủ trả cả bảng `prefs` → tin máy chủ; không có thì tự áp giá trị vừa gửi
                let p = match v.get("prefs") {
                    Some(pr) => parse(pr),
                    None => {
                        let mut c = cur.clone();
                        c.apply(&key, &val);
                        c
                    }
                };
                *CUR.lock().unwrap() = Some(p.clone());
                show(&core, &w, &p);
            }
            Err(e) => {
                toast(&w, e.text());
                show(&core, &w, &cur); // lỗi → mở lại bảng với giá trị cũ, không bắt người dùng mở lại từ đầu
            }
        }
    });
}

pub(super) fn wire(ui: &MainWindow, core: &C, w: &W) {
    let (core, w) = (core.clone(), w.clone());
    ui.on_open_privacy(move || open(&core, &w));
}
