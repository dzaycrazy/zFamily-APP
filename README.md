# zFamily — app Android (native, không WebView)

App thật bằng Kotlin + Jetpack Compose, lõi Rust, không dùng WebView. Mã ở `Native-App/`, lõi Rust ở `Core/`, tài liệu ở `Docs/` (`API.md`, `ARCHITECTURE.md`). CI: `.github/workflows/android-native.yml`. Tiến độ và việc chưa làm: `Claude/App/Android/Readme.md` ở repo server.

Thông báo và nền (v51.104): thông báo tin nhắn có Trả lời/Đã đọc; cuộc gọi đến có chuông và rung của hệ thống, hiện toàn màn hình khi khoá máy; dịch vụ nền giữ kết nối; màn Cài đặt có miễn tối ưu pin và quyền toàn màn hình. Giới hạn: không có push nên app bị hệ thống giết sẽ không nhận được.

Phần dưới là tài liệu lưu trữ của bản WebView/Capacitor đã gỡ ở v51.104 (`www/`, `capacitor.config.json`, `package.json`, `android.yml` không còn). Từ v51.105 `native/` (Java WebView) cũng đã xoá; chỉ còn `assets/icon-only.png`.

---

# zFamily — app Android (Capacitor)

App bọc `https://zchat.zfamily.cv` (cấu hình ở `capacitor.config.json` → `server.url`). Thư mục `android/` KHÔNG nằm trong repo — CI tự tạo mỗi lần build.

Thư mục này **tự đủ**: đưa nguyên nội dung của nó làm gốc một repo GitHub là build được; server không import gì từ đây và thư mục này không đọc gì bên ngoài. Workflow nằm trong `.github/workflows/` ngay tại đây: `android.yml` (bản WebView/Capacitor, tag `v*`) và `android-native.yml` (lõi Rust `Core/` + app Kotlin `Native-App/`). Tài liệu API: `Docs/API.md`.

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
| Mở app bằng link hồ sơ (quét QR danh thiếp → vào thẳng hồ sơ người đó) | `native/MainActivity.java` (`LINK_HOST`, `profileIdFrom`, `openProfileLink`, `onNewIntent`) + bộ lọc `autoVerify` trong `.github/workflows/android.yml` + máy chủ phải phục vụ `/.well-known/assetlinks.json` có `handle_all_urls` (src/Server/Passkey/passkey.js) |
| GIF / hình dán từ bàn phím | `native/ZFWebView.java` + `native/bridge_layout_main.xml` |
| Chạy nền sau khi thoát app (thời gian, bật/tắt dịch vụ nền) | `native/BgKeepAlive.java` (`WINDOW_MS`, `USE_SERVICE`) + `native/KeepAliveService.java` |
| Tự lưu ảnh / video của tab Camera vào thư viện máy | `native/ZFMediaSaver.java` (+ 4 hàm `saveMedia*` trong `ZFNative` ở `MainActivity.java`) |
| Khay ảnh của chat: đọc ảnh trong máy (lưới ảnh thật, chọn nhiều ảnh) | `native/ZFGallery.java` (+ 6 hàm `gallery*` trong `ZFNative` ở `MainActivity.java`, quyền xem ảnh xin ở `requestGallery()`) |

## Tính năng
- **Ẩn thanh trạng thái / tai thỏ**: bật trong zFamily → Cài đặt → Điện thoại (cầu nối `window.ZFNative`).
- **Quyền xin khi dùng tới, không xin dồn lúc mở app**: camera/mic/vị trí hiện khi trang gọi tới (Capacitor tự hỏi); nhắc bật GPS chỉ khi lấy vị trí lỗi; quyền thông báo (Android 13+) hiện khi web gọi `ZFNative.requestNotifications()` hoặc `Notification.requestPermission()`; Bluetooth chỉ hỏi khi đang cắm tai nghe/loa BT lúc dùng mic; quyền lưu tệp (Android 9-) hỏi lúc bấm tải. Ảnh/video chọn qua bộ chọn của hệ thống nên không cần xin quyền.
- **Chạy nền 5 phút sau khi thoát app** (để mở lại không phải tải lại): thoát bằng nút Home, Back 2 lần, hay tắt màn hình thì app KHÔNG đóng mà ở nền tối đa 5 phút, trang web còn nguyên như lúc thoát. Mở lại trong 5 phút → vào thẳng, không splash, không tải lại. Hết 5 phút không dùng → app tự đóng hẳn (đóng Activity, huỷ WebView, lưu cookie, tắt tiến trình) để trả hết RAM; lần mở sau là mở mới có splash. Vuốt app khỏi danh sách gần đây thì đóng ngay. Đang gọi thoại / phát nhạc lúc hết giờ thì chờ thêm (kiểm tra lại mỗi 1 phút) thay vì ngắt giữa chừng.
  - Trong 5 phút đó có một thông báo im lặng "zFamily đang chạy nền" (Android bắt buộc khi muốn giữ app sống ở nền; tự biến mất khi mở lại hoặc hết giờ). Android 13+ nếu chưa cấp quyền thông báo thì thông báo ẩn nhưng app vẫn được giữ. Không muốn thông báo: `USE_SERVICE = false` trong `BgKeepAlive.java` (vẫn đếm 5 phút, nhưng Android có thể thu hồi app sớm hơn khi máy thiếu RAM).
  - Giảm RAM ở nền: WebView tự chuyển sang trạng thái ẩn khi app ra nền (Chromium ngừng vẽ trang); app xả thêm bộ nhớ đệm trong RAM sau 3 giây, và xả ngay khi hệ thống báo thiếu RAM (`onTrimMemory`). Không giữ bitmap splash. Đo RAM thật trên máy: `adb shell dumpsys meminfo org.dzaycrazy.zfamily` (xem dòng TOTAL PSS; tiến trình render của WebView cũng được tính vào gói này ở mục Settings → Bộ nhớ). Con số phụ thuộc trang đang mở (chat dài, nhiều ảnh thì cao hơn).
  - Tiến trình render của WebView bị hệ thống thu hồi lúc ở nền (hết RAM) → lần mở sau app tự dựng lại (có splash) thay vì báo lỗi / sập.
