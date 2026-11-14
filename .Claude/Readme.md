# .Claude/Readme.md — bản đồ cho Claude (đọc file này TRƯỚC khi sửa app)

> Cập nhật: 14/11/2026 · app **v45 (2.16.0)** · khớp máy chủ **zfamily-v49_95**.
> Mục đích: phiên Claude sau (hoặc người khác) đọc file này là biết **app có gì, thiếu gì, chỗ nào đã sửa, chỗ nào đừng đụng** — không phải đọc lại cả project.
> Máy chủ là *nguồn sự thật*: `CLAUDE.md` của máy chủ dài ~800 KB, **đừng đọc hết** — chạy `grep -n "^## v49" CLAUDE.md` rồi chỉ đọc mục liên quan.

---

## 1. App là gì (1 đoạn)
App Android **native** (không WebView): giao diện **Slint** (vẽ bằng GPU), logic **Rust**, nói chuyện với máy chủ qua **HTTPS** (REST + SSE `/api/chat/stream`). Phiên đăng nhập = cookie `zf_session`. Cài đè được bản cũ vì cùng `applicationId` (`org.dzaycrazy.zfamily`) + cùng `debug.keystore`.

## 2. Ngôn ngữ nào làm việc gì (quy tắc chọn)
Nguyên tắc: **việc nặng / chạy liên tục / đụng bộ nhớ → Rust** (nhanh, ít RAM, không GC). Chỉ dùng ngôn ngữ khác khi **API đó chỉ có ở Android/WebRTC** hoặc khi viết bằng Rust sẽ nặng/dễ vỡ.

| Ngôn ngữ | Nằm ở | Làm gì | Vì sao chọn |
|---|---|---|---|
| **Rust** | `src/**` | mạng (`api.rs`), SSE, JSON, trạng thái (`State`), giải mã ảnh + tải/ghi tệp (`imgload/blob/imgerr`), mọi logic tính năng (`app.rs`, `app/social.rs`, `app/extras.rs`, `app/chatops.rs`, `app/presence.rs`, `app/me.rs`) | nhanh + ít RAM; chạy được cả desktop để thử |
| **Slint** | `ui/*.slint` | toàn bộ giao diện | vẽ GPU, nhẹ hơn WebView |
| **Kotlin** | `android/.../MainActivity.kt` | vòng đời Activity, xin quyền, bộ chọn tệp, cầu Rust↔Java | NativeActivity cần lớp con Kotlin để nhận `onActivityResult` |
| **Java** | `android/.../Zf*.java`, `VideoActivity`, `CallActivity` | phát nhạc/thoại (MediaPlayer), ghi âm, thông báo hệ thống, phát video, màn gọi | API media/notification của Android |
| **TypeScript** | `call-web/src/call.ts` → build ra `android/app/src/main/assets/call/call.js` | bộ máy WebRTC 1-1 (offer/answer/ICE) | WebRTC có sẵn trong WebView; Rust thuần phải kéo libwebrtc (nặng) |
| **JavaScript** | `assets/call/native.js`, `call-web/test/*.test.js`, **`tools/route-diff.js`** | cầu `ZfNative`, test logic gọi, công cụ đối chiếu route | script nhỏ, không cần biên dịch |

**Quy tắc khi thêm tính năng mới:** logic + gọi API + state = **Rust**. Cần API Android (vị trí nền, passkey, FCM…) = **Kotlin/Java** nhưng chỉ làm lớp mỏng, trả kết quả về Rust qua `native.rs`. Không viết logic nghiệp vụ trong Java/Kotlin.

## 3. Quy tắc nhanh + ít RAM (đừng phá)
- Danh sách dài: **không dựng lại cả model** khi đổi nhỏ — dùng `set_row_data` (đổi 1 hàng) hoặc `push` (thêm). Dựng lại cả `VecModel` = giật + tốn RAM.
- Tệp/ảnh: ≤ 16 MB giữ RAM, lớn hơn **đổ xuống đĩa** (`blob.rs`); cache ảnh giới hạn 40 (`IMG_CACHE_MAX`); chỉ tự tải ảnh của 24 tin gần nhất.
- Slint `Image` **không `Send`** → dựng `Image` *bên trong* `ui_do(&w, |ui| …)`, đừng mang qua luồng.
- Mọi việc mạng chạy trên `thread::spawn`; giao diện chỉ nhận kết quả qua `ui_do`. **Không gọi mạng trên luồng UI / luồng JNI.**
- Luồng nền phải tự dừng: đối chiếu `core.sse_gen` (đăng xuất / nối lại → `sse_gen` đổi → luồng thoát). Mẫu: `presence::start_ticker`.
- Không `console`/in log chứa token. Lỗi trả người dùng bằng câu tiếng Việt từ `ApiErr::text()`.

## 4. TRẠNG THÁI SỬA

### 4a000000. SỬA LỖI BUILD v45 — 14/11/2026 · Kotlin: chú thích lồng nhau
Lỗi CI `MainActivity.kt: Expecting a top level declaration / Unresolved reference: nativeOnPicked…` do KDoc của `pick()` chứa `"image/*"` và `"*/*"`. Kotlin cho phép chú thích **lồng nhau** nên chuỗi `/*` bên trong chú thích mở thêm một tầng, `*/` đóng nhầm → nuốt mất đầu hàm `pick()`. Đã đổi sang chú thích `//`. **Đừng viết MIME dạng `image/*` trong `/** … */` ở file `.kt`** (Java thì không sao).
| Việc | File |
|---|---|
| Thay KDoc của `pick()` bằng chú thích `//` không chứa `/*` | `android/app/src/main/kotlin/org/dzaycrazy/zfamily/MainActivity.kt` |

