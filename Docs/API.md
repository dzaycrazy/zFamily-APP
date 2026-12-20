# API cho app Android native (phase 0)

> Mọi đường dẫn `src/...`, `tools/...` trong tài liệu này thuộc **repo server** (không nằm trong thư mục Android). Tài liệu nằm ở đây để đi cùng app khi đưa riêng thư mục Android lên GitHub.

Lấy từ code server thật (`src/Server/Chat/chat.js`, `Login/login.js`, `Call/call.js`, `Push/push.js`, `src/session.js`).
Mục đánh dấu **[test]** được `node tools/test-android-contract.js` chạy HTTP thật (46 kiểm tra). Mục **[đọc code]** mới đọc, chưa có test.

Mọi đường dẫn nằm dưới gốc server (vd. `https://zchat.zfamily.cv`). Mọi `/api/*` trừ đăng nhập/đăng ký/làm mới đều cần xác thực (app: `Authorization: Bearer <access>`; web: cookie phiên); thiếu → `401 {"ok":false,"message":"Chưa đăng nhập"}`.

## 1. Đăng nhập và phiên [test]

| Việc | Gọi | Kết quả |
|---|---|---|
| Đăng nhập | `POST /api/login` `{"account","password","cfToken"?}` | 200 `{ok:true}` + `Set-Cookie: zf_session=<64 hex>; HttpOnly; Path=/; Max-Age=34560000; SameSite=Strict[; Secure]` |
| Sai mật khẩu | cùng route | 401 `{ok:false,code:"badCredentials",message}` |
| Quá nhiều lần sai | cùng route | 429 `{code:"rateLimited",retryAfter}` + header `Retry-After` (12 lần/10 phút theo IP, 25 lần/15 phút theo tên) |
| Cần vân tay | cùng route | 200 `{ok:false,needPasskey:true,code:"needPasskey",account}` — chưa có phiên |
| Turnstile bật mà thiếu/sai `cfToken` | cùng route | 403 `{code:"captchaRequired"\|"captchaFailed"}` |
| Đăng nhập (app) | `POST /api/login` `{"account","password","client":"app","remember"?:bool,"device"?:{model,os,run},"cfToken"?}` | 200 `{ok:true,user,token:{access,accessExpiresAt,refresh,refreshExpiresAt,remember,now}}`, KHÔNG có `Set-Cookie` |
| Làm mới (app) | `POST /api/auth/refresh` `{"refreshToken"}` | 200 `{ok:true,user,token:{…}}` (refresh mới, cái cũ hết hiệu lực); 401 `{code:"refreshInvalid"\|"refreshExpired"\|"refreshReused"}` = phải đăng nhập lại; 429 / 503 = thử lại sau, KHÔNG đăng xuất |
| Đăng xuất | `POST /api/logout` | web: xoá cookie · app (Bearer): huỷ cả thiết bị (access + refresh) |

`GET /api/account/me` → `{ok,user,email,avatar,displayName,…}` — `user` là tên đăng nhập chính thức (đăng nhập bằng email vẫn ra `user`); app dùng nó để biết tin nào là của mình. [đọc code]

