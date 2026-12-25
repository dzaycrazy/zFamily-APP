# Kiến trúc app Android native (zFamily)

Tài liệu này trả lời sáu mục của yêu cầu "app chat cấp Discord/WhatsApp/Telegram": cấu trúc thư mục, kiến trúc, module,
tích hợp Rust, gọi video thích ứng, thư viện nên dùng. Mọi thứ bám **server thật** (xem `Docs/API.md`), nên có ba chỗ khác
với bản mô tả chung:

| Yêu cầu chung | Thực tế server zFamily | Cách app xử lý |
|---|---|---|
| WebSocket cho thời gian thực | Server chỉ có **SSE** (`/api/chat/stream`) + HTTP | SSE đọc bằng OkHttp, phân khung bằng Rust (`SseParser`), nối lại có lùi dần |
| Simulcast/SVC | Gọi là **P2P 1-1**, không có SFU | Không dùng simulcast cho 1-1 (vô nghĩa với một người nhận). Thích ứng bằng đổi độ phân giải/fps/bitrate một luồng. Simulcast chỉ có ý nghĩa khi có SFU cho gọi nhóm (mục 7) |
| Push (FCM) | Server chỉ có Web Push (VAPID) | Chưa có chuông khi app tắt. Cần chủ server chọn (UnifiedPush/ntfy hoặc thêm FCM) |

## Trạng thái thật (đọc trước)

Đã viết: kiến trúc Clean + MVVM, Hilt, Room, DataStore, Retrofit, SSE, hàng đợi gửi bền, giao diện đăng nhập / danh sách /
chat / màn gọi, engine WebRTC, bộ chọn chất lượng bằng Rust.
**Chưa biên dịch và chưa chạy lần nào** (môi trường dựng không có Android SDK, Gradle registry hay mạng). Đã được kiểm:
lõi Rust (59 test + 1 test tích hợp), hợp đồng HTTP/SSE với server thật (46 kiểm tra), và logic hàng đợi gửi + bộ đọc thống kê
WebRTC (biên dịch bằng Kotlin 2.0.21, chạy 10 test). Mọi thứ còn lại, gồm WebRTC, Room, Hilt, Compose, UniFFI, chưa kiểm.
Danh sách đầy đủ ở `Claude/App/Android/Readme.md`.

## 1. Cấu trúc thư mục

```
zApp/Android/                          ← cả thư mục này đưa lên GitHub là tự dựng được
├── Core/                              Rust (không phụ thuộc Android)
│   ├── zf-core/                       lõi thuần, có test: sse, backoff, split, upload, quality, sync, outbox, timeline
│   ├── uniffi/                        lớp bọc UniFFI → sinh Kotlin (package uniffi.zf_uniffi)
│   └── build-android.sh               cargo-ndk 3 ABI + sinh binding
├── Native-App/app/src/main/java/org/dzaycrazy/zfamily/next/
│   ├── domain/                        Kotlin thuần, không import Android
│   │   ├── model/                     Conv, Msg, PendingMsg, SessionState, Call*
│   │   ├── repo/                      AuthRepository, ChatRepository, CallRepository (giao diện)
│   │   └── usecase/                   Login, ObserveConversations, OpenChat, SendMessage, LoadOlder, ...
│   ├── data/
│   │   ├── remote/                    ZfApi (Retrofit), ZfRemote, Mappers, EventStream (SSE)
│   │   ├── auth/                      Tokens, TokenManager (làm mới một lần dưới khoá), KeystoreVault (AES-GCM), PrefsTokenStorage, HttpRefresher, AuthInterceptor + TokenAuthenticator
│   │   ├── local/                     Room: Conv/Msg/Outbox/ChatMeta + DAO
│   │   ├── prefs/                     SessionStore (DataStore)
│   │   └── repo/                      *RepositoryImpl, SyncManager, OutboxWorker
│   ├── call/                          CallManager, CallEngine (WebRTC), DeviceCaps, StatsParser
│   ├── di/                            Hilt: AppModule, Qualifiers
│   └── ui/                            Compose: AppNav, login/, list/, chat/, call/, theme/
└── Docs/                              API.md (hợp đồng), ARCHITECTURE.md (file này)
```