### 4a00000. ĐÃ SỬA ở v45 (2.16.0) — 14/11/2026 · P4 phần 1: Cài đặt → Riêng tư
Máy chủ giữ nguyên **zfamily-v49_95**. Kế hoạch 20 phần của P3 vẫn để lại **13 · 14 · 16 · 17 · 20** (xem 4a0000) — v45 sang P4 (mục 6 lộ trình).
| Việc | File |
|---|---|
| Tab Cài đặt có hàng **Riêng tư** → bảng 7 dòng, chạm 1 dòng = đổi rồi mở lại: Hiện trạng thái hoạt động · Báo "Đã xem" · Báo "đang soạn tin" · Ai được nhắn tin (Mọi người ↔ Chỉ bạn bè) · Ai được gọi (Mọi người → Chỉ bạn bè → Không ai) · Hiện khi người khác tìm/gợi ý · Nhận lời mời kết bạn. Đọc `GET /api/prefs/me`, đổi `POST /api/prefs/set {key,value}`; lỗi → toast câu của máy chủ + mở lại bảng với giá trị cũ. Quyền do MÁY CHỦ chốt (`showSeen/showTyping` ở `chat-manage.js`, `allowMessages` ở `chat.js`, `allowCalls` ở `call.js`, `findable/allowRequests` ở `friends.js`, `showActivity` ở `presence.js`) — app chỉ hiện + đổi | `src/privacy.rs` (MỚI, std-only, 7 test), `src/app/privacy.rs` (MỚI), `src/app/social.rs` (`sheet_ctx = "prv"`), `src/app.rs`, `src/lib.rs`, `ui/app.slint` (`open-privacy` + 1 hàng) |
**CHƯA chạy:** `cargo check --lib` · `app.slint` · test `privacy.rs` (môi trường soạn bản này không có `cargo`/`rustc`) — chạy `cargo check --lib` rồi `cd dev/harness && ZF_TEST_DIR=/tmp/zf-test cargo test` (harness đã thêm `privacy`).
**P4 còn lại:** mức thông báo theo loại (`nt_<loại>`: Báo/Im lặng/Tắt) · danh sách chặn (`friends/blocked`) · phiên & thiết bị (`account/sessions*`, `logout-others`) · sao lưu tin (`prefs/export*`).
**Đa ngôn ngữ: KHÔNG làm ở app** (chủ dự án chốt 14/11/2026) — máy chủ lo ngôn ngữ hiển thị (`Languages/*.json`); app chỉ render phần được giao, KHÔNG viết `tr()` / nạp JSON ngôn ngữ.