Phiên:
- Cookie sống 400 ngày (trần của trình duyệt) nhưng **hạn thật là 7 ngày không hoạt động** (`SESSION_TTL`, từ v51.104; trước đó 12 giờ), gia hạn trượt tối đa 1 lần / 5 phút. Quá 7 ngày không dùng thì nhận 401 và phải đăng nhập lại.
- Token chỉ lưu dạng SHA-256 trên server; sống qua restart server.
- **App dùng cặp token (v51.105)**, web vẫn dùng cookie. Access token 15 phút, chỉ nằm trong RAM server (server khởi động lại thì app nhận 401 và tự làm mới, người dùng không thấy). Refresh token xoay vòng mỗi lần làm mới: 7 ngày, hoặc 90 ngày khi `remember:true`, và mỗi lần làm mới gia hạn lại từ đầu (dùng đều thì không bao giờ hết). Refresh cũ vẫn dùng được trong 60 giây (mạng rớt giữa chừng); quá đó mà còn bị mang ra dùng lại → coi như lộ, server huỷ cả thiết bị (`refreshReused`). Mỗi thiết bị = một dòng trong danh sách phiên (có `app:true`, tên máy do app báo). `now` trong `token` là giờ server: app trừ độ lệch với đồng hồ máy khi tính hạn.
- Client phải coi chỉ 401 từ `/api/auth/refresh` là "mất phiên". Lỗi mạng, 429, 5xx khi làm mới là lỗi tạm: giữ token, thử lại.
- Token lưu bằng AES-256-GCM, khoá trong Android Keystore (`data/auth/KeystoreVault`). Chỉ gọi bằng HTTPS.
- Thiết bị khác của cùng tài khoản thấy phiên này trong Cài đặt; đổi mật khẩu đăng xuất mọi thiết bị khác.
- **Thiết bị đăng nhập (v51.110)** [test: `tools/test-devices.js`]: `GET /api/account/sessions` (Bearer) → `{ok, now, ttlMs, devices:[{id, current, app, remember, ip, geo, seen, born, dev:{model, os, run}}]}`. `id` là 16 hex (cùng id với `sid` của FCM), thiết bị hiện tại đứng đầu, `seen`/`born`/`now` theo đồng hồ server (app tính tuổi bằng `now - seen`). Có thể chậm tới vài giây vì server tra vị trí IP cho thiết bị chưa có. `POST /api/account/sessions/logout {id}` → `{ok}`; 404 nếu id không có, là thiết bị hiện tại, hoặc không thuộc tài khoản này. Thiết bị bị đăng xuất mất cả access lẫn refresh token ngay.

## 2. Realtime: SSE `GET /api/chat/stream` [test]

- 200 `text/event-stream`, header `Cache-Control: no-cache, no-transform`, `X-Accel-Buffering: no`.
- Mở đầu: một dòng trống rồi dòng `:` + 2048 dấu cách (đệm cho proxy). Sau đó mỗi 15 giây một dòng `:hb`.
- Mỗi sự kiện là **một dòng** `data: <JSON>` + dòng trống. Không có trường `id:` / `event:` → **không có Last-Event-ID, không phát lại**. Mất kết nối = có thể mất sự kiện; client phải tải lại danh sách đoạn chat và tin đoạn đang mở sau mỗi lần nối lại.
- Tham số tuỳ chọn `?tab=<mã>` (≤64 ký tự), Presence dùng để đếm tab. App nên gửi `?tab=android-<installId>`.
- Phát hiện đứt: không nhận byte nào trong ~35 giây (hai nhịp `:hb`) thì đóng và nối lại, lùi dần.

Sự kiện thấy trong code (trường là những gì server gửi):

| `type` | Trường | Ghi chú |
|---|---|---|
| `message` | `message` | tin mới (đầy đủ) [test] |
| `message_update` | `message` | sửa, xoá (`deleted:true`), cảm xúc, cập nhật vị trí trực tiếp — **luôn kèm cả tin**, thay thế theo `id` [test] |
| `message_hidden` | `conversationId`, `id` | tin bị ẩn khỏi mọi người |
| `message_reaction` | `conversationId`, `messageId`, `user`, `emoji`, `text` | chỉ gửi cho chủ tin, để rung/hiện thông báo |
| `seen` | `conversationId`, `user`, `time` | |
| `conversation_new` | — | tải lại danh sách |
| `conversation_update` | `conversationId`, `purge?` | tải lại đoạn đó (ghim, tên nhóm, quyền…) |
| `conversation_removed` | `conversationId` | |
| `presence` | `user`, `status` | phát cho mọi người |
| `pet_update`, `profile_update`, `prefs_update`, `friend_request`, `friend_accept`, `friend_removed`, `notif_new`, `notif_read`, `status_new`, `status_removed`, `feed`, `live_location`, `nsfw_flag`, `official` | | [đọc code] phase sau |
| `call_incoming` | `call:{id,conversationId,type,from,info}` | cuộc gọi đến |
| `call_accepted`, `call_signal`, `call_ended{callId,reason}`, `call_taken`, `call_peer_suspended`, `call_peer_resumed`, `call_selftest` | | [đọc code] |
| `call_room_*` | | gọi nhóm [đọc code] |

