# zFamily — app native (Rust + Slint)

Thay thế bản Capacitor/WebView cũ (v26). **Không còn WebView, không còn JS/React**: giao diện vẽ bằng GPU từ file `ui/app.slint`,
logic là Rust, và app chỉ nói chuyện với máy chủ qua **HTTPS** (REST + SSE). Cùng `appId` + cùng `debug.keystore` với v26 → cài đè được bản cũ.

> **Cho Claude / người tiếp quản:** đọc `.Claude/Readme.md` trước — ghi rõ chỗ đã sửa, chỗ không nên sửa, ma trận tính năng so với máy chủ và lộ trình.

## v45 (2.16.0) — P4 (phần 1): Cài đặt → Riêng tư
Máy chủ giữ nguyên **zfamily-v49_95**. Tab **Cài đặt** có hàng **Riêng tư** → bảng 7 dòng, chạm 1 dòng = đổi (máy chủ chốt quyền, app chỉ hiện + đổi; lỗi máy chủ hiện nguyên văn):
- **Hiện trạng thái hoạt động** · **Báo "Đã xem"** · **Báo "đang soạn tin"** · **Hiện khi người khác tìm / gợi ý** · **Nhận lời mời kết bạn** (bật/tắt)
- **Ai được nhắn tin** (Mọi người ↔ Chỉ bạn bè) · **Ai được gọi cho tôi** (Mọi người → Chỉ bạn bè → Không ai)
- Code: `src/privacy.rs` (MỚI, luật + chữ, thuần `std`, 7 test) · `src/app/privacy.rs` (MỚI, gọi `GET /api/prefs/me` + `POST /api/prefs/set`) · `social.rs` (`sheet_ctx = "prv"`) · `ui/app.slint` (`open-privacy` + 1 hàng).
- Vẫn để lại (P3): @ chọn người (13), @ tô màu/gửi (14), Markdown vẽ trong bong bóng (16–17), kiểm thử tổng + tài liệu (20).
- **CHƯA biên dịch**: môi trường soạn bản này không có `cargo`/`rustc` → mới rà tay. Chạy `cargo check --lib` trước tiên; lỗi nhỏ có thể còn — gửi log là sửa.

## v42 (2.13.0) — P3 (mục 2, nốt): panel Thông tin nhóm đủ bộ
Máy chủ giữ nguyên **zfamily-v49_95** (không cần đổi gì bên máy chủ). Mọi tính năng dưới đây nằm trong panel Thông tin nhóm (chạm avatar/tên ở đầu khung chat nhóm); quyền do máy chủ quyết, app chỉ ẩn nút và hiện nguyên văn lỗi của máy chủ.
- **Ảnh nhóm**: nút *Đổi ảnh* (chủ/phó nhóm, hoặc mọi người nếu `editInfo = all`) → chọn ảnh → app cắt giữa 256×256, nén JPEG (PNG nếu có nền trong suốt; GIF giữ nguyên ≤ 2 MB) → `conv/avatar` (data URL). *Xoá ảnh nhóm* nằm trong cùng bảng chọn.
- **Người bị chặn + gỡ chặn**: mục *ĐÃ BỊ CHẶN KHỎI NHÓM* (máy chủ chỉ gửi danh sách cho **chủ nhóm**) → chạm → *Xem hồ sơ · Gỡ chặn khỏi nhóm* (`conv/unban`).
- **AI trong nhóm** (chỉ chủ nhóm): hàng *Trợ lý AI* → *Mời AI vào nhóm* · *Cho AI rời nhóm* · *Xoá AI vĩnh viễn* (có xác nhận) · *Gỡ chặn AI* (`conv/ai/invite|remove|unblock`). Máy chủ còn đòi tài khoản **owner** để mời AI — nếu không phải owner, câu lỗi của máy chủ hiện lên.
- **Biệt danh**: chạm 1 thành viên → *Đặt biệt danh* (≤ 40 ký tự, để trống = xoá; cả nhóm cùng thấy) → `conv/nickname`. Trong panel biệt danh hiện thay tên, tên thật xuống dòng phụ.
- **Nền chat** (chủ/phó nhóm hoặc theo `editInfo`): hàng *Nền đoạn chat* → 8 ô màu sẵn có · *Chọn ảnh từ máy* (thu nhỏ cạnh dài ≤ 1280, JPEG) · *Gỡ nền* (`conv/theme`). **Khung chat vẽ nền màu sẵn có** (tông giữa của dải màu ở web); **nền ảnh chưa vẽ trong khung chat** (đổi/gỡ được ở panel, web vẫn hiện).
- **Tin tự huỷ**: *Tắt · 1 giờ · 1 ngày · 7 ngày* (`conv/disappear`; chỉ áp cho tin gửi SAU khi bật — máy chủ xoá).
- **Tắt thông báo** (riêng từng người): *1 giờ · 8 giờ · 24 giờ · 7 ngày · cho đến khi bật lại* (`conv/prefs {mute}`); đang tắt thì **app cũng không bắn thông báo hệ thống** cho đoạn đó (`extras::notify_message`).
- **Ghim tin**: giữ 1 tin trong khung chat → *Ghim tin nhắn / Bỏ ghim* (cả chat 1-1 lẫn nhóm; tối đa 20) · panel có mục *TIN ĐÃ GHIM* (chạm → *Bỏ ghim*). Nội dung ghim lấy từ các tin đang tải; tin cũ chưa tải hiện "Tin nhắn đã ghim".
- **Báo cáo**: *Báo cáo nhóm* (cuối panel) hoặc chạm 1 thành viên → *Báo cáo* → chọn lý do (Spam · Quấy rối · Không phù hợp · Lừa đảo · Khác) → mô tả thêm (không bắt buộc, ≤ 500) → `conv/report`.
- Code: `src/app/groupmore.rs` (MỚI), `groupinfo.rs` (nối vào `sync` / `on_sheet` / `wire`, `act`/`confirm`/`open_sheet` thành `pub(super)`), `chatops.rs` (ghim ở menu giữ tin), `extras.rs` (không thông báo khi đang tắt), `app.rs` (`render_head` vẽ nền), `model.rs` (`Conv` thêm `nicknames/pinned/theme/prefs/disappear/ai/ai_blocked` + hàm `nickname_of/is_muted/…`), `ui/app.slint` (`InfoRow`, `InfoCaption`, `PinRow`, `ThemeSwatch`, lớp phủ chọn nền + ô nhập chữ trong `GroupInfoPage`).
- **Chưa làm (cố ý, để bản sau):** panel cho chat **1-1** (chạm tiêu đề vẫn mở hồ sơ người kia → biệt danh/nền/tự huỷ/tắt thông báo ở chat 1-1 chưa có chỗ bấm) · hiện biệt danh trong bong bóng chat · vẽ nền ảnh trong khung chat · nhảy tới tin đã ghim · ẩn "Đã xem"/"đang nhập" theo đoạn (`conv/prefs hideSeen|hideTyping`).
- **CHƯA biên dịch**: môi trường soạn bản này không có `cargo`/`rustc`/`slint-compiler` và không có mạng → mới rà tay (cân ngoặc, đối chiếu mọi `set_gi_*`/`on_gi_*` với `app.slint`, đối chiếu 11 route với `chat-manage.js`, `tools/route-diff.js`). Chạy `cargo check --lib` trước tiên; lỗi nhỏ (kiểu/mượn/tên thuộc tính Slint) có thể còn — gửi log là sửa.