### 4a0000. ĐÃ SỬA ở v44 (2.15.0) — 14/11/2026 · P3 các phần DỄ của 11–20: 11 · 12 · 15 · 18 · 19 (+ nền cho 13/14/16/17)
**Kế hoạch 20 phần** — XONG 1–10 (v43) + **11 · 12 · 15 · 18 · 19 (v44)** · CÒN: @ nhắc tên: chọn (13) + tô màu/gửi (14) · Markdown: vẽ trong bong bóng (16) + khối code/liên kết bấm được (17) · kiểm thử tổng + tài liệu (20).
Tiêu chí chọn "dễ trước": logic thuần test được ngay (không cần Slint/APK), hoặc sửa nhỏ có sẵn chỗ để cắm.
| # | Việc | File |
|---|---|---|
| 11 | Tin là LỜI TRẢ LỜI STORY (`storyReply {id, owner, type}`) → khung trích dẫn 2 dòng phía trên bong bóng: "Bạn đã trả lời tin của An" / "An đã trả lời tin của bạn" / "Bình đã trả lời tin của An" + "🖼 Story ảnh" / "🎬 Story video". Câu chữ y hệt web (`chat.storyReplied*`). Chưa vẽ hình story (cần tải `/api/story/media/<id>` + xử lý story hết hạn) | `src/quote.rs` (MỚI, 6 test), `src/model.rs` (`Msg.story_reply`, `story_note_quote`), `src/app.rs` (`render_msgs_inner`) |
| 12 | Tin là LỜI TRẢ LỜI GHI CHÚ (`statusReply {id, owner, text, music?}`) → cùng khung: "… đã trả lời ghi chú của …" + `“chữ ghi chú”  ♪ bài · nghệ sĩ` (chữ cắt 80, bài 60, nghệ sĩ 40) | như trên |
| 15 | **Bộ phân tích markdown kiểu Discord** → cây khối + đoạn chữ có cờ đậm / nghiêng / gạch chân / gạch ngang / code / ẩn / link / @mention. Hỗ trợ `# ## ###` · `-#` · `>` · `>>>` · danh sách `- * 1.` (3 cấp) · khối ``` có tên ngôn ngữ · `[chữ](url)` · link trần · `<url>` · `\*` · `@tên` (chỉ tên nằm trong `msg.mentions` mà máy chủ đã xác thực). Chỉ http/https; cắt 6000 ký tự; không regex, không đệ quy > 4 tầng. Kèm `plain()` (bỏ ký hiệu — cho dòng xem trước / thông báo) và `is_plain()` (đường nhanh cho tin chữ thường). **CHƯA nối vào giao diện** — đó là phần 16–17 | `src/md.rs` (MỚI, 19 test) |
| 18 | **Cài đặt tải**: "Chỉ tải bằng Wi-Fi" (hỏi Java `net_type`; không biết loại mạng → KHÔNG chặn) + "Trần dung lượng mỗi tệp" (Không giới hạn / 50 MB / 100 MB / 500 MB / 1 GB; trần cứng 1 GB của máy chủ vẫn giữ). Mở: **Hồ sơ → Tệp đã tải → nút "Cài đặt"** (bảng chọn, chạm 1 dòng = đổi). Tệp biết cỡ mà vượt trần → báo ngay lúc bấm Tải; cỡ chưa biết (ảnh) → máy chủ báo `Content-Length`, app dừng TRƯỚC khi ghi byte nào, câu báo "Tệp 250 MB vượt trần 100 MB bạn đã đặt". Đang tải dở mà sang 4G → dừng cả hàng đợi, giữ phần dở để tải tiếp. Lưu trong `session.json` (`dl_wifi_only`, `dl_cap_mb`, mặc định tắt / 0 → hành vi cũ không đổi) | `src/dlpolicy.rs` (MỚI, 7 test), `src/store.rs`, `src/app/dl.rs`, `ZfBridge.java` (`net_type`), `AndroidManifest.xml` (`ACCESS_NETWORK_STATE`), `src/native.rs` |
| 19 | **Nút "↓ Tải về" trong khung xem ảnh lớn** (bên trái ✕): tải ảnh GỐC; đang tải → "Đang tải…"; xong → "✓ Mở tệp". Chỉ hiện với ảnh của 1 tin chat tải được (ảnh bảng tin / story / avatar / xem-một-lần / đã thu hồi → ẩn, theo luật `Msg::downloadables`). Hữu ích khi ảnh quá lớn để giải mã: tải gốc rồi mở bằng app khác | `ui/app.slint` (`viewer-dl`, `viewer-download`), `src/app/dl.rs` (`viewer_opened/closed/sync_viewer`), `src/app.rs` |
**Đã chạy thật (môi trường soạn KHÔNG có mạng cho cargo, KHÔNG có Slint):** `rustc --test` riêng từng module chỉ dùng std: `md.rs` 19 · `dlpolicy.rs` 7 · `quote.rs` 6 — tất cả qua. `rustfmt --check` (cú pháp) qua cho mọi file Rust đã sửa.
**CHƯA chạy / CHƯA biên dịch:** `cargo check --lib` (không tải được crate — lỗi kiểu trong `app/dl.rs`, `app.rs`, `model.rs` có thể còn; đã rà tay chữ ký hàm) · `app.slint` (chưa qua `slint-compiler`) · Java `ZfBridge.netType` (chưa qua javac) · APK · mọi thứ trên máy thật. **Việc đầu tiên của phiên sau: `cargo check --lib`, có lỗi thì gửi log.** `md`, `dlpolicy`, `quote` đã được thêm vào harness (`dev/harness/src/main.rs`) nên `cargo test` ở harness chạy luôn các test này.
**Sau khi build, thử tay:** (1) mở ảnh trong chat → thấy nút Tải về → bấm → "Đang tải…" → "✓ Mở tệp" · (2) ảnh trong bảng tin KHÔNG có nút · (3) bật "Chỉ tải bằng Wi-Fi", tắt Wi-Fi bật 4G, bấm tải → có báo, không tải · (4) đặt trần 50 MB, tải video 80 MB → báo vượt trần · (5) trên web trả lời 1 story / 1 ghi chú của bạn → app hiện khung "đã trả lời tin / ghi chú của bạn".
**Vì sao 13 · 14 · 16 · 17 · 20 để sau:** 13 cần ô chọn người khi gõ `@` (UI Slint mới, đụng khung soạn tin); 16–17 cần vẽ chữ nhiều kiểu trong 1 bong bóng — `Text` của Slint chỉ có 1 kiểu cho cả đoạn, phải dựng bằng nhiều `Text` xếp dòng (đụng `MsgItem`/bong bóng, rủi ro cao khi chưa biên dịch được); 14 phụ thuộc 16; 20 (kiểm thử tổng + tài liệu) nên làm cuối khi các phần kia xong. Phần "thông báo @nhắc tên" của 14 thực ra ĐÃ có sẵn: máy chủ ghi chuông loại `mention` và app mở đúng đoạn chat khi chạm (`extras.rs`).

### 4a000. ĐÃ SỬA ở v43 (2.14.0) — 14/11/2026 · P3 "tải tệp" + "chia khối > 90 MB" (10 trong 20 phần của P3 còn lại)
**Kế hoạch 20 phần** — XONG 1–10 (dưới đây) · CÒN 11–20: trích dẫn trả lời Story (11) · trích dẫn Ghi chú (12) · @ nhắc tên: chọn (13) + gửi/tô màu/thông báo (14) · Markdown: bộ phân tích (15) + vẽ trong bong bóng (16) + khối code/liên kết (17) · cài đặt tải (Wi-Fi, trần dung lượng) (18) · nút Tải trong khung xem ảnh (19) · kiểm thử tổng + tài liệu (20).
| # | Việc | File |
|---|---|---|
| 1–2 | Kho tệp đã tải `zfamily/downloads/{images,videos,files}` + `.tmp` + `index.json`; đặt tên không trùng; **thoại KHÔNG BAO GIỜ tải** (`source_path`/`check_source` từ chối `/api/chat/voice/`, `Msg::downloadables()` bỏ `voice`); mp3/m4a gửi dạng TỆP thì tải được | `src/downloads.rs` (std+serde, test trong harness), `src/model.rs` |
| 3 | Tải về đĩa, **tải tiếp được** (Range 206 / 200 / 416), tiến độ, huỷ (xoá phần dở), lỗi mạng giữ phần dở | `Api::download_to` (`src/api.rs`) |
| 4–5 | Java: `open_file` (mở bằng app khác qua `ZfFiles` ContentProvider tự viết — không cần androidx) + `export_download` (Android 10+: MediaStore → `Download/zFamily/`; Android 7–9: cần quyền ghi, `maxSdkVersion=28`) | `android/.../ZfFiles.java`, `ZfBridge.java`, `AndroidManifest.xml`, `src/native.rs` (doc) |
| 6 | Bong bóng: mỗi tệp 1 hàng (ô đuôi · tên · cỡ · Tải/…/Mở), chạm bong bóng = tải/mở; menu giữ tin có **Tải xuống** (ảnh gốc `image-thumb/<id>?orig=1` · video · tệp; nhiều món → bảng chọn / Tải tất cả); tin thoại không có mục này | `ui/app.slint` (`AttRow`, `MsgItem.atts`), `src/app/dl.rs`, `chatops.rs`, `app.rs` |
| 7 | Trang **Hồ sơ → Tệp đã tải** (dùng lại `ListPage`, `ex.mode = "downloads"`): Mở · Lưu vào Tải xuống của máy · Xoá khỏi app · Xoá hết | `src/app/dl.rs`, `extras.rs`, `social.rs` (`sheet_ctx = "dl:<khoá>"`) |
| 8 | Hàng đợi 1 luồng + dải tiến độ "Đang tải i/n …%" + nút Huỷ (huỷ không ảnh hưởng lượt tải mới nhờ `gen`) | `src/app/dl.rs` |
| 9 | Upload chia khối: khối 8 MB, gửi lại khối lỗi (1,2,4,8,15 s), hỏi `upload-status` để chỉ gửi bù khối thiếu, ghép nền + hỏi trạng thái, huỷ → `upload-cancel` | `src/chunkup.rs` (logic thuần, có test), `src/app/chunk.rs` |
| 10 | `send_attachments`: ≤ 90 MB 1 request; > 90 MB tới **1 GB** đi chia khối; dải trạng thái có nút Huỷ | `src/app.rs`, `ui/app.slint` |
Thư mục lưu: `external_data_path()/zfamily/downloads` (không cần quyền; lỗi thì `internal_data_path`), khởi tạo ở `lib.rs::android_main`.
**Đã chạy thật:** `cargo check --lib` (0 lỗi, biên dịch cả `app.slint`) · harness **29 test qua** (15 mới: thư mục, luật thoại, đặt tên/trùng tên, chỉ mục sống sót khi khởi động lại, chỉ mục giả mạo không thoát khỏi kho, Content-Disposition, kế hoạch chia khối, khối thiếu/sai cỡ, giới hạn, mã upload).
**CHƯA chạy thật (cần máy/CI):** build APK (Java `ZfFiles` chưa qua javac vì thiếu android.jar) · tải/ghép thật với máy chủ · MediaStore trên máy thật · mở tệp bằng app khác. `Api::download_to` và `chunk::upload` chưa có test mạng (ureq chỉ HTTPS).
**Còn thiếu của P3:** nút Tải trong khung xem ảnh lớn (phần 19) · tải tiếp phần dở sau khi tắt app (hiện giữ `.part` tối đa 3 ngày nhưng chưa có nút "tiếp tục") · upload chia khối chưa tiếp tục được sau khi tắt app (mã `u` ngẫu nhiên mỗi lần).

### 4a00. ĐÃ SỬA ở v42 (2.13.0) — 13/11/2026 · P3 mục 2 (nốt): panel Thông tin nhóm đủ bộ
| Việc | File | Ghi chú |
|---|---|---|
| **Module mới** | `src/app/groupmore.rs` (MỚI) | `sync_more` (điền `gi-*` mới, gọi từ `groupinfo::sync`) · `on_sheet` (nhận `sheet_ctx = "gi:x:<loại>[:<đối số>]"`: `av` ảnh nhóm, `dis` tự huỷ, `mute`, `ai`, `aiperm`, `pin:<id>`, `ban:<user>`, `rr:<user>` lý do báo cáo) · `wire` (gọi từ `groupinfo::wire`) · `chat_bg` (màu nền khung chat, gọi từ `app.rs::render_head`) · `is_muted` (gọi từ `extras::notify_message`). Ô nhập chữ dùng chung (biệt danh / mô tả báo cáo) giữ việc đang chờ trong `static PROMPT` (`"nick:<user>"` · `"report:<user>:<lý do>"`). |
| Ảnh nhóm / ảnh nền | `groupmore::prepare` + `pick_image` | `picker` → cắt/thu nhỏ → **data URL** (máy chủ nhận JSON, tối đa 4 000 000 ký tự → app chặn ở 3 900 000; GIF ≤ 2 MB). Khác ảnh đại diện (`me.rs`, gửi byte thô). |
| Route dùng | `conv/avatar · unban · ai/invite · ai/remove · ai/unblock · nickname · theme · disappear · prefs · pin · report` | `route-diff` liệt kê chúng ở mục "App gọi nhưng không thấy ở máy chủ" vì máy chủ đăng ký `conv/*` bằng 1 regex (giống `conv/rename` của v41) — bình thường. |
| Model | `src/model.rs` | `Conv` thêm `nicknames/pinned/theme/prefs/disappear/ai/ai_blocked`; hàm `nickname_of`, `muted_until`, `is_muted`, `disappear_secs`, `theme_preset`, `theme_is_image`, `ai_enabled`. |
| Giao diện | `ui/app.slint` | `InfoRow`, `InfoCaption`, `PinRow`, `ThemeSwatch` (khai báo TRƯỚC `GroupInfoPage`); `GroupInfoPage` thêm thuộc tính/callback mới, 2 lớp phủ (chọn nền, ô nhập chữ — ô đặt gần đầu màn để bàn phím không che); `ChatPage` thêm `bg-tint`/`has-bg`; `MainWindow` thêm `gi-*` mới + `chat-bg`/`chat-has-bg`. |
| Ghim tin | `src/app/chatops.rs` | menu giữ tin có *Ghim tin nhắn / Bỏ ghim* (đoạn `group`/`dm`); gọi `conv/pin` trên luồng riêng rồi `load_list`. |
| Tắt thông báo có tác dụng | `src/app/extras.rs` | `notify_message` bỏ qua đoạn đang tắt (`Conv::is_muted`). Chỉ chặn thông báo hệ thống của app; tin vẫn về và vẫn đếm chưa đọc. |
| Biệt danh | `groupinfo::sync` | hàng thành viên hiện biệt danh thay tên (tên thật xuống dòng phụ). **Chưa** hiện trong bong bóng chat. |
| **CHƯA làm** | | panel cho chat 1-1 (hiện chạm tiêu đề → hồ sơ) · biệt danh trong bong bóng · vẽ nền ảnh trong khung chat · nhảy tới tin ghim · `conv/prefs hideSeen|hideTyping`. |

### 4a0. ĐÃ SỬA ở v41 (2.12.0) — 13/11/2026 · P3 mục 2: Thông tin nhóm
| Việc | File | Ghi chú |
|---|---|---|
| **Panel Thông tin nhóm** | `src/app/groupinfo.rs` (MỚI), `ui/app.slint` (`GroupInfoPage`, thuộc tính `gi-*`, struct `GroupMember`, callback `chat-info`) | mở bằng cách chạm tiêu đề `ChatPage` (callback `info`); chat 1-1 → `open_profile` người kia. Đổi tên (`conv/rename`), thêm người (`conv/members/add` qua `groups::show(.., add = true)`), vai trò (`conv/role`), chuyển chủ (`conv/transfer`), xoá/chặn (`conv/members/remove`), quyền nhóm (`conv/settings`), rời/giải tán (`conv/leave|disband`). Bảng thao tác + xác nhận dùng lại `ActionSheet` toàn cục với `sheet_ctx = "gi:u:<user>" / "gi:c:<việc>[:<user>]"`, `social::handle_sheet` chuyển sang `groupinfo::on_sheet`. |
| **Tin hệ thống → chữ** | `groupinfo::system_text`, `app.rs` (`render_msgs_inner`, `preview`) | `Msg.system` / `LastMsg.system` là `{kind, target?, targets?, name?, seconds?, nickname?, auto?}`; liệt kê đủ các `kind` mà `chat-manage.js` sinh ra. |
| `Conv` thêm `owner/admins/settings/banned` + `perm()`/`role_of()` | `src/model.rs` | |
| `groups.rs` có chế độ thêm thành viên | `src/app/groups.rs` | `GroupCreatePage` có thuộc tính `add-mode` (ẩn ô tên, đổi tiêu đề/nút). |
| `render_all` gọi `groupinfo::sync` | `src/app.rs` | panel tự cập nhật khi SSE `conversation_update` → `load_list`. `sync` KHÔNG tự tải avatar (tránh vòng lặp tải-vẽ); `open` tải 1 lần. |
| ~~CHƯA làm trong mục 2~~ | | đã làm ở **v42** (xem 4a00). |

### 4a. ĐÃ SỬA ở v39 (2.10.0) — 13/11/2026 · P2 Hồ sơ của mình + Ghi chú
| Việc | File | Ghi chú |
|---|---|---|
| **Sửa hồ sơ của mình** | `src/app/me.rs` (MỚI), `ui/app.slint` (`EditProfilePage`, thuộc tính `ep-*`) | tên hiển thị / đại từ / giới thiệu (`POST account/profile`, máy chủ tự kiểm độ dài + trùng tên → app hiện nguyên `message`); đổi/xoá ảnh đại diện + banner (`POST/DELETE account/avatar|banner`) — máy chủ KHÔNG thu nhỏ nên app tự cắt giữa + nén JPEG 256×256 / 1200×400 (PNG nếu avatar có nền trong suốt; GIF giữ nguyên nếu ≤ 3 MB / 8 MB); 9 ô màu banner (`account/banner-color`). |
| **Ghi chú (status)** | `src/app/me.rs`, `ui/app.slint` (`NotePage`, thuộc tính `note-*`) | đăng (≤280 ký tự · tự xoá 1h/7h/12h/24h/3 ngày · xem: Mọi người/Bạn bè/Chỉ mình tôi), xoá, **ai đã xem + cảm xúc** (tái dùng `StoryViewersSheet`, thêm thuộc tính `title`). Mỗi người chỉ có 1 ghi chú — đăng mới thay cũ (máy chủ làm). |
| Lối vào | `ProfilePage` (nút **Sửa hồ sơ** / **Ghi chú** khi `is-me`), Cài đặt → **Hồ sơ của tôi** | |
| Mở quyền hàm | `social.rs::load_profile` → `pub(super)`; `media.rs::load` → `pub` | để `me.rs` dùng |
| Phiên bản | `Cargo.toml` (2.10.0, version_code 7), `build.gradle.kts` | |
| **CHƯA làm trong P2** | | gắn nhạc vào ghi chú (`music` của `status/create`); thả cảm xúc ghi chú người khác (`status/react`); đổi username (`account/username`, có cooldown 7 ngày + xác minh); huy hiệu. |

### 4a-cũ. ĐÃ SỬA ở v38 (2.9.0) — 13/11/2026
| Việc | File | Ghi chú |
|---|---|---|
| **Sửa lỗi: mọi người dùng app luôn hiện "Bận"** | `src/app/presence.rs` (MỚI), `src/app.rs` (khai báo `mod presence`, 2 dòng trong `start_sse`), `src/app/extras.rs` (2 nhánh `"fg"`/`"bg"` trong `on_native_event`), `src/native.rs` (chỉ chú thích), `MainActivity.kt` (`onResume`/`onPause` phát `fg`/`bg`) | Nguyên nhân: app mở SSE `?tab=<mã>` nhưng không bao giờ gọi `POST /api/presence/active`; máy chủ mặc định tab có mã là "chưa dùng" ⇒ Bận. Giờ báo khi SSE mở, khi lên/xuống nền, và nhắc mỗi 25 giây. Mở app = Trực tuyến · rời app = Bận · đóng/mất mạng > ~6 giây = Ngoại tuyến. |
| Công cụ đối chiếu route | `tools/route-diff.js` (MỚI) | `node tools/route-diff.js <thư-mục-server> [--md]` → danh sách route máy chủ mà app chưa gọi. Chạy lại sau mỗi đợt để cập nhật mục 5. |
| Phiên bản | `Cargo.toml` (2.9.0, version_code 6), `android/app/build.gradle.kts` (2.9.0) | |

### 4b. ĐÃ SỬA ở các bản trước (tóm tắt — chi tiết ở `README.md`)
v28 ảnh trong chat + splash · v29 ảnh tới 1 GB, lý do lỗi cụ thể · v30 ảnh độ phân giải cao qua `image-thumb` · v31 Story (xem/cảm xúc/tắt tin) · v32 chọn tệp, đăng story, đính kèm chat, **chuyển sang Gradle + cargo-ndk** · v33 Bảng tin/Bình luận/Hồ sơ/Bạn bè · v34 nhãn Vị trí · v35 **biên dịch lần đầu** + thao tác tin nhắn (cảm xúc/trả lời/sửa/thu hồi) + "đang nhập" · v36 thông báo, nhạc, AI (UI), tin nhắn thoại, phát video, gọi 1-1 · v37 nút "AI viết" prompt.

### 4c. KHÔNG NÊN SỬA (an toàn / đã chốt / sản phẩm build)
| Chỗ | Lý do |
|---|---|
| `src/api.rs`: `https_only(true)`, `assert!(base.starts_with("https://"))`, `url()` từ chối địa chỉ lạ, cookie chỉ gửi tới `BASE_URL` | 3 lớp chặn HTTP thường + chống rò cookie. Bỏ = lỗ hổng. |
| `Cargo.toml`: `panic = "unwind"` | Ảnh hỏng làm bộ giải mã panic → app báo "ảnh hỏng". Đổi sang `abort` = app **sập**. |
| `src/blob.rs`, `src/imgload.rs`, `src/imgerr.rs` (ngưỡng `MAX_BYTES` 1 GB, `MAX_PIXELS` 80 MP) | Có 14 test ở `dev/harness`. Sửa phải chạy lại test. |
| `applicationId` `org.dzaycrazy.zfamily` + `debug.keystore` | Đổi = không cài đè được bản cũ (người dùng phải gỡ). |
| `uses_cleartext_traffic = false` (manifest) | Lớp chặn HTTP thứ 3. |
| `android/app/src/main/assets/call/call.js` | **Sản phẩm build** từ `call-web/src/call.ts` (`tsc`). Sửa `.ts`, không sửa tay `.js`. |
| Giao thức gọi trong `call.ts` (`/api/call/*`, SSE `call_*`) | Khớp `Server/Call` của máy chủ. Muốn đổi → đổi máy chủ **trước**, rồi sửa cả 2 phía. |
| `src/native.rs`: tên `op` | Phải khớp `ZfBridge.java` + `MainActivity.kt`. Thêm `op` thì sửa đủ 3 nơi. |
| `Cargo.lock` | Không sửa tay. |
| `server-patch/` | Là patch cho **máy chủ** (Turnstile), không phải code app. |
| `.github/workflows/android.yml` | CI đã chạy Gradle + cargo-ndk; đổi là phải test lại cả dây chuyền. |

### 4d. SỬA CẨN THẬN (dễ vỡ)
- `ui/app.slint` (~4.7k dòng): `ChatPage` và `MainWindow` tách thuộc tính riêng — từ v35 đã từng có ~87 thuộc tính nằm nhầm trong `ChatPage`. Thêm property mới → đặt ở `MainWindow` nếu Rust cần `set_*`.
- Slint 1.x: dùng `content-*` (không phải `viewport-*`); tránh vòng lặp binding ở vùng cuộn (`preferred-height`).
- `struct Core` (`app.rs`): thêm trường → sửa cả chỗ khởi tạo trong `wire()`.
- Tên property Slint trùng thuộc tính có sẵn (vd `row`) → lỗi biên dịch; đặt tên khác (`fr`…).
- `Cargo.toml` mục `[package.metadata.android]` là di sản cargo-apk; CI hiện dùng Gradle — khoá lạ ở đó vô hại nhưng đừng tin là có tác dụng.

## 5. Ma trận tính năng: máy chủ ↔ app (✅ đủ · 🟡 một phần · ❌ chưa có)
Tự sinh danh sách thô bằng `tools/route-diff.js` (13/11/2026: máy chủ 172 route, app phủ 69, chưa phủ 92 — một số route "chưa phủ" là bản cũ đã được route khác thay, xem cột ghi chú).

| Mảng | Trạng thái | App đang có | Còn thiếu (route máy chủ) |
|---|---|---|---|
| Đăng nhập | 🟡 | `/api/login` + cookie + Turnstile (`X-ZF-App`) | đăng ký `register`, vân tay/passkey (`passkey/*`, cần Credential Manager bên Kotlin), `auth/config` |
| Chat DM/nhóm — đọc/gửi | ✅ | danh sách, tin, gửi, sửa, thu hồi, cảm xúc, trả lời, "đang nhập", "đã xem", ảnh (`image-thumb`), thoại, video | — |
| Chat — nâng cao | 🟡 | v40: tạo nhóm · v41: panel Thông tin nhóm (đổi tên, thành viên, vai trò, quyền, rời/giải tán), tin hệ thống bằng chữ · v42: ảnh nhóm, người bị chặn + gỡ chặn, AI trong nhóm, biệt danh, nền (màu), tin tự huỷ, tắt thông báo, ghim, báo cáo | panel cho chat 1-1, nền ảnh + biệt danh trong khung chat, `conv/prefs hideSeen/hideTyping`, tìm tin, @nhắc tên (chọn người + tô màu), markdown kiểu Discord **vẽ trong bong bóng** (bộ phân tích `md.rs` đã xong ở v44; trích dẫn trả lời story/ghi chú bản chữ đã xong ở v44), vòng story trong list (`story-rings`) |
| Chat — đặc biệt | 🟡 | nhãn "📍 Vị trí" | gửi vị trí + vị trí trực tiếp (`location/*`, cần dịch vụ nền Kotlin — xem `docs/ANDROID-APP.md` §2 của máy chủ), Thiệp (`card/send`), chuyển tiền, Thú cưng/streak (`pet`) |
| Chat chính thức zFamily ✓ | 🟡 | model có `official` | vẽ thẻ riêng + huy hiệu ✓ (`account/badges`) |
| Story | ✅ | xem, cảm xúc, ai đã xem, đăng, cài đặt, tắt tin, báo cáo | "Tuỳ chọn" chọn từng người |
| Bảng tin (Feed) | 🟡 | xem, cảm xúc, bình luận, đăng, lưu, chia sẻ, ẩn, báo cáo, xoá | sửa bài (`feed/edit`), ai thả cảm xúc (`feed/reactors`), danh sách chia sẻ (`feed/shares`) |
| Bạn bè | 🟡 | danh sách, lời mời, gợi ý, tìm, chặn | danh sách chặn (`friends/blocked`, `block-status`) |
| Hồ sơ người khác | ✅ | banner, avatar, bio, quan hệ, hành động | — |
| **Hồ sơ của mình** | 🟡 | v39: sửa tên/đại từ/bio, đổi/xoá avatar + banner, màu banner | đổi username (`account/username`), huy hiệu (`account/badge`), đổi mật khẩu/email (`account/update`) |
| **Ghi chú (Status)** | 🟡 | v39: đăng/xoá, thời hạn, quyền xem, ai đã xem | thả cảm xúc ghi chú người khác (`status/react`), kèm nhạc (`music`) |
| **Trạng thái hoạt động** | 🟡 | ✅ tự động Trực tuyến/Bận/Ngoại tuyến (v38) | chọn tay Trực tuyến/Bận/Không làm phiền/Ngoại tuyến (`presence/me|manual|all`) |
| Thông báo | 🟡 | danh sách, đọc hết, xoá hết, thông báo hệ thống khi ở nền | mức theo loại Báo/Im lặng/Tắt (lưu `prefs`) |
| Nhạc | 🟡 | tìm + nghe thử 30 giây | gắn nhạc vào ghi chú (phụ thuộc Ghi chú) |
| AI | ✅ (UI) | chọn mô hình/mức nỗ lực, prompt tuỳ chỉnh, "AI viết" | `admin/ai-config` (chỉ owner) |
| Gọi 1-1 | ✅ | thoại/video, nhận/từ chối, chuông | giữ cuộc gọi khi reload (`call/resume|suspend|active`) — ít cần với app |
| **Gọi nhóm** | ❌ | | `call/group/*` (mesh WebRTC — làm trong `call.ts`) |
| Cài đặt / riêng tư | 🟡 | sáng/tối, đăng xuất, **v45: Riêng tư** (7 công tắc `prefs/me|set`) | mức thông báo theo loại (`nt_*`), phiên & thiết bị (`account/sessions*`, `logout-others`), sao lưu tin (`prefs/export*`) |
| Đa ngôn ngữ | — (máy chủ lo) | app chỉ render; chữ tiếng Việt cứng giữ nguyên | KHÔNG làm ở app — chủ dự án chốt: ngôn ngữ do máy chủ quyết định và lo phần hiển thị |
| Thông báo đẩy khi app đóng | ❌ | | máy chủ chưa có push; cần quyết định FCM hay giữ SSE bằng foreground service |
| Owner/Admin | ❌ | | `official/announce`, `admin/backup|storage`, `owner/uptimes` — làm **cuối** (chỉ owner dùng) |

Route cố ý KHÔNG làm cho app: `upload-image|file|video` (bản JSON base64 cũ — app dùng `upload-raw` nhị phân), `chat/presence` (bản cũ, thay bằng `presence/*`), `*-heartbeat`, `logs`, `stats`, `system`, `cmd`, `security/*`.

## 6. Lộ trình đề xuất (làm từng giai đoạn, mỗi giai đoạn 1 file zip)
1. **P1 — nền tảng trạng thái** *(đã xong lõi ở v38)*: chọn tay trạng thái, huy hiệu ✓, thẻ zFamily chính thức.
2. **P2 — Hồ sơ của mình + Ghi chú (Status)** *(xong ở v39, trừ nhạc + cảm xúc ghi chú người khác; v40: chặn hẳn 280 ký tự)*.
3. **P3 — Chat nâng cao** *(đang làm: XONG tạo nhóm v40 + panel Thông tin nhóm v41 + phần còn lại của panel v42)*: còn trích dẫn story/ghi chú, @, markdown, tải tệp, chia khối >90 MB, panel cho chat 1-1 (mục 4a00).
4. **P4 — Cài đặt & riêng tư**: `prefs`, danh sách chặn, phiên/thiết bị, sao lưu. (Đa ngôn ngữ: máy chủ lo, app không làm.)
5. **P5 — Gọi nhóm + Vị trí + Thiệp + Thú cưng**.
6. **P6 — Bảo mật & hiện diện nền**: vân tay (Kotlin Credential Manager), đăng ký tài khoản, thông báo đẩy.
7. **P7 — Owner/Admin**.
Mỗi giai đoạn: viết Rust trước (logic + API), Slint sau (màn hình), Kotlin/Java chỉ khi bắt buộc.

## 7. Khuôn mẫu thêm 1 tính năng
1. Đọc `CLAUDE.md` máy chủ mục liên quan + **đọc đúng file route** (`Server/<Mảng>/<mảng>.js`) — đừng đoán field.
2. `src/model.rs`: thêm kiểu JSON, mọi trường `Option` (máy chủ thêm/bớt trường không làm app vỡ).
3. `src/app/<mảng>.rs`: hàm gọi API trên luồng nền → `ui_do` cập nhật; khai báo `mod` ở `app.rs`, gắn callback trong `wire()` của module.
4. `ui/*.slint`: màn mới; property để Rust `set_*`; callback để Rust `on_*`.
5. Cập nhật mục 4 + 5 của file này, chạy `node tools/route-diff.js`.

## 8. Kiểm tra — đã chạy gì, CHƯA chạy gì
- Môi trường soạn bản v38 và v39 **không có `cargo`/`rustc`/`slint-compiler`** (chỉ có node + tsc) → **code v38 CHƯA được biên dịch**. Đã rà tay: kiểu dữ liệu, `use`, quyền truy cập trường `Core` từ module con, `json!` mượn tham chiếu. Lần `cargo check` đầu có thể còn lỗi nhỏ — gửi log là sửa.
- Đã chạy thật: `node tools/route-diff.js` (đối chiếu 172 route). Bản v35–v37 từng `cargo check` qua ở môi trường có Rust.
- Lệnh kiểm: `cargo check` (desktop) · `cd dev/harness && ZF_TEST_DIR=/tmp/zf-test cargo test` (14 test) · `cd call-web && npx tsc && node test/call-engine.test.js` · build APK qua GitHub Actions.
- CHƯA thử trên máy thật: trạng thái Bận↔Trực tuyến khi chuyển app / khoá màn hình / nhận cuộc gọi (CallActivity là Activity riêng ⇒ lúc đang gọi sẽ hiện Bận — chủ ý).

## 9. Nhật ký
- **14/11/2026 · v45** — P4 phần 1: Cài đặt → Riêng tư (`privacy.rs` + `app/privacy.rs`, route `prefs/me|set`); phiên bản 2.16.0 (version_code 13). `cargo check`/Slint/test CHƯA chạy (không có cargo) — chạy `cargo check --lib` trước tiên.
- **14/11/2026 · v44** — P3 các phần dễ của 11–20: trích dẫn trả lời Story/Ghi chú (`quote.rs`) · bộ phân tích markdown (`md.rs`) · cài đặt tải Wi-Fi/trần dung lượng (`dlpolicy.rs`, Java `net_type`) · nút Tải trong khung xem ảnh; phiên bản 2.15.0 (version_code 12). Test std-only 32 ca qua; `cargo check` + Slint + APK CHƯA chạy (không có mạng cho cargo) — chạy `cargo check --lib` trước tiên.
- **14/11/2026 · v43** — P3: tải tệp về app (`downloads.rs`, `app/dl.rs`) + xuất ra Tải xuống + trang Tệp đã tải + upload chia khối > 90 MB (`chunkup.rs`, `app/chunk.rs`); Java `ZfFiles`; phiên bản 2.14.0 (version_code 11). `cargo check` + 29 test harness qua; APK CHƯA build.
- **13/11/2026 · v42** — P3 mục 2 (nốt): `app/groupmore.rs` + mở rộng `GroupInfoPage` (ảnh nhóm, người bị chặn + gỡ chặn, AI trong nhóm, biệt danh, nền chat, tin tự huỷ, tắt thông báo, ghim tin, báo cáo); ghim ở menu giữ tin; nền màu vẽ trong khung chat; tắt thông báo chặn cả thông báo hệ thống của app; phiên bản 2.13.0 (version_code 10). **CHƯA biên dịch** (môi trường soạn không có cargo/rustc/slint-compiler, không có mạng) — chỉ rà tay + `node tools/route-diff.js`. Chạy `cargo check --lib` trước tiên.
- **13/11/2026 · v41** — P3 mục 2: `app/groupinfo.rs` + `GroupInfoPage` (Thông tin nhóm) + tin hệ thống bằng chữ; `groups.rs` thêm chế độ thêm thành viên; đồng bộ phiên bản 2.12.0 (Cargo.toml/Cargo.lock/gradle). **CHƯA biên dịch**: môi trường soạn có `cargo` nhưng KHÔNG tải được crates (không có mạng cho cargo) → chỉ kiểm cú pháp bằng `rustfmt` + rà tay; không có `slint-compiler`. Chạy `cargo check --lib` trước tiên.
- **13/11/2026 · v40** — Ghi chú chặn hẳn 280 ký tự (app `me.rs` + máy chủ `status.js`); P3 mục 1: `app/groups.rs` + `GroupCreatePage`; sửa `Chip` khai báo sau khi dùng (v39 không build được). `cargo check --lib` qua với Rust 1.97 (cài bằng `apt install cargo-1.97 rustc-1.97`, `PATH=/usr/lib/rust-1.97/bin:$PATH`); Slint kiểm bằng `npm i slint-ui` + `slint.loadFile`.
- **13/11/2026 · v39** — P2: `app/me.rs` (Sửa hồ sơ + Ghi chú), `EditProfilePage`/`NotePage` trong `app.slint`. **CHƯA biên dịch** (môi trường soạn không có cargo/slint) — rà tay ngoặc/kiểu/`use`; lần `cargo check` đầu có thể còn lỗi nhỏ.
- **13/11/2026 · v38** — phân tích máy chủ v49_93 vs app v37; vá lỗi luôn "Bận" (presence); thêm `tools/route-diff.js`; tạo file này.
