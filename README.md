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
| Địa chỉ server | `server.url` + `allowNavigation` (+ `SERVER` trong `www/offline.html`, `www/index.html`) + `android:host` trong `.github/workflows/android.yml` **+ `native/Endpoint.java`** (xem ghi chú đầu file đó — đổi server mà quên sửa Endpoint.java thì app vẫn chạy bình thường, chỉ mất tính năng giữ đăng nhập lúc tải tệp) |
| Màn hình khi mất mạng / máy chủ lỗi | `www/offline.html` |
| Màn hình mở app (logo → sóng gradient tràn màn → chữ zFamily → mảng gradient trượt xuống) | `native/SplashOverlay.java` (chữ, màu, cỡ, nhịp, `SPEED` — khối "chỉnh ở đây" ở đầu file) |
| Chữ Z trong splash | thay `native/splash_z.png` (mặt nạ trắng, nền trong suốt; hiện tại cắt từ `assets/icon-only.png`). Thiếu file thì splash tự vẽ chữ z bằng font |
| Tính năng native (ẩn thanh trạng thái, tai thỏ, tải tệp) | `native/MainActivity.java` |
| GIF / hình dán từ bàn phím | `native/ZFWebView.java` + `native/bridge_layout_main.xml` |

## Tính năng
- **Ẩn thanh trạng thái / tai thỏ**: bật trong zFamily → Cài đặt → Điện thoại (cầu nối `window.ZFNative`).
- **Quyền xin khi dùng tới, không xin dồn lúc mở app**: camera/mic/vị trí hiện khi trang gọi tới (Capacitor tự hỏi); nhắc bật GPS chỉ khi lấy vị trí lỗi; quyền thông báo (Android 13+) hiện khi web gọi `ZFNative.requestNotifications()` hoặc `Notification.requestPermission()`; Bluetooth chỉ hỏi khi đang cắm tai nghe/loa BT lúc dùng mic; quyền lưu tệp (Android 9-) hỏi lúc bấm tải. Ảnh/video chọn qua bộ chọn của hệ thống nên không cần xin quyền.
- **Tải tệp** về thư mục Tải xuống (kèm thông báo), giữ phiên đăng nhập — nhưng CHỈ gửi cookie phiên đăng nhập nếu trang đang mở đúng là máy chủ thật (so khớp với `native/Endpoint.java`, địa chỉ ở đó được giấu dạng rối chứ không nằm thẳng chữ trong file .java/.smali). Sửa `capacitor.config.json` trỏ app sang máy chủ khác rồi cài đè thì app vẫn mở, chỉ là không tự gửi cookie sang chỗ lạ nữa. Chưa hỗ trợ liên kết `blob:`/`data:`.
- **Trang mất kết nối**: tự kiểm tra mạng + máy chủ, tự thử lại (6→10→15→25→40 giây), mở lại zFamily ngay khi có mạng. Có hiệu ứng vào/ra, huy hiệu trạng thái trên logo và thanh đếm ngược.
- **Chống lặp tải liên tục**: nếu máy chủ trả lỗi HTTP (502/503…) khiến app bị đẩy về trang này ngay sau khi mở, trang chờ giãn dần 8→15→30→60 giây thay vì tự mở lại ngay (trước đây gây vòng lặp "Đã kết nối → Đang mở → …").
- **Splash mở app**: nền tối → logo mèo + Z (ô bo góc gradient trắng→xám→đen) hiện dần → phồng nhẹ → sóng gradient tràn kín màn → logo thu nhỏ, trượt sang trái → "Family" hiện từng ký tự cạnh logo → giữ tới khi trang web tải xong (tối thiểu ~5,3 giây, tối đa 9 giây) → mảng gradient (mép võng + dải sáng) trượt xuống, chữ kéo vệt mờ theo → lộ trang. Từ lúc lộ trang trở đi là do web/server lo. Đổi nhanh/chậm: `SPEED` trong `SplashOverlay.java`.
- **Gõ tiếng Việt / chữ có dấu**: `MainActivity.java` không còn đụng cửa sổ / chèn JS liên tục khi đang gõ (làm bộ gõ Telex/VNI bị khởi động lại), và có `IME_SHIM` chặn script trang ghi đè `value` giữa lúc đang soạn chữ. Muốn bỏ lưới an toàn này: xoá dòng `wv.evaluateJavascript(IME_SHIM, null);`.
- **GIF / hình dán từ bàn phím (Gboard…)**: `ZFWebView` khai báo loại ảnh ô nhập nhận được nên nút Hình dán / GIF của bàn phím sáng lên (trước đó báo "Ứng dụng này không hỗ trợ Hình dán ở đây"). Ảnh bàn phím gửi được đọc (tối đa 12 MB) rồi chuyển cho web qua `ChatKb.fromNative(...)`. Cần server từ v50.57 trở lên.
- **Chữ ký cố định** (`native/debug.keystore`, khoá debug công khai): các bản build cài đè lên nhau được. Lần đầu sau khi đổi sang bản này phải **gỡ bản cũ** một lần (vì bản cũ ký bằng khoá ngẫu nhiên của CI).
- Cache Gradle, tên APK `zFamily-v<version>-build<số>.apk`, tự huỷ lần chạy cũ khi chạy trùng.

> Đây là bản **debug** (chỉ để cài trực tiếp). Muốn lên Google Play cần bản release ký bằng khoá riêng — chưa làm.