## v41 (2.12.0) — P3 (mục 2): Thông tin nhóm + tin hệ thống bằng chữ
- **Panel Thông tin nhóm** — chạm avatar/tên ở đầu khung chat nhóm (chat 1-1: mở hồ sơ người kia). Gồm: **đổi tên nhóm** (≤ 60 ký tự, ô tự cắt), danh sách thành viên có nhãn *Chủ nhóm / Phó nhóm / Bạn*, **thêm thành viên** (dùng lại màn chọn bạn của "Tạo nhóm", tự bỏ người đã trong nhóm/đã bị chặn), chạm 1 thành viên → *Xem hồ sơ · Bổ nhiệm/Gỡ phó nhóm · Chuyển quyền chủ nhóm · Xoá khỏi nhóm · Xoá và chặn vĩnh viễn* (hiện đúng theo vai trò của mình; thao tác nặng có bảng xác nhận), 3 công tắc **quyền nhóm** (ai được đổi tên/ảnh · nhắn tin · thêm người — chỉ chủ/phó nhóm thấy), **Rời nhóm**, **Giải tán nhóm** (chỉ chủ nhóm). Quyền do máy chủ quyết; app chỉ ẩn nút, lỗi máy chủ hiện nguyên văn (toast). Code: `src/app/groupinfo.rs` (MỚI), `GroupInfoPage` trong `ui/app.slint`; `src/app/groups.rs` thêm chế độ `add`.
- **Tin hệ thống thành chữ thật**: trước đây mọi tin hệ thống đều hiện "Thông báo hệ thống". Giờ hiện "A đã thêm B vào nhóm", "Bạn đã đổi tên nhóm thành “…”", "C đã rời nhóm"… (cả trong khung chat lẫn dòng xem trước ở danh sách) — `groupinfo::system_text`.
- Model: `Conv` có thêm `owner/admins/settings/banned`, `LastMsg` có `system`.
- `ActionSheet`: tiêu đề cho xuống dòng (bảng xác nhận có câu dài), cao thêm 20px.
- Đồng bộ phiên bản: `Cargo.toml` / `build.gradle.kts` / `Cargo.lock` = 2.12.0 (v40 ghi 2.11.0 trong README nhưng quên đổi file cấu hình).
- **CHƯA biên dịch**: môi trường soạn bản này không có crates (không tải được slint/serde/ureq) → mới kiểm cú pháp Rust bằng `rustfmt` và rà tay kiểu/mượn/quyền truy cập; `app.slint` rà tay theo khuôn `GroupCreatePage`. Lần `cargo check` đầu có thể còn lỗi nhỏ — gửi log là sửa.
- **v43:** đã làm tải tệp (thư mục `zfamily/downloads` trong app + xuất ra Tải xuống, chặn tin nhắn thoại) và gửi tệp > 90 MB chia khối. **P3 còn lại:** trích dẫn story/ghi chú, @, markdown (xem `.Claude/Readme.md` mục 4a000).