Quy tắc phụ thuộc: `ui → domain ← data`; `call` dùng `domain` + `data.prefs`. `domain` không biết Android, Room hay Retrofit.

## 2. Kiến trúc tổng thể

```
 Compose UI ──► ViewModel ──► UseCase ──► Repository (interface, domain)
                                              ▲
                                              │ implements
                    ┌─────────────────────────┴────────────────────────┐
                    │ data: ChatRepositoryImpl                          │
                    │   Room  ◄── nguồn sự thật duy nhất ──► Flow ──► UI │
                    │   ZfRemote(Retrofit) ──ghi──► Room                 │
                    │   SyncManager: SSE ──ghi──► Room / bus cuộc gọi    │
                    │   OutboxWorker: hàng đợi gửi bền (Room)            │
                    └────────────────────────────────────────────────────┘
 CallManager (singleton) ◄── bus sự kiện cuộc gọi ◄── SyncManager
     └─ CallEngine (org.webrtc) ◄── kế hoạch chất lượng ◄── Rust QualityController
```

Quyết định chính:

- **Room là nguồn sự thật.** UI chỉ quan sát `Flow` từ Room; mạng và SSE chỉ ghi vào Room. Nhờ đó offline vẫn xem được, và mọi
  màn hình luôn khớp nhau.
- **SSE không phát lại sự kiện**, nên mỗi lần nối/nối lại, `SyncManager` tải lại danh sách + đoạn đang mở và xả hàng đợi gửi.
- **Gửi tin = ghi vào hàng đợi bền trước**, gửi sau. Mỗi tin có `clientId`; server chống trùng theo `clientId` (10 phút), nên gửi
  lại sau khi mất mạng không tạo tin đôi. Lỗi vĩnh viễn (400/403/404/409/413/422) dừng ở trạng thái "lỗi, gửi lại/bỏ"; lỗi tạm
  (mất mạng, 5xx, 429) thử lại theo backoff của Rust.
- **Phân trang**: trang mới nhất 50 tin; kéo lên tải tiếp bằng `before`. Nếu lỡ nhiều hơn một trang lúc offline, bản cũ trong Room
  bị xoá để không có lỗ hổng giữa hai đoạn.
- **Phiên (v51.105)**: cặp token trong `data/auth` — access 15 phút gắn bằng `AuthInterceptor`, 401 thì `TokenAuthenticator` làm mới một lần rồi gửi lại; refresh xoay vòng, lưu mã hoá bằng Keystore (ghi bằng `commit()`), lỗi mạng khi làm mới không bao giờ đăng xuất (chỉ 401 từ `/api/auth/refresh`). Mất phiên (refresh hết hạn 7/90 ngày hoặc bị thu hồi) thì 401 đi lên tầng trên: app xoá Room và về
  màn đăng nhập.

## 3. Các module chính

| Module | Vai trò | Test |
|---|---|---|
| `domain` | Mô hình, giao diện repository, use case | gián tiếp |
| `data.remote` | Retrofit + ánh xạ JSON khoan dung (server có nhiều trường tuỳ chọn) + SSE | `MappersTest` (CI) |
| `data.local` | Room 4 bảng: `conv`, `msg`, `outbox`, `chat_meta` | chưa |
| `data.repo.OutboxWorker` | Thứ tự gửi, backoff, phân loại lỗi | **6 test, đã chạy** |
| `data.repo.SyncManager` | SSE → Room, gom nhiều sự kiện thành một lần tải lại (250 ms) | chưa |
| `call.CallManager` | Máy trạng thái cuộc gọi, giao thức `/api/call/*` giống web | chưa |
| `call.CallEngine` | PeerConnection, camera, áp kế hoạch chất lượng, `getStats` | chưa |
| `call.StatsParser` | `getStats` → `LinkStats` (thuần, kiểm được) | **4 test, đã chạy** |
| `call.DeviceCaps` | Bộ mã hoá phần cứng, camera, pin, nhiệt, mạng tính cước | chưa (cần máy thật) |
| `Core/zf-core::quality` | Chọn bậc chất lượng gọi | **11 test, đã chạy** |

