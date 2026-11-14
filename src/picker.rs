//! Chọn ảnh/video/tệp từ máy.
//! • Android: gọi `MainActivity.pick(...)` (Kotlin, xem android/app/src/main/kotlin/…/MainActivity.kt) qua JNI.
//!   Kotlin chép tệp được chọn vào cacheDir/picked/ rồi gọi ngược `nativeOnPicked` (hàm `Java_…` ở cuối file).
//! • Máy tính (chạy thử `cargo run`): chưa có hộp thoại — đặt biến môi trường `ZF_PICK=/đường/tệp1;/đường/tệp2` để thử luồng đăng/đính kèm.
//! Tệp Kotlin chép ra là TẠM: nơi dùng xong phải gọi `discard(path)`; `purge()` dọn hết lúc khởi động.

use std::path::{Path, PathBuf};
use std::sync::Mutex;

#[derive(Clone, Debug)]
pub struct Picked {
    pub path: PathBuf,
    /// Tên gốc người dùng thấy (không phải tên tệp tạm)
    pub name: String,
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Kind {
    /// Ảnh + video (đăng story, ảnh/video trong chat)
    Media,
    /// Mọi loại tệp
    Any,
}

type Done = Box<dyn FnOnce(Result<Vec<Picked>, String>) + Send>;
static PENDING: Mutex<Option<Done>> = Mutex::new(None);

/// Mở bộ chọn; kết quả (hoặc huỷ = Ok(rỗng)) trả qua `done` — trên 1 luồng nền, KHÔNG phải luồng UI.
pub fn pick(kind: Kind, multiple: bool, done: impl FnOnce(Result<Vec<Picked>, String>) + Send + 'static) {
    {
        let mut p = PENDING.lock().unwrap();
        if p.is_some() {
            drop(p);
            done(Err("Đang mở bộ chọn tệp rồi".into()));
            return;
        }
        *p = Some(Box::new(done));
    }
    if let Err(e) = start(kind, multiple) {
        finish(Err(e));
    }
}

fn finish(r: Result<Vec<Picked>, String>) {
    let cb = PENDING.lock().unwrap().take();
    if let Some(cb) = cb {
        std::thread::spawn(move || cb(r));
    }
}

/// Xoá tệp tạm đã chọn (bỏ qua lỗi)
pub fn discard(p: &Path) {
    let _ = std::fs::remove_file(p);
}

#[cfg(not(target_os = "android"))]
fn start(_kind: Kind, multiple: bool) -> Result<(), String> {
    let v = std::env::var("ZF_PICK").map_err(|_| "Chọn tệp chỉ có trên Android (máy tính: đặt ZF_PICK=đường/tệp để thử)".to_string())?;
    let mut list: Vec<Picked> = v
        .split(';')
        .filter(|s| !s.trim().is_empty())
        .map(|s| {
            let path = PathBuf::from(s.trim());
            let name = path.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_else(|| "tep".into());
            // bản sao tạm để `discard` không xoá tệp gốc của người thử
            let tmp = std::env::temp_dir().join(format!("zfpick_{}_{}", crate::fmt::now_ms(), name));
            let _ = std::fs::copy(&path, &tmp);
            Picked { path: tmp, name }
        })
        .collect();
    if !multiple {
        list.truncate(1);
    }
    finish(Ok(list));
    Ok(())
}

/// Dọn tệp tạm còn sót của lần chạy trước
pub fn purge() {
    #[cfg(target_os = "android")]
    if let Some(d) = android::picked_dir() {
        let _ = std::fs::remove_dir_all(d);
    }
    #[cfg(not(target_os = "android"))]
    if let Ok(rd) = std::fs::read_dir(std::env::temp_dir()) {
        for e in rd.flatten() {
            if e.file_name().to_string_lossy().starts_with("zfpick_") {
                let _ = std::fs::remove_file(e.path());
            }
        }
    }
}

#[cfg(target_os = "android")]
fn start(kind: Kind, multiple: bool) -> Result<(), String> {
    let mimes: &[&str] = match kind {
        Kind::Media => &["image/*", "video/*"],
        Kind::Any => &["*/*"],
    };
    android::call_pick(mimes, multiple)
}

#[cfg(target_os = "android")]
pub use android::set_app;

#[cfg(target_os = "android")]
pub(crate) mod android {
    use jni::objects::{JObject, JObjectArray, JString, JValue};
    use jni::sys::jobject;
    use jni::{JNIEnv, JavaVM};
    use std::sync::OnceLock;