## v40 (2.11.0) — Ghi chú chặn hẳn 280 ký tự + P3 (mục 1): Tạo nhóm
- **Ghi chú chặn hẳn ≤ 280 ký tự** (trước đây dán chữ dài vẫn lọt vì ô nhập không giới hạn, rồi bị cắt ngầm): ô nhập tự cắt phần dư khi gõ/dán (`note_changed` trong `src/app/me.rs`), có bộ đếm N/280 và báo lỗi; bấm Đăng quá 280 thì từ chối. **Máy chủ** (`Server/Status/status.js`, đi kèm zip server) cũng từ chối 400 thay vì cắt ngầm, body > 64 KB trả 413.
- **Tạo nhóm chat** (nút "+ Nhóm" ở đầu tab Chat): đặt tên (≤ 60 ký tự, ô tự cắt), chọn bạn bè, `POST /api/chat/conversations/group`, xong mở luôn đoạn chat nhóm. Code: `src/app/groups.rs` + `GroupCreatePage` trong `ui/app.slint`. Máy chủ chỉ cho mời BẠN BÈ; lỗi của máy chủ hiện nguyên văn.
- **Sửa lỗi build của v39:** `NotePage` dùng `Chip` trước khi `Chip` được khai báo (Slint báo "Unknown element"); đã dời `Chip` lên trước.
- **Đã kiểm tra:** `cargo check --lib` **qua, 0 lỗi** (Rust 1.97) · `ui/app.slint` biên dịch qua bằng slint-ui · máy chủ: `node --check` + thử 281 ký tự / 281 emoji / 200 KB đều bị chặn. **Chưa:** chạy giao diện thật, build APK.
- Avatar trong danh sách chọn bạn có thể hiện chữ cái đầu cho tới khi ảnh tải xong.
- **P3 còn lại:** (đã làm panel Thông tin ở v41) trích dẫn story/ghi chú, @, markdown, tải tệp, chia khối > 90 MB.

## v39 (2.10.0) — Hồ sơ của mình + Ghi chú (P2)
- **Sửa hồ sơ** (Cài đặt → Hồ sơ của tôi → Sửa hồ sơ): tên hiển thị, đại từ, giới thiệu, đổi/xoá ảnh đại diện + banner, 9 ô màu banner. Code: `src/app/me.rs`.
- **Ghi chú**: đăng (≤280 ký tự, tự xoá 1h–3 ngày, quyền xem Mọi người/Bạn bè/Chỉ mình tôi), xoá, xem **ai đã xem**. Chưa có: gắn nhạc, thả cảm xúc ghi chú người khác.
- **CHƯA biên dịch thử** — xem `.Claude/Readme.md` mục 8.

## v38 (2.9.0) — sửa trạng thái "luôn Bận" + công cụ đối chiếu route
- App giờ báo `POST /api/presence/active` (khi SSE mở, khi lên/xuống nền, mỗi 25 giây) → bạn bè thấy **Trực tuyến** khi đang mở app, **Bận** khi rời app, **Ngoại tuyến** khi đóng/mất mạng. Trước đây luôn Bận. Code: `src/app/presence.rs`.
- `tools/route-diff.js`: `node tools/route-diff.js <thư-mục-server>` liệt kê route máy chủ mà app chưa gọi.
- **CHƯA biên dịch thử** (môi trường soạn không có cargo) — xem `.Claude/Readme.md` mục 8.

## Kiến trúc
| File | Việc |
|---|---|
| `ui/app.slint` | Toàn bộ giao diện (đăng nhập, danh sách chat, khung chat, cài đặt). Màu lấy từ `dashboard.css` của web (đen `#020202` / trắng `#f6f6f6`, 1 màu nhấn, nút bo viên thuốc) |
| `src/api.rs` | Client HTTPS. `https_only(true)`, TLS = rustls (không OpenSSL). Giữ cookie `zf_session`, chỉ gửi tới đúng `BASE_URL` |
| `src/app.rs` | Nối UI ↔ API, luồng nền, realtime SSE (`/api/chat/stream`), tự nối lại 1→15 giây |
| `src/apierr.rs` | Kiểu lỗi mạng (`ApiErr`) |
| `src/blob.rs` | Nội dung tải về: ≤ 16 MB giữ RAM, lớn hơn tự đổ xuống tệp tạm trên đĩa; có tiến độ + huỷ; tự xoá tệp tạm |
| `src/imgload.rs` | Giải mã ảnh có kiểm soát (đọc kích thước trước → giới hạn điểm ảnh/RAM → thu nhỏ ngay), bắt panic của bộ giải mã |
| `src/imgerr.rs` | `ImgErr`: lý do cụ thể khi không xem được ảnh (tiếng Việt) + nhận diện sơ định dạng (HEIC, AVIF, TIFF, SVG, HTML…) |
| `src/model.rs` | Kiểu JSON của server (mọi trường tuỳ chọn → server thêm/bớt trường không làm app vỡ) |
| `src/store.rs` | Lưu token + sáng/tối trong thư mục riêng của app (ghi nguyên tử) |
| `src/config.rs` | `BASE_URL` (bắt buộc `https://`), `APP_KEY` |
| `Cargo.toml` | Phụ thuộc + khối `[package.metadata.android]` (cargo-apk): tên gói, icon, `uses_cleartext_traffic = false` |

Về "không dùng HTTP": ba lớp chặn — `BASE_URL` phải `https://` (assert lúc khởi động), `ureq` bật `https_only`, và Android bị cấm cleartext ở manifest.