## 4. Tích hợp Rust (UniFFI)

Rust giữ phần **quyết định, thuần, có test**; Kotlin giữ phần **I/O và Android**. Không dùng JNI viết tay: UniFFI sinh
binding Kotlin từ chú thích Rust.

```rust
// Core/uniffi/src/lib.rs
#[derive(uniffi::Object)]
pub struct SseParser { inner: Mutex<zf_core::sse::SseParser> }

#[uniffi::export]
impl SseParser {
    #[uniffi::constructor]
    pub fn new() -> Self { /* ... */ }
    pub fn feed(&self, bytes: Vec<u8>) -> Vec<String> { /* mỗi phần tử là một JSON sự kiện */ }
}
#[uniffi::export]
pub fn backoff_delay_ms(attempt: u32, jitter_seed: u64) -> u64 { zf_core::backoff::delay_ms(attempt, jitter_seed) }
```

```kotlin
// data/remote/EventStream.kt  (Kotlin chỉ đọc byte)
val parser = SseParser()
while (true) {
    val n = src.read(buf); if (n < 0) break
    for (d in parser.feed(buf.copyOf(n))) emit(StreamItem.Data(d))
}
```

Đang mở sang Kotlin: `SseParser`, `backoff_delay_ms`, `split_message`, `plan_upload`, `QualityController`, `audio_bitrate_kbps`.
Chưa mở: `Sync`, `Outbox` (Kotlin đang có bản riêng của hàng đợi; hợp nhất là việc sau khi có vòng build thật).

**Xử lý media nặng bằng Rust (nén ảnh/video/sticker) chưa làm.** Hướng đã chọn: crate riêng `zf-media` ngoài workspace chính
(để không làm hỏng build lõi), dùng `image` + `fast_image_resize` + `webp` cho ảnh/sticker; video dùng bộ mã hoá phần cứng
MediaCodec của Android (Rust không nhanh hơn phần cứng) và Rust chỉ lo phần ghép/đọc metadata. Chưa biên dịch thử.

## 5. Gọi video thích ứng (mã thật trong repo)

Luồng (đúng giao thức web client `src/Server/Call/public/call.js`):

```
Người gọi:  GET /api/call/ice → POST /api/call/start → [SSE call_accepted] → createOffer → POST /api/call/signal
Người nghe: [SSE call_incoming] → POST /api/call/accept → [SSE call_signal offer] → createAnswer → POST /api/call/signal
Hai bên:    trao candidate qua /api/call/signal; ping mỗi pingEveryMs; kết thúc POST /api/call/end
```

Thích ứng chất lượng (`CallManager.startQuality`, mỗi 1 giây):

```kotlin
eng.startStats(1000) { ls ->                       // ls = StatsParser.parse(getStats)
    controller.onSample(nowMs, CallSample(ls.rttMs.toUInt(), ls.lossPermille.toUInt(),
                                          ls.availOutKbps.toUInt(), ls.cpuLimited))
        ?.let { plan -> eng.applyPlan(plan) }      // plan = {width,height,fps,maxBitrateKbps,reason}
}
// CallEngine.applyPlan: đổi khung camera + đặt trần bitrate/fps/scaleResolutionDownBy trên RtpSender
```

Quy tắc của lõi Rust (`quality.rs`): thang 7 bậc từ 180p15 / 150 kbps đến 2160p30 / 16 Mbps. Bậc trần = min(bộ mã hoá phần cứng,
camera, giới hạn người dùng); tiết kiệm pin hoặc quá nhiệt giới hạn ở 720p; mạng tính cước giới hạn ở 540p trừ khi cho phép HD.
Bắt đầu ≤ 720p; **hạ nhanh** (2 mẫu xấu liên tiếp, hoặc băng thông sụp ≥ 2 bậc thì hạ ngay), **lên chậm** (mỗi 10 giây ổn định
một bậc, cần dư 25% băng thông, nghỉ 15 giây sau mỗi lần hạ). Âm thanh Opus luôn được ưu tiên: 64/32/24 kbps theo đường truyền.

