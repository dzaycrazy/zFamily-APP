# zFamily — app Android (Capacitor)

App bọc `https://linecess.dzaycrazy.dpdns.org` (cấu hình ở `capacitor.config.json` → `server.url`). Thư mục `android/` KHÔNG nằm trong repo — CI tự tạo mỗi lần build.

## Build APK
GitHub → Actions → **Build Android APK** → Run workflow. Lấy file ở mục *Artifacts*.
Push tag dạng `v1.0.2` thì APK còn được đính vào **Releases** (có sẵn ghi chú thay đổi).

## Muốn đổi gì thì sửa ở đâu
| Muốn đổi | Sửa |
|---|---|
| Tên app | `appName` trong `capacitor.config.json` |
| Ảnh (icon) app | thay `assets/icon-only.png` (1024×1024, vuông) |
| Số phiên bản | `version` trong `package.json` (mã build tự tăng theo số lần chạy workflow) |
| Địa chỉ server | `server.url` + `allowNavigation` (+ `SERVER` trong `www/offline.html`, `www/index.html`) + `android:host` trong `.github/workflows/android.yml` |
| Màn hình khi mất mạng | `www/offline.html` |
| Tính năng native (ẩn thanh trạng thái, tai thỏ, tải tệp) | `native/MainActivity.java` |

## Tính năng
- **Ẩn thanh trạng thái / tai thỏ**: bật trong zFamily → Cài đặt → Điện thoại (cầu nối `window.ZFNative`).
- **Tải tệp** về thư mục Tải xuống (kèm thông báo), giữ phiên đăng nhập. Chưa hỗ trợ liên kết `blob:`/`data:`.
- **Trang mất kết nối**: tự kiểm tra mạng + máy chủ, tự thử lại (6→10→15→25→40 giây), mở lại zFamily ngay khi có mạng.
- **Chữ ký cố định** (`native/debug.keystore`, khoá debug công khai): các bản build cài đè lên nhau được. Lần đầu sau khi đổi sang bản này phải **gỡ bản cũ** một lần (vì bản cũ ký bằng khoá ngẫu nhiên của CI).
- Cache Gradle, tên APK `zFamily-v<version>-build<số>.apk`, tự huỷ lần chạy cũ khi chạy trùng.

> Đây là bản **debug** (chỉ để cài trực tiếp). Muốn lên Google Play cần bản release ký bằng khoá riêng — chưa làm.