## Mới ở v2.1.1 (v29) — xem ảnh tới 1 GB
- **Bỏ trần 6 MB.** Trần cũ chỉ là mức bảo vệ RAM do bản v28 tự đặt (không phải giới hạn của máy chủ) và còn có lỗi: nó *cắt cụt* tệp rồi để bộ giải mã tự báo lỗi không rõ lý do. Giờ: đọc theo khối, **> 16 MB tự đổ xuống đĩa** (RAM không phải chứa nguyên tệp), từ chối sớm nếu `Content-Length` > **1 GB** (`MAX_BYTES` trong `imgerr.rs`).
- **Xem ảnh gốc**: khung xem tải ảnh gốc (`FULL_PREFIX` = `/api/chat/image/` trong `app.rs` — nếu máy chủ dùng đường khác thì sửa ở đó; sai đường thì app tự rơi về bản thu nhỏ). Hiện **% tiến độ**; đóng khung là **huỷ tải ngay**.
- **Lý do lỗi cụ thể**, hiện trong ô ảnh và khung xem: ảnh nặng quá 1 GB · độ phân giải quá cao (> 80 MP, `MAX_PIXELS`) · định dạng HEIC/AVIF/TIFF… chưa hỗ trợ · máy chủ trả về trang lỗi thay vì ảnh · tệp hỏng/tải thiếu · thiếu RAM · ảnh đã bị xoá (404/410) · không có quyền (403) · mất mạng · hết dung lượng ghi tệp tạm · phiên hết hạn.
- Ảnh gốc không mở nổi nhưng bản thu nhỏ của máy chủ mở được → hiện bản thu nhỏ kèm ghi chú lý do.
- Ảnh xem trước nặng > 32 MB không tự tải (chạm mới tải).
- `panic = "unwind"` (trước là `abort`): tệp ảnh hỏng làm bộ giải mã panic thì app báo "ảnh hỏng" chứ không sập.
- `dev/harness/`: 14 test thuần Rust (không cần Slint/mạng) cho phần tải xuống đĩa, giới hạn, huỷ, dọn tệp tạm, lý do lỗi.

## Mới ở v2.1 (v28)
- **Ảnh trong khung chat**: ô vuông 220 px, nhiều ảnh hiện ảnh đầu + nhãn `+N`; chạm để xem ảnh lớn (giải mã tới 1600 px, đóng là trả RAM). Bộ nhớ đệm giới hạn 40 ảnh, chỉ tự tải 24 tin có ảnh gần nhất; ảnh tải xong chỉ cập nhật đúng hàng đó (không dựng lại danh sách, không giật cuộn).
- Video/tệp trong chat hiện nhãn đúng số lượng (chưa phát được); ảnh xem-một-lần hết hạn có nhãn riêng.
- **Splash động** port từ `SplashOverlay.java` của v26 sang Slint (logo → sóng gradient → z + Family → trượt xuống khi sẵn sàng). Nhịp tổng chỉnh ở `total` trong component `Splash` (mặc định 2,4 giây; bản v26 là ~5,3 giây).

## Đã có (v2.0)
Đăng nhập (giữ phiên, tự vào lại) · danh sách đoạn chat (avatar, ghim, chưa đọc, chấm online, giờ) · khung chat (tin mới realtime, trả lời/cảm xúc/sửa/thu hồi hiển thị, "Đã xem", ngăn cách ngày, nhóm hiện tên người gửi) · gửi tin chữ (lỗi thì trả lại chữ đã gõ) · sáng/tối · đăng xuất · mất mạng thì tự chờ + nối lại.

## CHƯA có (nói thẳng — web còn rất nhiều thứ)
(Story, Feed, Hồ sơ, Bạn bè đã có từ v31–v33, xem các mục bên dưới) · AI (chọn model, ghi chú) · Nhạc · Thông báo/chuông · **gửi ảnh/video/tệp từ app (chưa có nút đính kèm)** · **video/tệp/thoại trong chat** (ảnh đã có từ v2.1; còn lại chỉ hiện nhãn) · gọi thoại/video · đăng nhập bằng vân tay (tài khoản bắt buộc vân tay sẽ báo lỗi rõ) · emoji màu (đang dùng renderer mặc định, có thể ra ô vuông) · thông báo đẩy khi app đóng.
Làm tiếp theo thứ tự: Story → Feed → Hồ sơ → cuộc gọi. Mỗi mục là 1 màn `.slint` + 1 nhóm hàm gọi API tương ứng trong `app.rs` (cùng khuôn với phần chat).

## CHƯA ĐƯỢC BIÊN DỊCH THỬ
Bản này viết trong môi trường **không tải được crate (Slint, ureq, image)** → chưa từng chạy `cargo build` đầy đủ. **Đã chạy thật:** 14 test của `dev/harness` (blob/imgerr/apierr/fmt). **Chưa biên dịch:** `app.rs`, `imgload.rs`, `api.rs`, `app.slint`. Đã kiểm tra được: YAML CI, TOML, cân ngoặc, và patch server (`node --check` + `patch --dry-run`). Chưa kiểm tra được: Rust + Slint có biên dịch không, cargo-apk có nhận hết khoá trong `Cargo.toml` không. Lần chạy đầu trên máy/CI nhiều khả năng còn vài lỗi biên dịch nhỏ — gửi log lỗi cho t là sửa được ngay. Nếu cargo-apk báo khoá lạ (`theme`, `uses_cleartext_traffic`, `window_soft_input_mode`…), xoá đúng dòng đó.

## Build
**Chạy thử trên máy tính** (nhanh nhất để thấy UI): cài Rust → `cargo run` (cửa sổ desktop, dữ liệu ở `./zfamily-data`).

**APK qua GitHub Actions** (từ v32: cargo-ndk + Gradle, xem `.github/workflows/android.yml`): đẩy repo lên GitHub → Actions → *Build Android APK (Rust)* → Run workflow → lấy APK ở Artifacts. Push tag `v2.0.1` thì APK đính vào Releases.

**APK trên máy**: Rust + `rustup target add aarch64-linux-android`, Android SDK 34 + NDK, `cargo install cargo-apk --locked`, đặt `ANDROID_HOME`, `ANDROID_NDK_ROOT`, `CC_aarch64_linux_android` (clang của NDK) → `cargo apk build --release --lib`. APK ở `target/release/apk/zFamily.apk`.