Giới hạn cần biết:
- Web client chỉ cho phép trần 2 Mbps; app này cho tới 16 Mbps. Server chỉ chuyển tín hiệu, không đụng vào hình/tiếng; nhưng nếu hai máy phải đi qua TURN thì
  4K tốn băng thông relay. Kết nối P2P trực tiếp thì không.
- WebRTC tự có thích ứng bitrate; lớp của app là **chính sách** thêm vào (trần theo máy/pin/nhiệt/mạng tính cước, đổi độ phân giải
  thật thay vì chỉ bitrate). Chưa đo xem nó tốt hơn mặc định bao nhiêu: cần thử trên máy thật.
- 2K/4K còn tuỳ bộ mã hoá phần cứng của máy kia giải mã được không. Chưa có đàm phán độ phân giải giữa hai bên.
- Gọi nhóm (`/api/call/group/*`) chưa làm.

## 6. Thư viện WebRTC/media nên dùng

| Nhu cầu | Chọn | Lý do / lưu ý |
|---|---|---|
| WebRTC | `io.getstream:stream-webrtc-android:1.3.9` (đang dùng) | Bản dựng sẵn của Stream, cập nhật đều, API chuẩn `org.webrtc`. Số phiên bản lấy từ tìm kiếm web, **chưa kiểm với Maven** |
| WebRTC (dự phòng) | `io.github.webrtc-sdk:android:137.7151.04` | Bản dựng của LiveKit; đổi bằng cách sửa một dòng Gradle |
| WebRTC tự dựng | Không khuyên | Dựng libwebrtc cần hàng chục GB và nhiều giờ; chỉ đáng khi cần vá codec |
| Gọi nhóm sau này | LiveKit (SFU) + `livekit-android` | Có simulcast/SVC sẵn, đây là lúc simulcast mới có nghĩa. Cần chạy thêm máy chủ LiveKit |
| Mã hoá video | `MediaCodec` (phần cứng) qua `DefaultVideoEncoderFactory` | Rust không thắng được chip chuyên dụng |
| Ảnh/sticker | Rust: `image`, `fast_image_resize`, `webp` (hướng đã chọn, chưa dựng) | Chạy qua UniFFI ở luồng nền |
| Tải/hiển thị ảnh | Coil 3 (chưa thêm) | Tiếp theo khi làm hiển thị đính kèm |
| Phát video | Media3 ExoPlayer (chưa thêm) | Server hỗ trợ Range/ETag cho `/api/chat/video/<id>` |
| JSON | kotlinx-serialization | Đang dùng |

## 7. Chưa làm (lộ trình, theo thứ tự đề nghị)

1. **Vòng build thật**: chạy CI, sửa lỗi biên dịch và phiên bản thư viện. Mọi mục sau đều chờ cái này.
2. ~~Hiển thị ảnh/video/tệp/thoại; gửi ảnh/video/tệp~~ — viết xong ở v51.106 (xem mục cuối), chưa chạy. Ghi âm gửi thoại (v51.107) và chụp trực tiếp (v51.109) đã viết, chưa chạy. Còn: Rust xử lý media (nén ảnh/video trước khi gửi).
3. Push: cần chủ server quyết (UnifiedPush hay FCM). Không có push thì không có chuông khi app tắt.
4. Sticker (tạo/gửi), Story, đổi avatar/banner (server đã có sẵn API, cần đọc rồi ghi vào `API.md`), huy hiệu.
5. Gọi nhóm (SFU), chia sẻ màn hình.
6. Đăng nhập passkey, Turnstile (server chặn đăng nhập native nếu bật Turnstile).
7. Ký bản phát hành.

## Thông báo, chuông và dịch vụ nền (v51.104)

Mã: `Native-App/app/src/main/java/org/dzaycrazy/zfamily/next/notify/`.