Client phải bỏ qua `type` lạ.

## 3. Đoạn chat [test]

`GET /api/chat/conversations` → `{ok, conversations[], avatars{user:url}, names{}, presence, storyRings, verified[], badges{}}`.
Mỗi đoạn: `id, type ("dm"|"group"|"ai"|"official"), name, members[], memberCount, lastMessage{text,hasImage,hasFile,hasVideo,attCount,hasVoice,…}, lastActivity, unreadCount, pinnedAt, markedUnread, streak, ai, createdBy, …`. Server đã sắp: ghim lên đầu, rồi `lastActivity` giảm dần.
- Mọi tài khoản có đoạn `zf:<user>` kiểu `official` (chỉ đọc, gửi vào → 403).
- `ai:<user>` chỉ có ở owner.
- `POST /api/chat/conversations/dm {withUser}` → `{ok, conversation:{id,type,name,members}}`; `POST …/group {name,members[],inviteAI?}` (chỉ nhắn nhóm với bạn bè).
- `POST /api/chat/list-state {conversationId, pin?, unread?}` (ghim / đánh dấu chưa đọc, chỉ phía mình) [đọc code].
- `DELETE /api/chat/conversations/<id>` xoá phía mình [đọc code].

## 4. Tin nhắn

`GET /api/chat/messages?conversationId=<id>[&limit=N][&before=<ms>]` [test]
- Không `limit`: trả **toàn bộ** lịch sử (hành vi cũ của web), không có `hasMore`.
- Có `limit` (1–200): N tin mới nhất có `time < before`, **tăng dần**, kèm `hasMore`. *(thêm ở v51.101 cho app native.)* Cuộn lên: gọi lại với `before = time` của tin đầu.
- Kèm `lastSeen {user: time}` (người tắt báo đã đọc bị lược).

`POST /api/chat/send` [test]
```
{conversationId, text, clientId?, replyTo?, imageId?, fileId?, voiceId?, voiceDuration?,
 viewOnce?, attachments?:[{k:"img"|"video"|"file", id}], hd?, storyReply?, statusReply?}
→ 200 {ok:true, message, messages[], duplicate?}
```
- Văn bản > 2000 ký tự (UTF-16) bị server **tách** thành nhiều tin; đính kèm và trả lời đi cùng tin đầu. Tối đa `MAX_SEND_PARTS` tin mỗi lần, vượt thì 400. Lõi Rust tách cùng luật (`split.rs`) để biết trước số tin.
- `clientId` (`[A-Za-z0-9_-]{8,40}`, *mới ở v51.101*): gửi lại cùng `clientId` trong 10 phút → 200 `{duplicate:true}` với đúng tin cũ, không phát SSE lần nữa. Bộ nhớ chỉ nằm trong RAM server, mất khi restart. Outbox của app **phải** sinh `clientId` một lần cho mỗi tin và giữ nguyên khi thử lại.
- Lỗi: 400 tin trống/quá dài/tệp không hợp lệ; 403 không thuộc đoạn, bị chặn, đoạn chính thức, nhóm hạn chế; 401 hết phiên.
- Tệp đính kèm chỉ nhận id do **chính người gửi** vừa upload (người khác dùng lại → 400).

Các thao tác khác (đều `POST`, JSON, trả `{ok:true,message?}`; lỗi `{ok:false,message}`) [test]:
`/api/chat/edit {conversationId,messageId,text}`, `/api/chat/delete {conversationId,messageId}` (chỉ tin của mình, 403 nếu khác), `/api/chat/react {conversationId,messageId,emoji}` (gửi lại cùng emoji = gỡ), `/api/chat/seen {conversationId}` → `{ok,time}`.
[đọc code]: `/api/chat/typing`, `/api/chat/presence`, `/api/chat/translate`.

## 5. Tệp, ảnh, video, thoại

Xem: `GET /api/chat/image-thumb/<id>?w=<px>&fmt=webp|jpeg` (ETag, byte thô; `?orig=1` = ảnh gốc, app dùng cho GIF và trình xem toàn màn hình), `GET /api/chat/video/<id>` (Range + If-Range, ETag), `GET /api/chat/video-poster/<id>?w=`, `GET /api/chat/voice/<id>`, `GET /api/chat/file/<id>` [test cho `file`]. Tin NSFW bị ẩn trả 403.