Lần đầu cài đè bản v26: nếu Android báo xung đột chữ ký thì gỡ bản cũ một lần (CI v26 từng ký bằng khoá khác trước khi dùng `debug.keystore`).

## Đăng nhập khi máy chủ bật Turnstile
Xem `server-patch/README.md` (1 file JS + 1 biến môi trường `ZF_APP_KEY`). Máy chủ tắt Turnstile thì bỏ qua.

## Muốn đổi gì thì sửa ở đâu
| Muốn đổi | Sửa |
|---|---|
| Địa chỉ máy chủ | `BASE_URL` trong `src/config.rs` (không còn `Endpoint.java` rối, không cần `capacitor.config.json`) |
| Màu / bo góc / bố cục | `ui/app.slint` (khối `Theme` ở đầu file) |
| Icon app | thay `assets/icon-only.png` rồi tạo lại `android_res/mipmap-*/ic_launcher.png` (48/72/96/144/192 px) |
| Tên app / phiên bản | `[package.metadata.android]` trong `Cargo.toml` |
| Vùng tai thỏ | `top-pad` của `MainWindow` (đang 0 vì Android để thanh trạng thái hiện) |

Splash động đã chuyển sang Slint từ v2.1.

## v36 (2.8.0) — Thông báo · Nhạc · AI · tin nhắn thoại · phát video · gọi thoại/video · đa ngôn ngữ (Rust + Java + Kotlin + TypeScript + JS)

Khớp server **zfamily-v49_92**. Làm nốt các phần máy chủ có mà app còn thiếu. AI do **máy chủ** lo — app chỉ có UI (chọn mô hình, sửa prompt, gửi `aiModel`/`aiEffort`).

**Vì sao nhiều ngôn ngữ:** audio / ghi âm / video / thông báo hệ thống / WebRTC là API của Android — viết bằng Rust thuần phải kéo NDK media + libwebrtc (nặng, dễ vỡ). Nên chia việc:

| Ngôn ngữ | File | Việc |
|---|---|---|
| **Rust** | `src/app/extras.rs`, `src/native.rs` | UI + gọi API + logic mọi tính năng mới; `native.rs` là cổng duy nhất sang Java (JNI) |
| **Slint** | `ui/extras.slint`, `ui/theme.slint` | `ListPage` (Thông báo / Nhạc / Mô hình AI), `PromptPage`, `IncomingCall`, `MiniPlayer`, `global Media` |
| **Kotlin** | `MainActivity.kt` | `bridge(op,arg)` (Rust→Java) + `nativeEvent` (Java→Rust), vòng đời, xin quyền thông báo |
| **Java** | `ZfBridge` · `ZfAudio` · `ZfNotify` · `ZfHttp` · `VideoActivity` · `CallActivity` (thư mục `android/app/src/main/java/…`) | phát nhạc/thoại (MediaPlayer), ghi âm (MediaRecorder, AAC), thông báo + chuông cuộc gọi, HTTPS cho màn gọi, phát video, màn gọi (WebView nội bộ) |
| **TypeScript** | `call-web/src/call.ts` → `assets/call/call.js` | bộ máy WebRTC 1-1 đúng giao thức `Server/Call` (offer/answer/candidate qua `/api/call/signal`) |
| **JavaScript** | `assets/call/native.js`, `call-web/test/call-engine.test.js` | cầu `ZfNative` (Promise) bọc đối tượng Java `Zf`; test logic gọi bằng WebRTC giả |

**Tính năng mới**
- **Thông báo**: Cài đặt → Thông báo (số mới ở dòng); danh sách, Đọc hết / Xoá hết, chạm → mở đoạn chat / hồ sơ; realtime `notif_new` / `notif_read`; thông báo hệ thống khi app ở nền (cả tin nhắn mới).
- **Nhạc**: Cài đặt → Nhạc → tìm (`/api/music/search`), nghe thử 30 giây, thanh nhạc nhỏ trên thanh tab (▶/❚❚/✕).
- **AI (chỉ UI)**: đoạn chat `ai:<tên>` có chip "mô hình · mức nỗ lực" → chọn (`/api/ai/models`), nhớ lựa chọn trong máy; Cài đặt → Mô hình AI / Tuỳ chỉnh AI (`/api/ai/prompt`, chỉ owner). Trang Tuỳ chỉnh AI có thêm ô yêu cầu + nút **AI viết** (`POST /api/ai/prompt/assist`, dùng `Api::post_slow` vì AI có thể nghĩ > 25 giây): máy chủ cho AI đọc prompt gốc trước, rồi prompt đang gõ; kết quả chỉ điền vào khung, bấm Lưu mới lưu. (v37 — CHƯA biên dịch thử, cần `cargo build` kiểm tra Slint/Rust.)
- **Tin nhắn thoại**: nút ● cạnh ô soạn (ô trống) → ghi → ↑ gửi (`upload-voice` + `send`); chạm bong bóng để nghe / dừng.
- **Phát video**: chat, Bảng tin, Story — màn phát toàn màn hình (Java `VideoActivity`).
- **Gọi 1-1 thoại/video**: nút "Gọi" / "Video" ở đầu đoạn chat DM; cuộc gọi đến hiện màn nhận/từ chối + chuông + rung (+ thông báo toàn màn hình khi app ở nền).