- `SyncManager` nhận sự kiện `message` từ SSE, ghi vào Room rồi gọi `NotifyPolicy.shouldNotify` (bỏ tin của mình, tin đã xoá, và tin của đoạn chat đang mở khi app ở trước) → `Notifier` (`AndroidNotifier`: MessagingStyle theo đoạn chat, nút Trả lời bằng RemoteInput đi qua hàng đợi gửi bền, nút Đã đọc).
- Cuộc gọi đến: `CallManager.onIncoming` → `CallAlert` (thông báo CallStyle + full-screen intent, chuông bằng MediaPlayer lặp, rung theo dạng sóng, tắt sau 60 giây, thông báo nhỡ). Theo chế độ chuông: thường = chuông + rung, rung = chỉ rung, im lặng = không gì. Theo Không làm phiền: chỉ đổ chuông khi bộ lọc là cho phép tất cả; "chỉ ưu tiên" thì im lặng vì xử lý đúng cần Telecom ConnectionService (chưa làm).
- `KeepAliveService` (foreground, loại `specialUse`) giữ tiến trình sống để SSE chạy; `BootReceiver` chạy lại sau khởi động máy và cập nhật app; `ServiceController` bật/tắt theo phiên đăng nhập và công tắc "Giữ kết nối nền". `CallForegroundService` (microphone [+ camera]) giữ mic/camera khi cuộc gọi ở nền.
- Kênh: `messages` (cao), `calls` (cao, không âm kênh vì app tự phát chuông), `ongoing_call`, `service` (thấp).
- Giới hạn: Doze cắt mạng của app chưa được miễn tối ưu pin (nút trong Cài đặt); trình dọn của hãng máy có thể giết dịch vụ; khi đó chỉ push mới đánh thức được app (đã có đường FCM từ v51.108, xem mục Tin đẩy FCM; hoặc UnifiedPush) mới đánh thức được. Server hiện chỉ có Web Push (VAPID).
- Chưa kiểm trên máy thật: toàn bộ mục này.

## Tin đẩy FCM (v51.108)

Mã: server `src/Server/Push/fcm.js` + `push.js`; app `Native-App/app/src/main/java/org/dzaycrazy/zfamily/next/data/push/`, `domain/model/PushEvent.kt`, `notify/RecentKeys.kt`, `notify/MissedLedger.kt`.

```
server: sự kiện SSE (message, call_incoming, call_ended, call_taken, notif_new...) ──► push.js (luật: nt_*, DND, tắt đoạn, ngôn ngữ, xem trước)
          ├─ Web Push (trình duyệt)
          └─ fcm.js ──► FCM HTTP v1 (data message, ưu tiên cao) ──► Google ──► máy
app:    ZfMessagingService.onMessageReceived ──► PushHandler ──► (cùng đường với SSE)
          msg      → NotifyPolicy → Notifier.message (MessagingStyle, trả lời nhanh)
          call     → bus cuộc gọi → CallManager → CallAlert (CallStyle toàn màn hình + chuông + rung)
          call_end → bus cuộc gọi → tắt chuông (reason "taken": máy khác đã nghe)
          note...  → Notifier.note
```