- **Tự lưu ảnh / video của tab Camera vào thư viện máy** (`Pictures/zFamily`, `Movies/zFamily`; Android 10+ không cần xin quyền, Android 9 trở xuống hỏi quyền lưu tệp lần đầu). Web gửi từng mảnh 1,5 MiB qua `ZFNative.saveMediaBegin/Chunk/End/Abort`; mỗi lúc chỉ giữ 1 mảnh trong RAM, tệp dở bị xoá khi lỗi / đóng app / 10 phút không nhận thêm mảnh. Chỉ nhận `image/*` và `video/*`, tối đa 2 GB/tệp (từ app v38; trước là 120 MB — bitrate camera giờ đo theo máy nên video 60s có thể vài trăm MB), 4 tệp ghi dở cùng lúc. Cần web từ v50.88.
- **Khay ảnh kiểu Messenger — đọc ảnh trong máy** (từ app 1.0.21, cần web v50.97): bấm nút ảnh cạnh nút Sticker trong ô soạn tin → lưới ẢNH THẬT trong máy (mới nhất trước, cuộn tải thêm 60 ảnh / lần), chạm để chọn nhiều ảnh → "Tiếp (N)" → sheet "Đã chọn". Nguồn là MediaStore (thư viện ảnh của máy) qua `ZFNative.galleryState / galleryRequest / galleryList / galleryThumb / galleryInfo / galleryChunk` (`native/ZFGallery.java`). Quyền xin **khi bấm "Cho phép" trong khay**, không xin lúc mở app: Android 13+ `READ_MEDIA_IMAGES`, Android 14+ có thể cấp "một phần" (khay hiện thêm nút **Chọn thêm**), Android 12 trở xuống `READ_EXTERNAL_STORAGE`. Ảnh gốc được kéo từng mảnh 1,5 MiB (không nạp cả tệp vào RAM, tối đa 100 MB / ảnh); hình nhỏ JPEG 320px. Ảnh chỉ nằm trên Google Photos (chưa tải về máy) không có trong thư viện máy → chọn bằng ô **Thư viện** của khay (bộ chọn ảnh của Android, có tab Google Photos). **Bảo mật:** mọi hàm `gallery*` chỉ trả dữ liệu khi trang đang mở đúng là máy chủ thật (`isTrustedOrigin()`); id chỉ nhận chữ số; chỉ đọc. App cũ hơn 1.0.21 / trình duyệt: khay không có lưới ảnh trong máy (vẫn có Chụp ảnh, Thư viện, ảnh đã gửi gần đây).
- **Tải tệp** về thư mục Tải xuống (kèm thông báo), giữ phiên đăng nhập — nhưng CHỈ gửi cookie phiên đăng nhập nếu trang đang mở đúng là máy chủ thật (so khớp với `native/Endpoint.java`, địa chỉ ở đó được giấu dạng rối chứ không nằm thẳng chữ trong file .java/.smali). Sửa `capacitor.config.json` trỏ app sang máy chủ khác rồi cài đè thì app vẫn mở, chỉ là không tự gửi cookie sang chỗ lạ nữa. Chưa hỗ trợ liên kết `blob:`/`data:`.
- **Trang mất kết nối**: tự kiểm tra mạng + máy chủ, tự thử lại (6→10→15→25→40 giây), mở lại zFamily ngay khi có mạng. Có hiệu ứng vào/ra, huy hiệu trạng thái trên logo và thanh đếm ngược.
- **Chống lặp tải liên tục**: nếu máy chủ trả lỗi HTTP (502/503…) khiến app bị đẩy về trang này ngay sau khi mở, trang chờ giãn dần 8→15→30→60 giây thay vì tự mở lại ngay (trước đây gây vòng lặp "Đã kết nối → Đang mở → …").
- **Splash mở app**: nền tối → logo mèo + Z (ô bo góc gradient trắng→xám→đen) hiện dần → phồng nhẹ → sóng gradient tràn kín màn → logo thu nhỏ, trượt sang trái → "Family" hiện từng ký tự cạnh logo → giữ tới khi trang web tải xong (tối thiểu ~5,3 giây, tối đa 9 giây) → mảng gradient (mép võng + dải sáng) trượt xuống, chữ kéo vệt mờ theo → lộ trang. Từ lúc lộ trang trở đi là do web/server lo. Đổi nhanh/chậm: `SPEED` trong `SplashOverlay.java`.
- **Gõ tiếng Việt / chữ có dấu**: `MainActivity.java` không còn đụng cửa sổ / chèn JS liên tục khi đang gõ (làm bộ gõ Telex/VNI bị khởi động lại), và có `IME_SHIM` chặn script trang ghi đè `value` giữa lúc đang soạn chữ. Muốn bỏ lưới an toàn này: xoá dòng `wv.evaluateJavascript(IME_SHIM, null);`.
- **GIF / hình dán từ bàn phím (Gboard…)**: `ZFWebView` khai báo loại ảnh ô nhập nhận được nên nút Hình dán / GIF của bàn phím sáng lên (trước đó báo "Ứng dụng này không hỗ trợ Hình dán ở đây"). Ảnh bàn phím gửi được đọc (tối đa 12 MB) rồi chuyển cho web qua `ChatKb.fromNative(...)`. Cần server từ v50.57 trở lên.
- **Chữ ký cố định** (`native/debug.keystore`, khoá debug công khai): các bản build cài đè lên nhau được. Lần đầu sau khi đổi sang bản này phải **gỡ bản cũ** một lần (vì bản cũ ký bằng khoá ngẫu nhiên của CI).
- Cache Gradle, tên APK `zFamily-v<version>-build<số>.apk`, tự huỷ lần chạy cũ khi chạy trùng.