**Kiểm tra đã chạy thật (môi trường dựng bản này có Rust 1.99 + Slint):** `cargo check` thư viện + bản desktop **qua, 0 lỗi** · khối JNI của `native.rs` type-check riêng với crate `jni` · 14 test `dev/harness` qua (`ZF_TEST_DIR=/tmp/zf-test`) · `tsc` biên dịch `call.ts` · `node call-web/test/call-engine.test.js` qua (3 kịch bản: gọi / nghe nhận offer sớm / kết thúc) · Java biên dịch với android-23 stub: chỉ báo thiếu các API ≥ 24 vốn có ở compileSdk 34.
**CHƯA kiểm tra được:** chạy giao diện thật, Kotlin (không có kotlinc), Gradle/CI, quyền micro/camera trên máy thật, cuộc gọi thật qua mạng (cần TURN nếu 4G đối xứng — server `TURN_*`).

**Còn thiếu so với web:** gọi **nhóm** · gửi vị trí / bản đồ · Thiệp chúc mừng · chuyển tiền · thú cưng · ghi chú (Status) · trạng thái hoạt động thủ công · tệp > 90 MB · sửa bài viết · danh sách chặn · ảnh bìa nhạc (ảnh ở CDN Apple, app chỉ tải từ máy chủ zFamily) · tiếp tục phát nhạc khi app ở nền.

## v35 (2.7.0) — ĐÃ BIÊN DỊCH LẦN ĐẦU + Phần 1: thao tác tin nhắn

**Biên dịch:** v34 trở về trước chưa từng chạy `cargo build`. Bản này đã chạy `cargo check` thật (Rust 1.97, Slint 1.18) cho thư viện và bản desktop — **qua, chỉ còn cảnh báo import thừa**. Các lỗi đã sửa:
`FriendRowView.row` trùng thuộc tính có sẵn của Slint (đổi `fr`) · khối ~87 thuộc tính Feed/Bình luận/Đăng bài/Hồ sơ/Bạn bè nằm nhầm trong `ChatPage` (chuyển về `MainWindow`) ·
`viewport-*` → `content-*` + vòng lặp binding ở các vùng cuộn (`preferred-height`; `bubble-max` theo `root.width`) · `Image` của Slint không `Send` ở 3 chỗ Story (dựng `Image` bên trong `ui_do`) · thiếu `use ComponentHandle` ở `lib.rs`.
**Chưa kiểm tra:** chạy giao diện thật, build APK/Gradle, JNI picker.

**Phần 1 (mới, `src/app/chatops.rs`):** giữ bong bóng 0,45 giây → menu: hàng 7 cảm xúc (`POST /api/chat/react`, chọn lại cùng cảm xúc = gỡ) + **Trả lời** (gửi kèm `replyTo`) + **Sửa** (chỉ tin chữ của mình; `POST /api/chat/edit`) + **Thu hồi** (hỏi lại; `POST /api/chat/delete`, gỡ với mọi người).
Dải "Trả lời … / Đang sửa tin nhắn" trên ô soạn (✕ để bỏ). **Đang nhập…**: app báo `typing` tối đa 3 giây/lần (`stop_typing` khi xoá hết chữ, gửi, thoát chat) và hiện "X đang nhập…" ở tiêu đề khi nhận SSE `typing`.
Chạm ảnh trong bong bóng vẫn mở khung xem (bong bóng giờ có 1 vùng chạm chung).
Còn lại của Chat: thoại, video/tệp phát được, vị trí, thiệp, tệp > 90 MB, trạng thái hoạt động thủ công.

## v34 (2.6.0) — khớp server **zfamily-v49_90** (= v49_89 + nén ảnh phía server)

Server v49.80–49.89 đổi cách lưu (mỗi người một DB) và thêm "Vị trí" trong chat; **API của Story / Feed / Friends / Profile không đổi** nên app dùng nguyên.
Việc app làm thêm cho v49.88: tin nhắn `location` hiện nhãn "📍 Vị trí · lat, lon" / "📍 Đang chia sẻ vị trí trực tiếp (xem trên web)" trong bong bóng, "Vị trí" / "Live Location" ở danh sách chat và ở khung trả lời. Chưa vẽ bản đồ, chưa gửi vị trí từ app.

## v33 (2.5.0) — Bảng tin · Bình luận · Hồ sơ · Bạn bè · ảnh do MÁY CHỦ nén

**Nén ảnh chuyển hết sang máy chủ.** App chỉ nhận diện tệp (byte đầu), dựng ảnh xem trước và tải tệp GỐC lên — không còn thu nhỏ / xoay / nén JPEG / kiểm dung lượng ở `media.rs`.
Máy chủ (**zfamily-v49_90**, file mới `Server/Story/story-prep.js`) xoay EXIF → thu về ≤ 1080 px (Story) / 1280 px (Feed) → JPEG; HEIC/AVIF/TIFF → JPEG;
ảnh đã nhỏ sẵn thì giữ nguyên byte. GIF ≤ 8 MB, video ≤ 20 MB vẫn do máy chủ chặn và trả thông điệp, app hiện nguyên văn.
**Cần cập nhật máy chủ lên v49.90 (bản kèm theo) cùng lúc** — máy chủ cũ vẫn chặn ảnh > 5 MB. Ảnh HEIC cần `npm i heic-convert` ở máy chủ.

Thứ tự tab: **Chat · Bảng tin · Bạn bè · Cài đặt**. Mã mới nằm ở `src/app/social.rs` (module con của `app.rs`) + các component cuối nửa đầu `ui/app.slint`.