- Tin kiểu DỮ LIỆU, không có khối `notification`: Firebase không tự hiện gì, mọi thứ hiện ra là mã của app. Mọi giá trị là chuỗi; trường: `uid k title body tag ts` + `cid mid from cn grp callId ck reason miss`. `PushEvent.parse` kiểm và cắt chữ; loại lạ bị bỏ (server mới hơn app).
- Tiến trình bị giết: Android chạy `ZFamilyApp.onCreate` rồi gọi `onMessageReceived`. `onCreate` đăng ký nghe bus cuộc gọi ngay (UNDISPATCHED) và tự `auth.restore()` (trước v51.108 chỉ giao diện gọi nên tiến trình được đánh thức không nối SSE). `PushHandler` chỉ đọc cục bộ (token + tên đã lưu), không gọi mạng; kiểm `uid` với tài khoản đang đăng nhập.
- Trùng giữa SSE và FCM (app đang sống nhận cả hai): tin nhắn chặn bởi `AndroidNotifier` (nhớ id đã báo); cuộc gọi chặn trong `CallManager` (cùng id thì bỏ, cuộc gọi đã kết thúc nhớ 10 phút, chuông tự tắt sau 60 giây); "cuộc gọi nhỡ" chỉ báo một lần mỗi đoạn trong 2 phút (`MissedLedger`).
- Đổ chuông khi tắt app: tin `call` ưu tiên cao, TTL 30 giây (quá hạn thì Google bỏ, không đổ chuông trễ). Trong lúc đổ chuông `PushHandler` bật `KeepAliveService` (FCM ưu tiên cao được phép bật dịch vụ foreground) để tiến trình không bị thu hồi; người dùng đã tắt "giữ kết nối nền" thì dừng sau 70 giây.
- Token: `FcmRegistry` báo server sau đăng nhập / mỗi 12 giờ khi mở app / khi Firebase đổi token; server gắn token với thiết bị đăng nhập và xoá khi phiên đó bị huỷ. Đăng xuất: báo xoá + `deleteToken()` cục bộ.
- Khoá service account chỉ ở server (`secrets/fcm-service-account.json` hoặc `FCM_SERVICE_ACCOUNT_FILE`), không bao giờ vào mã, zip, APK hay log.
- Giới hạn: máy chặn tin cho app bị vuốt tắt (Xiaomi, Oppo, Huawei...) cần người dùng bật Tự khởi động / bỏ tối ưu pin; máy không có Google Play Services không có FCM (app vẫn chạy bằng SSE); quyền toàn màn hình trên Android 14 có thể bị thu hồi với app cài ngoài cửa hàng. Chưa kiểm trên máy thật.

## Ảnh, video, tệp và avatar (v51.106)

- `domain/model/Attachment.kt`: `Attachment` (đã trên server), `LocalMedia` (tệp chờ gửi, có `uploadKey` và `serverId`), `classifyMime` (cùng luật mime với server), giới hạn 10 món / 1 GB.
- `data/media/`: `MediaStaging` (chép Uri vào `files/outbox/<clientId>/`), `MediaUploader` + `UploadTransport` (chia khối, nối lại; `ZfRemote` cài giao diện này nên logic thử được không cần mạng), `UploadProgress` (tiến độ trong RAM theo clientId), `FileDownloader` (tải về `cache/dl/`, cấp Uri qua FileProvider), `AvatarStore`, `MediaUrls`.
- Luồng gửi (v51.107): chọn tệp → `DraftRepository.add` (chép ngay vào `outbox/draft-<đoạn>/`, lưu bền) → `ChatRepository.enqueue(cid, text)` (đổi tên thư mục nháp thành `outbox/<clientId>/`, ghi dòng `outbox`, trả về ngay) → xả hàng đợi ở nền, song song theo đoạn chat → `OutboxWorker.drain` → `prepare` (`ChatRepositoryImpl.uploadAll`: upload từng tệp chưa có `serverId`, ghi lại hàng đợi sau mỗi tệp) → `send` với `attachments:[{k,id}]` → ghi tin thật vào Room → `cleanup` xoá bản sao.
- Giao diện: `ui/media/` (`ChatMedia` bong bóng, `Viewers` trình xem ảnh/video + `VoiceController`, `Avatar`, `MediaEnv`). `MediaEnv` (ImageLoader Coil dựng từ OkHttp của app, nên có Bearer) được `MainActivity` cấp qua `LocalMediaEnv`.
- Ghi âm: `VoiceCapture` (miền) ↔ `VoiceRecorder` (MediaRecorder, AAC/MP4). Tin thoại đi qua hàng đợi như tệp nhưng upload bằng `upload-voice` (một lần) và gửi bằng `voiceId`/`voiceDuration` thay vì `attachments`.

## Chụp ảnh, quay video và nghe lại thoại (v51.109)