> `GET /api/chat/image/<id>` là đường của web: trả **JSON** `{ok, data:"data:image/..;base64,..", mime, viewOnce}` (và xoá ảnh xem-một-lần sau khi trả). App KHÔNG được đưa đường này cho Coil — Coil nhận JSON thì giải mã không ra ảnh (lỗi "mất ảnh" ở app trước 0.0.2).

Upload chia khối (dùng cho mọi tệp lớn; 4–16 MB mỗi khối, 3 khối song song, tối đa 400 khối, khối ≤ 16 MB) [test]:
1. `POST /api/chat/upload-part?k=img|video|file&u=<16–32 hex>&i=<0..>&n=<tổng>` thân = byte thô (`application/octet-stream`). Gửi lại khối cũ được (ghi đè).
2. `GET /api/chat/upload-status?u=` → `{ok, parts:[{i,size}], job?}` — hỏi lại sau khi rớt mạng để biết khối nào còn thiếu.
3. `POST /api/chat/upload-finish {u,n,k,name,mime,duration?}` → ghép nền. Gọi lại là idempotent.
4. Hỏi `upload-status` tới khi `job.state === "done"` (`"run"` | `"done"` | `"err"` + `job.message`), lấy `job.id`.
5. Gửi tin với `attachments:[{k,id}]`.

Hạn mức: ảnh/video/tệp 1 GB mỗi tệp; Cloudflare gói Free từ chối request > 100 MB nên **không** dùng `upload-raw`/`upload-image` cho tệp lớn. Tệp chưa gắn vào tin là *pending* và bị dọn sau một thời gian. `POST /api/chat/upload-cancel?u=` bỏ khối.
Ảnh gửi HEIC/TIFF vẫn xem được vì server đổi sang JPEG khi xem.

## 6. Cuộc gọi (WebRTC) [đọc code]

`GET /api/call/ice` → `{iceServers, turn, turnKind, ttlMs, pingEveryMs}` (TURN Cloudflare cấp 24 giờ; làm mới trước hạn).
`POST /api/call/start {conversationId,type:"voice"|"video"}` (chỉ DM) → `{ok,callId}` hoặc `{ok:false,busy:true}` / 403 (bị chặn, người nhận tắt nhận cuộc gọi) / 409 (đang bận).
`accept | decline | end | ping | suspend | resume {callId}`, `GET /api/call/active`, `POST /api/call/signal {callId,signal}` (chuyển SDP/ICE sang người kia qua SSE `call_signal`). Gọi nhóm: `/api/call/group/*`. Chuông tự hết sau `RING_TIMEOUT_MS` → tin "nhỡ".
Cuộc gọi đến chỉ tới app khi SSE đang mở hoặc qua push.

## 7. Thông báo đẩy [đọc code]

Server **chỉ có Web Push** (VAPID ES256, RFC 8291): `GET /api/push/key` → `{key}`; `POST /api/push/subscribe {endpoint, keys:{p256dh,auth}, lang?, preview?, replace?}`; `POST /api/push/unsubscribe {endpoint}`; `POST /api/push/test`.
- `endpoint` phải là HTTPS, cổng 443, và host nằm trong danh sách cho phép: `*.googleapis.com`, `*.push.services.mozilla.com`, `*.push.apple.com`, `*.notify.windows.com`, cộng biến môi trường `PUSH_ENDPOINT_HOSTS` (phân tách bằng dấu phẩy).
- Hệ quả cho Web Push: token FCM gốc của Android không dùng được làm endpoint Web Push. Vì vậy từ v51.108 server có thêm đường FCM riêng cho app (dưới đây); Web Push giữ nguyên cho trình duyệt.
- **FCM cho app (v51.108)** [test: `tools/test-fcm.js`]: `POST /api/push/fcm {token, lang?, preview?}` → `{ok, enabled}` (`enabled` = server đã có khoá FCM; chưa có thì token vẫn được lưu); `POST /api/push/fcm/remove {token}` → `{ok}`. Cần đăng nhập (Bearer); token gắn với thiết bị đăng nhập hiện tại và bị xoá khi phiên đó bị huỷ. `token`: 20 đến 400 ký tự `A-Za-z0-9_:.-`. `POST /api/push/test` giờ trả thêm `appDevices`, `fcmEnabled` và gửi cả tới app.
- Tin FCM là tin dữ liệu (mọi giá trị chuỗi), ưu tiên cao cho `msg`/`call`/`call_end`/`test`: `uid` (người nhận) `k` (`msg` `call` `call_end` `note` `notif` `react` `test`) `title` `body` `tag` `ts`, cộng theo loại: `msg`: `cid mid from grp("1") cn miss("1")`; `call`: `callId cid ck(voice|video) from` (TTL 30 giây); `call_end`: `callId reason` (`taken` = máy khác của người nghe đã bắt máy); `notif`/`react`: `cid?` `target?`. Cuộc gọi nhóm gửi `note` (không đổ chuông).