| Mới | Ở đâu |
|---|---|
| **Bảng tin** (`GET /api/feed`): lọc Tất cả / Bạn bè, "Tải thêm", ảnh đầu bài (+N), video hiện nhãn, bài chia sẻ, số cảm xúc / bình luận / chia sẻ, realtime SSE `type:"feed"` | tab Bảng tin, `load_feed` |
| **Cảm xúc**: chạm Thích = 👍 / gỡ; nút ☺ mở 7 cảm xúc (`POST /api/feed/react`; gửi chuỗi rỗng để gỡ) | `PostCard`, `ReactSheet`, `toggle_react` |
| **Bình luận**: danh sách, xem thêm, "Xem N phản hồi", trả lời (1 cấp), thích, xoá, gửi | `CommentsSheet`, `open_comments` … |
| **Đăng bài**: chữ + nhiều ảnh / 1 video, chọn Bạn bè / Công khai / Chỉ mình tôi, % tiến độ (`POST /api/feed/create`, khung nhị phân) | `PostComposeOverlay`, `compose_post` |
| **Menu bài viết** (⋯): lưu / bỏ lưu, chia sẻ lên bảng tin, xem trang cá nhân, ẩn, báo cáo, xoá (có hỏi lại) | `ActionSheet`, `handle_sheet` |
| **Hồ sơ** của bất kỳ ai (chạm avatar / tên): banner (ảnh hoặc màu), avatar (viền khi có tin → chạm để xem tin), tên, @user, đại từ, bio, ghi chú, bài viết của họ | `ProfilePage`, `open_profile` |
| Nút quan hệ trên hồ sơ: Kết bạn · Huỷ lời mời · Chấp nhận / Từ chối · Bạn bè (menu: Huỷ kết bạn) · Nhắn tin (mở / tạo đoạn chat riêng) · Chặn / Bỏ chặn · Báo cáo (chọn lý do) | `friend_action` |
| **Bạn bè**: danh sách, lời mời đến / đã gửi (số đỏ trên tab), gợi ý (bạn chung), tìm theo tên đăng nhập; cập nhật realtime (`friend_request/accept/removed`) | tab Bạn bè, `load_friends_blocking` |
| Tên hiển thị của mọi người (`/api/account/names`) dùng cho Story + Feed + Bạn bè | `State.display` |

Cách cập nhật giao diện: danh sách dài **không dựng lại cả model** khi có thay đổi nhỏ — đổi cảm xúc / lưu bài / ảnh tải xong / avatar về chỉ ghi đè đúng hàng (`set_row_data`),
tải thêm thì `push` thêm hàng → đang cuộn không bị giật về đầu.

**Chưa có:** sửa nội dung bài viết · phát video (Feed, Story, chat) · xem ai đã thả cảm xúc · danh sách người đã chặn · Story "Tuỳ chọn" (chọn từng người) ·
AI · Nhạc · Chuông thông báo · gọi thoại / video (WebRTC) · tệp chat > 90 MB · ghi âm tin nhắn thoại.

**CHƯA BIÊN DỊCH THỬ** (môi trường viết bản này không có `cargo`). Phần máy chủ thì đã chạy test thật (`npm run test:storyprep`, 20 ca). Lần build đầu rất có thể còn vài lỗi biên dịch
Rust/Slint ở `social.rs` / `app.slint` (nhiều code mới) — gửi log là sửa ngay.

## v32 (2.4.0) — chọn tệp từ máy · đăng story · cài đặt tin · đính kèm tệp trong chat

**Đổi cách đóng gói APK: cargo-apk → Gradle + cargo-ndk** (thư mục `android/`). Lý do: Android chỉ trả kết quả "chọn tệp"
về `Activity.onActivityResult`, mà NativeActivity thuần (cargo-apk) không có chỗ móc vào đó → cần 1 lớp con Kotlin
(`android/app/src/main/kotlin/org/dzaycrazy/zfamily/MainActivity.kt`). Cùng `applicationId` + `debug.keystore` → cài đè được v26…v31.
Gradle còn là điều kiện để nhét libwebrtc (gọi video) và bộ phát video vào APK sau này. UI/logic vẫn 100% Rust + Slint.

| Mới | Ở đâu |
|---|---|
| Bộ chọn ảnh/video/tệp (Android: JNI ↔ Kotlin; máy tính: đặt `ZF_PICK=đường/tệp1;đường/tệp2` để thử) | `src/picker.rs` + `MainActivity.kt` |
| Nhận diện tệp bằng byte đầu + ảnh xem trước (từ v33 KHÔNG còn nén — máy chủ lo) | `src/media.rs` |
| Tải LÊN có tiến độ (`Api::upload`) + `DELETE` | `src/api.rs` |
| **Đăng story**: nút "+" trên "Tin của bạn" (hoặc "Thêm tin" trong menu ⋯) → xem trước + chú thích + Bạn bè/Mọi người → Đăng | `StoryComposeOverlay`, `compose_*` trong `app.rs` |
| Menu ⋯ trên tin của mình: Thêm tin · đổi ai xem (Bạn bè ↔ Mọi người) · Cài đặt tin · Xoá tin này | `StoryViewerOverlay` |
| **Cài đặt tin** (tab Cài đặt): ai xem mặc định, chấm tin mới, **Tin bạn đã tắt → Bật lại** | `StorySettingsPage` |
| Hết tin của người này → **tự sang người kế tiếp**; **vuốt xuống để đóng** | `story_step`, `StoryViewerOverlay` |
| **Đính kèm trong chat**: nút "+" cạnh ô soạn → chọn nhiều ảnh/video/tệp → gửi chung 1 tin (có % tiến độ) | `attach` / `send_attachments` |

Giới hạn máy chủ áp vào story: ảnh do MÁY CHỦ nén từ v49.90 (trước đó ≤ 5 MB), GIF ≤ 8 MB, video ≤ 20 MB — quá thì máy chủ báo, app hiện nguyên văn.
Chat: tới **90 MB/tệp** (Cloudflare Free cắt request > 100 MB). Tệp lớn hơn cần đường chia khối của máy chủ
(`upload-part` + `upload-finish`) — chưa làm.