- Chụp: `ChatScreen` mở máy ảnh hệ thống bằng `TakePicture` / `CaptureVideo` với Uri FileProvider trỏ vào `cache/cap/` (`data/media/CaptureFiles`, tên tệp do `CaptureName`). Kết quả KHÔNG đi đường riêng: `ChatViewModel.addCaptured` đưa Uri vào `DraftRepository.add`, tức là cùng đường chép/giới hạn/lưu bền với ảnh chọn từ thư viện, rồi xoá tệp tạm. Vì vậy phía hàng đợi gửi và upload không đổi.
- Quyền: manifest khai `CAMERA` nên phải xin lúc chạy trước khi mở máy ảnh hệ thống (không xin thì Android ném lỗi từ chối khi khởi chạy). Đường dẫn tệp đang chụp giữ bằng `rememberSaveable` để sống sót khi Activity bị tạo lại.
- Nghe lại thoại: `VoiceCapture.stop()` giữ bản ghi ở trạng thái Ready, `previewPath()` cho UI phát thử bằng `PreviewPlayer` (MediaPlayer). `finish()` vẫn là bước gửi thật. Ready cũng là trạng thái khi chạm giới hạn 10 phút.

## Thiết bị đăng nhập (v51.110)

`SettingsScreen` → `DevicesScreen` + `DevicesViewModel` (state `DevicesUi`: loading, devices, error, busy) → `ListDevicesUseCase` / `LogoutDeviceUseCase` → `DeviceRepository` (`DeviceRepositoryImpl`) → `ZfRemote.devices()` / `logoutDevice()` → `ZfApi.sessions()` / `sessionLogout()`. `parseDevice` (Mappers) đọc JSON khoan dung; chữ hiển thị nằm ở `DeviceText` (thuần Kotlin, có test JVM). Sau mỗi lần đăng xuất, ViewModel tải lại danh sách từ server thay vì tin vào trạng thái cục bộ.

## Đăng nhập, đăng ký và skeleton (v51.114)

`AppNav` (`SessionState.LoggedOut`) → `LoginScreen` + `LoginViewModel` (`LoginUi`: chế độ Login/Register, busy, lỗi, `registerOpen`) → `LoginUseCase`, `RegisterUseCase`, `RegistrationOpenUseCase` → `AuthRepository.login/register/registerEnabled` (`AuthRepositoryImpl.register` = `ZfRemote.register` rồi `login`) → `ZfApi` (`api/register`, `api/auth/config`, `api/login`). Luật đăng ký ở `domain/model/AuthForm.kt` (`RegisterForm`, `AuthText`), thuần Kotlin, có test.

Skeleton: `ui/skeleton/Skeleton.kt`. `SkeletonHost` giữ một animation duy nhất và đưa độ đậm qua `CompositionLocal` dạng `State`; mỗi `SkeletonBlock` đọc nó trong `graphicsLayer` nên mỗi nhịp chỉ vẽ lại lớp, không dựng lại cây giao diện. Mỗi màn tự quyết khi nào hiện skeleton (đang tải và chưa có dữ liệu để vẽ); có dữ liệu cũ thì giữ dữ liệu cũ.

## Tìm người và tạo nhóm (v51.113)

`ListScreen` (nút "Tìm người", "Nhóm mới") → route `find` → `FindPeopleScreen` + `FindPeopleViewModel` (`FindUi`: từ khoá, kết quả, lời mời, gợi ý, tập người đang bận) → `SearchPeopleUseCase`, `LoadFriendListsUseCase`, `LoadSuggestionsUseCase`, `FriendActionUseCase` → `FriendRepository` (`FriendRepositoryImpl`) → `ZfRemote.searchPeople/suggestions/friendLists`. Route `group/new` → `CreateGroupScreen` + `CreateGroupViewModel` → `LoadFriendListsUseCase`, `CreateGroupUseCase` → `ZfRemote.createGroup`. Hình dạng người ở bốn nơi khác nhau (tìm, gợi ý, bạn, lời mời) gộp về một `Person` ở `parsePerson`. Thuần Kotlin, có test: `PeopleText` (lọc, xếp, quan hệ sau việc), `GroupForm`.