## 8. Việc server còn thiếu cho app native

| Mục | Hiện trạng | Tác động |
|---|---|---|
| Turnstile khi đăng nhập | Nếu bật `TURNSTILE_*`, `POST /api/login` đòi `cfToken` do widget web sinh | App native không đăng nhập được. Cần: tắt Turnstile, hoặc thêm đường riêng cho app (vd. Play Integrity). **Chưa đổi** — quyết định bảo mật của chủ server |
| Phiên không dùng quá 7 ngày (90 ngày nếu ghi nhớ) | Tự hết hạn | Phải đăng nhập lại; dùng đều thì không bao giờ hết (refresh xoay vòng, gia hạn mỗi lần) |
| SSE không có id/phát lại | Mất sự kiện khi đứt | Client tải lại trạng thái sau mỗi lần nối (đã tính trong thiết kế) |
| Push | Web Push + FCM cho app (v51.108, cần khoá service account trên server) | Xem mục 7 |
| Mã hoá | Không E2EE, server đọc được tin | Không thể gọi là "như Signal"; chỉ có TLS tới server |
| `GET /api/chat/messages` không limit | Trả toàn bộ | Đã thêm `limit`/`before` (v51.101) |
| Gửi lại tin | Không có khoá chống trùng | Đã thêm `clientId` (v51.101) |

## Phụ lục: cách app Android dùng đính kèm (v51.107)

- Tệp/ảnh/video: `upload-status` → `upload-part` (khối 8 MiB, chỉ khối thiếu) → `upload-finish` (400 kèm `missing[]` thì gửi bù) → đợi `job.state` → `send {attachments:[{k,id}]}`. Khoá upload 32 hex cố định cho mỗi tệp.
- Thoại: `POST /api/chat/upload-voice {data(base64), mime:"audio/mp4", duration}` → `voiceId` → `send {voiceId, voiceDuration}`.
- Server trả 400 khi id đính kèm đã gắn vào tin khác hoặc hết hạn: app đổi khoá upload và tải lại đúng một lần.
- Test hợp đồng: `tools/test-android-media.js` (`npm run test:androidmedia`).

## Phụ lục: hồ sơ và bạn bè (v51.112) [đọc code]

- Đọc: `GET /api/account/me` (mình), `GET /api/profile/<user>` → `{ok, profile:{user, displayName, avatar, banner, bannerColor, bio, pronouns, createdAt(ms), friendCount, isMe, relation: none|friends|pending_out|pending_in, blockedByMe, blockedMe, status:{text,...}|null, ...}}`; 404 "Không tìm thấy người dùng".
- Sửa chữ: `POST /api/account/profile {displayName, pronouns, bio}` (tối đa 32/40/650 ký tự Unicode; chuỗi rỗng = xoá trường).
- Màu bìa: `POST /api/account/banner-color {color:"#RRGGBB"}` (xoá ảnh bìa).
- Ảnh: `POST /api/account/avatar` và `/api/account/banner` với thân = bytes ảnh thô (server dò loại theo byte đầu; ảnh tĩnh tới 32 MB, ảnh động theo giới hạn riêng; 413 "Ảnh quá nặng"), trả `{ok, url}` (url có `?v=` nên đổi ảnh là đổi URL); `DELETE` cùng đường dẫn để xoá.
- Bạn bè: `POST /api/friends/request {toUser}`, `/cancel {toUser}`, `/accept {fromUser}`, `/reject {fromUser}`, `DELETE /api/friends/<user>`, `POST /api/friends/block {user}`, `/unblock {user}`. Quan hệ đã có thì server trả 200 với `ok:false` và `message`.
- Mở chat riêng: `POST /api/chat/conversations/dm {withUser}` → `{ok, conversation:{id}}`; id dạng `dm:<a>:<b>`; chỉ bị chặn khi một trong hai đã chặn nhau (không cần là bạn).