**Vẫn CHƯA có:** phát video (story + chat; cần MediaCodec qua JNI — làm chung đợt gọi video), story "Tuỳ chọn" chọn từng người
(cần màn Bạn bè), ảnh HEIC khi đăng story (báo lỗi rõ; đính kèm chat thì gửi nguyên), chọn tệp > 90 MB, ghi âm tin nhắn thoại.

**CHƯA BIÊN DỊCH THỬ** (cùng lý do các bản trước). Rủi ro cao nhất ở bản này là **dây chuyền Gradle/CI mới** và cầu JNI — nếu
`gradle` hoặc `cargo ndk` báo lỗi, gửi log. Kiểm tra nhanh trên máy: nút "+" chat/story phải bật bộ chọn tệp của Android.

## v31 (2.3.0) — Story: xem, cảm xúc, ai đã xem, tắt tin

Tiếp đúng thứ tự đã ghi ở bản trước (Story → Feed → Hồ sơ → gọi). Route đối chiếu trực tiếp với
`Server/Story/story.js` của máy chủ (test1-merged-v49_77) — không đoán field.

- **Dải Story** trên đầu tab Chat (`StoryBubble` trong `app.slint`): avatar bo viền — viền trắng dày = còn tin
  chưa xem, viền mờ = đã xem hết, mờ đi nếu đã "Tắt tin của X"; bong bóng đầu luôn là "Tin của bạn" (dấu "+", bản
  này chưa đăng được, xem bên dưới). Dữ liệu từ `GET /api/story/feed`, dò tin mới qua `GET /api/story/dot` mỗi 25s
  (nhẹ, đúng như ghi chú của máy chủ) — máy chủ không đẩy SSE riêng cho story.
- **Khung xem toàn màn hình** (`StoryViewerOverlay`): thanh tiến độ theo số story của người đó, chạm trái/phải
  để lùi/tới, tự chuyển sau 5 giây/slide (huỷ nếu người dùng tự chạm chuyển slide khác trong lúc chờ), chú thích,
  đầu trang có avatar+tên+giờ. Tin của mình → nút "Người xem" (mở `GET /api/story/viewers`, chỉ chủ story gọi
  được); tin người khác → hàng cảm xúc ❤️😆😮😢😡👍 (`POST /api/story/react`). Menu "⋯" có "Tắt tin của X"
  (`POST /api/story/mute`) và "Báo cáo" (`POST /api/story/report`). Mở story tự gọi `POST /api/story/seen`.
- **Ảnh/GIF tải trực tiếp** từ `/api/story/media/<id>` (story không có `?w=` thu nhỏ như ảnh chat), giải mã tối
  đa 2048 px, trần 120 MB.
- **Video story**: CHƯA phát được (app chưa phát video ở bất kỳ đâu, xem mục "CHƯA có" ở dưới) — chỉ hiện nhãn
  rồi tự qua slide sau 4 giây.

**CHƯA có ở v31 (để cùng đợt với phần đính kèm file chat — cần chung 1 bộ chọn ảnh/video từ máy):** đăng story
mới (nút "+"), đổi quyền xem (`/api/story/audience`), xem lại "Tin bạn đã tắt" (`/api/story/muted`) để bật lại.
Tự chuyển sang story người kế tiếp trong dải khi hết story người hiện tại (giờ chỉ đóng khung) — làm sau nếu
cần. Vuốt xuống để đóng (giờ chỉ có nút ✕).

**CHƯA BIÊN DỊCH THỬ** — cùng lý do bản v30: môi trường viết bản này không có `cargo`/Slint để build thật.
Build qua GitHub Actions hoặc máy có Rust rồi gửi log lỗi là sửa tiếp.

## v30 (2.2.0) — ảnh độ phân giải cao, HEIC/AVIF/TIFF, tải nhanh qua tunnel

- **Không còn tải ảnh gốc 2 lần:** đường `/api/chat/image/<id>` mà bản v29 thử trước là JSON base64 (không phải byte ảnh) nên app tải cả ảnh gốc rồi bỏ, rồi tải lại lần nữa. Đã bỏ (`FULL_PREFIX`).
- **Ô ảnh chat** xin `image-thumb/<id>?w=480&fmt=jpeg` (~30 KB); **khung xem** xin `?w=4096&fmt=jpeg`, hết RAM thì tự xuống `?w=2048`. Máy chủ (v49.75 trở lên, có `sharp`) thu nhỏ + xoay đúng chiều + chuyển **HEIC / AVIF / TIFF → JPEG**, nên ảnh gốc tới 1 GB vẫn xem được mà chỉ tải vài trăm KB.
- Máy chủ chưa cài `sharp`: vẫn trả ảnh gốc như cũ (giải mã được nếu ≤ 80 MP). Lỗi 415/422/503 của máy chủ được hiện nguyên văn lý do (vd. thiếu `heic-convert`).
- Thêm `tiff` vào feature của crate `image` (thuần Rust, không cần thư viện C) làm đường dự phòng khi máy chủ không chuyển đổi.
- Tải ảnh dùng agent riêng, chờ đọc 120 s (trước là 25 s — HEIC lớn máy chủ có thể mất vài chục giây trước khi trả byte đầu).
- **Chưa build:** môi trường mình không có `cargo`, nên mọi thay đổi Rust ở bản này CHƯA biên dịch lần nào — lần build đầu có thể còn lỗi nhỏ, gửi log là mình sửa.