## Sửa hồ sơ và hồ sơ người khác (v51.112)

`ProfileScreen` → "Sửa hồ sơ" → `EditProfileScreen` + `EditProfileViewModel` (state `EditUi`: các trường, giá trị gốc để biết thay đổi chưa lưu, ảnh, `busy`; sự kiện `done` khi lưu xong) → `LoadProfileUseCase`, `SaveProfileUseCase`, `SetBannerColorUseCase`, `UploadProfileImageUseCase`, `RemoveProfileImageUseCase` → `ProfileRepository` (`ProfileRepositoryImpl`: giữ Context chỉ để mở `content://`, kiểm cỡ/loại tệp, bọc luồng bằng `data/media/UriBody`) → `ZfRemote` → `ZfApi`.

`ChatScreen` (đoạn chat riêng) → route `user/{user}` → `UserProfileScreen` + `UserProfileViewModel` (user lấy từ `SavedStateHandle`) → `LoadUserProfileUseCase`, `FriendActionUseCase`, `OpenDmUseCase` → `ProfileRepository.user` và `FriendRepository` (`FriendRepositoryImpl`). Mọi việc bạn bè đi qua một hàm `friendAction(FriendAction, user)`; sau mỗi việc ViewModel tải lại hồ sơ để lấy quan hệ thật. Mở chat từ hồ sơ: nếu hồ sơ được mở từ chính đoạn chat đó thì quay lại nó, không thì mở chat và bỏ hồ sơ khỏi ngăn xếp.

Thuần Kotlin, có test JVM: `ProfileForm` (giới hạn, mã màu), `UserProfileText`, `Relation.of`. Lỗi mạng/HTTP đổi thành chữ ở `ui/settings/UiError.kt` (`userMessageOf`).

Icon: `tools/logo/zlogo.py` (hình học vector của logo Z) → `tools/build-logo-icons.py` sinh icon website, avatar zFamily ✓ và tài nguyên Android (xem Readme, nhật ký v51.112).

## Khung app và tab (v51.111)

`AppNav` → route `list` hiển thị `MainScreen`: Scaffold với thanh tab ở đáy (`BottomTabs`, chữ, không icon) và nội dung của tab đang chọn (`ListScreen` hoặc `ProfileScreen`). Tab lưu bằng `rememberSaveable` trong màn `list`, nên vào chat rồi quay lại vẫn đúng tab. `MainScreen` và `ListScreen` dùng chung một `ListViewModel` (cùng NavBackStackEntry) để thanh tab biết tổng số tin chưa đọc. Scaffold đặt `contentWindowInsets` bằng 0: từng màn con tự chừa thanh trạng thái (`statusBarsPadding`), thanh tab tự chừa thanh điều hướng (`navigationBarsPadding`). Hồ sơ: `ProfileViewModel` → `LoadProfileUseCase` → `ProfileRepository` (`ProfileRepositoryImpl`) → `ZfRemote.profile()` → `parseProfile`. Thêm một tab mới = thêm vào `TABS` và nhánh `when` trong `MainScreen`, chỉ khi màn hình của nó đã dùng được.


## Đoạn chat và danh sách chat (v1.0.0.92)

- Trường riêng của tin (`system`, `call`, `groupCall`, `sticker`, `card`, `contact`, `location`, `official`) đọc thành `domain/model/MsgExtra` ở `data/remote/Mappers`, lưu trong cột `msg.extra`. Chữ của tin hệ thống và dòng tin cuối ở `domain/model/ChatText`.
- `ui/chat/ChatTimeline` dựng danh sách dòng (tin, mốc giờ, tin đang gửi, trạng thái) từ dữ liệu, không phụ thuộc Compose nên có test JVM; `ChatRows` chỉ vẽ.
- "Đã xem" (`lastSeen` của `/api/chat/messages`, SSE `seen`) và trạng thái trực tuyến (danh sách đoạn chat, SSE `presence`) giữ trong RAM ở `ChatRepositoryImpl`, không lưu Room.