> Đây là bản **debug** (chỉ để cài trực tiếp). Muốn lên Google Play cần bản release ký bằng khoá riêng — chưa làm.

## Đặt tên phiên bản (alpha / beta)
- **Build thủ công** (Actions → Build Android APK → Run workflow): chọn `channel` = `alpha` / `beta` / `rc` / `stable`; ô `version` để trống thì lấy số trong `package.json` (hậu tố cũ nếu có sẽ bị bỏ). Kết quả, vd: `1.0.17-alpha` → file `zFamily-v1.0.17-alpha-build12.apk`; `stable` → `1.0.17`.
- **Push tag**: `git tag v1.0.17-beta && git push --tags` → APK đúng tên `1.0.17-beta`, Release được đánh dấu Pre-release (tag không hậu tố = bản chính thức).
- `versionName` hiện ở Cài đặt → Ứng dụng là `1.0.17-beta`; `versionCode` = số lần chạy workflow nên luôn tăng, cài đè được.

## Lỗi hình dán / GIF từ bàn phím
App không còn hiện thông báo / ghi log từng bước của đường hình dán (bản v1.0.20 trở đi). Chỉ còn thông báo khi lỗi thật (đọc không được, quá 100 MB, bàn phím không cấp quyền đọc, web chưa nhận được…).

## Hình dán / GIF lớn tới 100 MB
Ảnh từ bàn phím được chép ra tệp tạm (`cache/zfkb/`, tự xoá khi web nhận xong hoặc sau 15 phút), web kéo từng mảnh 1,5 MiB qua `ZFKeyboard.chunk(...)`. Cần máy chủ từ **v50.61**; máy chủ cũ vẫn nhận ảnh ≤ 12 MB, ảnh lớn hơn thì app báo cần cập nhật máy chủ.

## Trang chờ / mất kết nối (`www/offline.html`)
`offline.html` chỉ còn khung trống; giao diện dựng bằng `www/offline.js`, kiểu dáng ở `www/offline.css`. Logo lấy từ `www/icon.png` (do `native/make_icons.py` tạo từ `assets/icon-only.png`) nên đổi icon là trang tự đổi theo. Đổi địa chỉ máy chủ: sửa `SERVER` đầu `offline.js` (và `server.url` trong `capacitor.config.json`).