    static APP: OnceLock<slint::android::AndroidApp> = OnceLock::new();

    pub fn set_app(app: slint::android::AndroidApp) {
        let _ = APP.set(app);
    }

    fn e<T: std::fmt::Display>(x: T) -> String {
        format!("JNI: {}", x)
    }

    /// Chạy `f` với JNIEnv đã gắn vào luồng hiện tại + đối tượng MainActivity
    pub(crate) fn with_activity<R>(f: impl FnOnce(&mut JNIEnv, &JObject) -> Result<R, String>) -> Result<R, String> {
        let app = APP.get().ok_or("Chưa khởi tạo Android")?;
        // SAFETY: con trỏ do android-activity cung cấp, sống suốt vòng đời tiến trình
        let vm = unsafe { JavaVM::from_raw(app.vm_as_ptr() as *mut jni::sys::JavaVM) }.map_err(e)?;
        let mut env = vm.attach_current_thread().map_err(e)?;
        let act = unsafe { JObject::from_raw(app.activity_as_ptr() as jobject) };
        f(&mut env, &act)
    }

    pub fn call_pick(mimes: &[&str], multiple: bool) -> Result<(), String> {
        with_activity(|env, act| {
            let string_cls = env.find_class("java/lang/String").map_err(e)?;
            let arr = env.new_object_array(mimes.len() as i32, &string_cls, JObject::null()).map_err(e)?;
            for (i, m) in mimes.iter().enumerate() {
                let s = env.new_string(m).map_err(e)?;
                env.set_object_array_element(&arr, i as i32, s).map_err(e)?;
            }
            env.call_method(act, "pick", "([Ljava/lang/String;Z)V", &[JValue::Object(&arr), JValue::from(multiple)]).map_err(e)?;
            Ok(())
        })
    }

    pub fn picked_dir() -> Option<String> {
        with_activity(|env, act| {
            let s = env.call_method(act, "pickedDir", "()Ljava/lang/String;", &[]).map_err(e)?.l().map_err(e)?;
            let s: String = env.get_string(&JString::from(s)).map_err(e)?.into();
            Ok(s)
        })
        .ok()
    }

    fn strings(env: &mut JNIEnv, a: &JObjectArray) -> Vec<String> {
        let n = env.get_array_length(a).unwrap_or(0);
        (0..n)
            .filter_map(|i| {
                let o = env.get_object_array_element(a, i).ok()?;
                let s: String = env.get_string(&JString::from(o)).ok()?.into();
                Some(s)
            })
            .collect()
    }

    /// Kotlin gọi về khi có kết quả: `MainActivity.nativeOnPicked(paths, names, error)`
    #[no_mangle]
    pub extern "system" fn Java_org_dzaycrazy_zfamily_MainActivity_nativeOnPicked(
        mut env: JNIEnv,
        _this: JObject,
        paths: JObjectArray,
        names: JObjectArray,
        error: JString,
    ) {
        let err: String = env.get_string(&error).map(|s| s.into()).unwrap_or_default();
        let p = strings(&mut env, &paths);
        let n = strings(&mut env, &names);
        let res = if !err.is_empty() {
            Err(err)
        } else {
            Ok(p.into_iter()
                .zip(n.into_iter())
                .map(|(path, name)| super::Picked { path: path.into(), name })
                .collect())
        };
        super::finish(res);
    }
}
