//! Trạng thái hoạt động (Trực tuyến / Bận / Ngoại tuyến): báo cho máy chủ biết app có đang được dùng hay không.
//!
//! Máy chủ (Server/Presence/presence.js) suy trạng thái từ các luồng SSE `/api/chat/stream?tab=<mã>`:
//!   • có luồng SSE nhưng chưa ai báo "đang dùng"      → người khác thấy BẬN
//!   • có luồng + tab báo `active:true`                → TRỰC TUYẾN
//!   • luồng đóng quá ~6 giây (thoát / mất mạng)       → NGOẠI TUYẾN
//! Bản web tự báo bằng `POST /api/presence/active {tab, active}` (presence-core.js). App PHẢI làm tương tự —
//! nếu không, mọi người dùng app luôn hiện "Bận" (tab mới có mã `tab` mặc định là "chưa dùng").
//!
//! Khi nào báo (đúng như server dặn: "mỗi lần hiện/ẩn + báo lại mỗi 25s + mỗi lần SSE mở"):
//!   1. ngay sau khi luồng SSE mở / mở lại            → `on_sse_open`
//!   2. app lên / xuống nền (Kotlin phát "fg" / "bg")  → `on_foreground`
//!   3. nhắc lại mỗi 25 giây (sống cùng 1 đợt SSE)     → `start_ticker`
//!
//! Làm bằng Rust (không phải Java) vì chỉ là 1 POST nhỏ + 1 luồng ngủ: không tốn RAM, không cần API Android.

use super::C;
use serde_json::json;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::Duration;

/// Nhắc lại mỗi ngần này giây (server không coi tab là mất khi im lặng — việc này chỉ để chắc ăn khi 1 lần báo bị rớt mạng)
const EVERY: Duration = Duration::from_secs(25);

/// App đang hiện trên màn hình? Mở app = đang hiện. Kotlin `onResume` → true, `onPause` → false.
static FOREGROUND: AtomicBool = AtomicBool::new(true);

fn is_foreground() -> bool {
    FOREGROUND.load(Ordering::Relaxed)
}

/// Báo 1 lần (chạy trên luồng riêng của người gọi — KHÔNG gọi trực tiếp từ luồng giao diện / luồng JNI).
/// Lỗi mạng bỏ qua: lần nhắc kế tiếp sẽ báo lại.
fn report(core: &C) {
    if core.api.token().is_none() {
        return; // đã đăng xuất
    }
    let _ = core.api.post("/api/presence/active", &json!({ "tab": core.tab, "active": is_foreground() }));
}

/// Luồng SSE vừa mở (hoặc mở lại sau khi đứt) → báo ngay trạng thái hiện tại.
pub(super) fn on_sse_open(core: &C) {
    let c = core.clone();
    thread::spawn(move || report(&c));
}

/// App lên nền / trở lại. Được gọi từ bộ nghe sự kiện Java (luồng JNI) nên chỉ ghi cờ rồi giao việc mạng cho luồng khác.
pub(super) fn on_foreground(core: &C, fg: bool) {
    FOREGROUND.store(fg, Ordering::Relaxed);
    on_sse_open(core);
}

/// Nhắc lại mỗi 25 giây cho tới khi đợt SSE này bị thay (đăng xuất / nối lại → `sse_gen` đổi → luồng tự thoát).
pub(super) fn start_ticker(core: C, gen: u64) {
    thread::spawn(move || {
        while core.sse_gen.load(Ordering::SeqCst) == gen {
            thread::sleep(EVERY);
            if core.sse_gen.load(Ordering::SeqCst) != gen {
                break;
            }
            report(&core);
        }
    });
}
