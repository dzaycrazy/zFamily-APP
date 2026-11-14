//! Cầu nối Rust ↔ lớp Java/Kotlin của Android (phát nhạc/thoại/video, ghi âm, thông báo hệ thống, màn gọi WebRTC).
//!
//! Một cổng duy nhất: `call(op, arg_json) -> Result<String, String>` → `MainActivity.bridge(op, arg)` (Kotlin) → `ZfBridge.java`.
//! Java gọi ngược về Rust bằng `MainActivity.nativeEvent(op, arg)` → bộ nghe đặt bởi `set_listener`.
//!
//! Lý do tách: audio/camera/WebRTC là API của Android — viết bằng Rust thuần thì phải kéo cả NDK media + libwebrtc,
//! vừa nặng vừa dễ vỡ. Java làm phần "nói chuyện với hệ điều hành", Rust giữ UI + mạng + logic.
//!
//! Các `op` (xem ZfBridge.java):
//!   audio_play {url, cookie?, title?}     → "ok"       phát nhạc/thoại (tự dừng bản đang phát)
//!   audio_toggle                          → "playing" | "paused" | "idle"
//!   audio_stop                            → "ok"
//!   video_play {url, cookie?}             → "ok"       mở màn phát video toàn màn hình
//!   rec_start                             → "ok"       bắt đầu ghi âm (cần quyền micro; lần đầu sẽ hỏi)
//!   rec_stop                              → "<đường tệp>|<mili giây>"  ("" nếu ghi hỏng)
//!   rec_cancel                            → "ok"
//!   call_open {role, callId, video, peer, base, cookie}  → "ok"  mở màn gọi (WebView + call.js của TypeScript)
//!   call_event <json SSE call_*>          → "ok"       chuyển sự kiện cuộc gọi cho màn gọi
//!   call_ring {name, video, callId}       → "ok"       thông báo hệ thống + rung khi có cuộc gọi đến
//!   call_ring_stop                        → "ok"
//!   notify {title, body, tag}             → "ok"       thông báo hệ thống (khi app ở nền)
//!   open_file {path, mime}                → "ok"       (v43) mở tệp đã tải bằng ứng dụng khác (ZfFiles)
//!   export_download {path, name, mime}    → "Download/zFamily/<tên>"  (v43) chép tệp đã tải ra Tải xuống của máy
//!   net_type                              → "wifi" | "ethernet" | "cellular" | "offline" | "other"  (v44) loại mạng đang dùng (cho cài đặt "chỉ tải bằng Wi-Fi")
//! Java → Rust (`set_listener`): audio_done · audio_error <msg> · rec_limit · call_closed <callId> · fg · bg (v38: app lên/xuống nền)

use std::sync::Mutex;

type Listener = Box<dyn Fn(&str, &str) + Send + Sync>;
static LISTENER: Mutex<Option<Listener>> = Mutex::new(None);

/// Đặt bộ nghe sự kiện từ Java (gọi lại trên luồng JNI — bộ nghe phải tự chuyển sang luồng khác nếu việc nặng)
pub fn set_listener(f: impl Fn(&str, &str) + Send + Sync + 'static) {
    *LISTENER.lock().unwrap() = Some(Box::new(f));
}

#[allow(dead_code)]
fn emit(op: &str, arg: &str) {
    if let Some(f) = LISTENER.lock().unwrap().as_ref() {
        f(op, arg);
    }
}

/// Gọi 1 thao tác native. Máy tính (chạy thử): không có Java → lỗi rõ ràng, trừ các lệnh "dừng/đóng" (trả ok).
pub fn call(op: &str, arg: &str) -> Result<String, String> {
    #[cfg(target_os = "android")]
    {
        android::call(op, arg)
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = arg;
        match op {
            "audio_stop" | "audio_toggle" | "rec_cancel" | "call_event" | "call_ring_stop" | "notify" | "call_ring" => Ok("ok".into()),
            "net_type" => Ok("other".into()), // máy tính chạy thử: không biết → không chặn
            _ => Err("Tính năng này chỉ có trên Android".into()),
        }
    }
}

#[cfg(target_os = "android")]
mod android {
    use crate::picker::android::with_activity;
    use jni::objects::{JObject, JString, JValue};
    use jni::JNIEnv;

    fn e<T: std::fmt::Display>(x: T) -> String {
        format!("JNI: {}", x)
    }

    pub fn call(op: &str, arg: &str) -> Result<String, String> {
        with_activity(|env, act| {
            let o = env.new_string(op).map_err(e)?;
            let a = env.new_string(arg).map_err(e)?;
            let r = env
                .call_method(act, "bridge", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", &[JValue::Object(&o), JValue::Object(&a)])
                .map_err(e)?
                .l()
                .map_err(e)?;
            if r.is_null() {
                return Ok(String::new());
            }
            let s: String = env.get_string(&JString::from(r)).map_err(e)?.into();
            match s.strip_prefix("ERR:") {
                Some(m) => Err(m.to_string()),
                None => Ok(s),
            }
        })
    }

    /// Java gọi về: `MainActivity.nativeEvent(op, arg)`
    #[no_mangle]
    pub extern "system" fn Java_org_dzaycrazy_zfamily_MainActivity_nativeEvent(mut env: JNIEnv, _this: JObject, op: JString, arg: JString) {
        let op: String = env.get_string(&op).map(|s| s.into()).unwrap_or_default();
        let arg: String = env.get_string(&arg).map(|s| s.into()).unwrap_or_default();
        super::emit(&op, &arg);
    }
}