## Phụ lục: tìm người và tạo nhóm (v51.113) [đọc code]

- `GET /api/friends/search?q=` → `{ok, results:[{user, avatar, status: none|friends|pending_outgoing|pending_incoming}]}`; khớp một phần tên đăng nhập, tối đa 15.
- `GET /api/friends/suggestions` → `{ok, suggestions:[{user, avatar, displayName, bio, banner, bannerColor, mutual, mutualAvatars}]}` (tối đa 30; người chưa có quan hệ, nhiều bạn chung lên trước).
- `GET /api/friends/list` → `{ok, friends:[{user, avatar, since}], incoming:[{user, avatar}], outgoing:[{user, avatar}]}`.
- `POST /api/chat/conversations/group {name, members:[user], inviteAI?}` → `{ok, conversation:{id, type:"group", name, members}}`. Tên tối đa 60 (server cắt), không được "giống tài khoản chính thức"; `members` phải là bạn bè của mình (403 nêu tên người đầu tiên không phải bạn); `inviteAI` chỉ owner. App chưa dùng `inviteAI`.

## Phụ lục: đăng ký từ app (v51.114)

- `GET /api/auth/config` (không cần đăng nhập) → `{ok, registerEnabled}`.
- `POST /api/register {username, email, password, client:"app"}`: thành công → `200 {ok:true, code:"registered"}` KHÔNG đặt cookie (không có `client:"app"` thì như web: cookie + `redirect:true`). Lỗi nghiệp vụ trả **HTTP 200 với `ok:false`** và `code` ∈ `missingFields`, `registerLocked`, `usernameInvalid`, `emailInvalid`, `pwTooShort`, `pwWeak`, `usernameReserved`, `usernameTaken`, `emailTaken` kèm `message` tiếng Việt; Turnstile bật → `403` `captchaRequired|captchaFailed`. Luật: username `^[a-zA-Z0-9_.]{3,20}$` (đã cắt khoảng trắng), email ≤254 theo `EMAIL_RE`, mật khẩu ≥8 + chữ in hoa + chữ số + ký tự không phải chữ/số/khoảng trắng (Unicode). Mật khẩu hiện lưu plaintext trên server (ghi chú sẵn trong `auth.js`, không thuộc phạm vi đợt này).
- Sau khi tạo, app gọi `POST /api/login {client:"app", remember:true}` để nhận cặp token.

## Phụ lục: ngôn ngữ màn đăng nhập và quên mật khẩu (v51.122)

- `GET /api/auth/locale` (không cần đăng nhập, `Cache-Control: no-store`) → `{ok:true, cc, lang}`. `cc` = mã nước 2 chữ của người gọi (header Cloudflare, không có thì tra IP qua `System/geo.js`), rỗng nếu không biết; `lang` = mã ngôn ngữ theo bảng của `System/geo-lang.js` (`vi`, `en`, `ja`; nước chưa có bản dịch → `en`). Không trả IP, thành phố hay toạ độ. App chỉ tin `lang` khi `cc` không rỗng.
- `POST /api/auth/forgot {account}` (không cần đăng nhập) → `200 {ok:true, code:"forgotRecorded"}` dù tài khoản có tồn tại hay không; ghi nhận cho chủ server (`node tools/accounts-cli.js resets`), KHÔNG gửi email. `400 missingFields` (rỗng hoặc >254 ký tự), `400 parseError`, `429 rateLimited` (5 lần/giờ/IP), Turnstile bật → `403 captchaRequired|captchaFailed`.
