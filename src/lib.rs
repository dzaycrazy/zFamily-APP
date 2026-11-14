//! zFamily — app native (Rust + Slint). Không WebView, không HTTP thường: chỉ HTTPS tới máy chủ.
mod api;
mod apierr;
mod app;
mod blob;
mod chunkup;
mod config;
mod dlpolicy;
mod downloads;
mod fmt;
mod imgerr;
mod imgload;
mod md;
mod media;
mod model;
mod native;
mod picker;
mod privacy;
mod quote;
mod store;
mod slintui {
    slint::include_modules!();
}

pub fn run() {
    use slint::ComponentHandle;
    let ui = slintui::MainWindow::new().expect("không tạo được cửa sổ");
    app::wire(&ui);
    ui.run().expect("vòng lặp giao diện dừng bất thường");
}

/// Chạy thử trên máy tính
pub fn run_desktop() {
    store::set_dir(std::path::PathBuf::from("zfamily-data"));
    let _ = downloads::init(std::path::PathBuf::from("zfamily-data").join("zfamily").join("downloads"));
    run();
}

#[cfg(target_os = "android")]
#[no_mangle]
fn android_main(app: slint::android::AndroidApp) {
    if let Some(p) = app.internal_data_path() {
        store::set_dir(p);
    }
    // Tệp đã tải nằm TRONG app: <thư mục dữ liệu ngoài của app>/zfamily/downloads (không cần quyền; dư chỗ cho tệp lớn)
    if let Some(base) = app.external_data_path().or_else(|| app.internal_data_path()) {
        let _ = downloads::init(base.join("zfamily").join("downloads"));
    }
    picker::set_app(app.clone());
    slint::android::init(app).expect("không khởi tạo được Slint trên Android");
    run();
}
