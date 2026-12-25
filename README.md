# zFamily cho Android

Ứng dụng zFamily: Kotlin + Jetpack Compose, lõi Rust. Native thật, không WebView: giao diện vẽ bằng Compose (cộng vài View Java và một layout XML), đăng nhập, token, thông báo, dịch vụ nền, FCM và cuộc gọi chạy native.

Máy chủ mặc định: https://zchat.zfamily.cv

```
Native-App/   app Kotlin (package org.dzaycrazy.zfamily.next)
Core/         lõi Rust (zf-core) và cầu UniFFI sang Kotlin
Docs/         API.md, ARCHITECTURE.md
```

## Build APK

GitHub → Actions → **zFamily Android native (Rust + Kotlin)** → Run workflow.

Tải `zFamily.apk` ở mục Artifacts của lần chạy. Ô `version` để trống thì lấy `zf.version` trong `Native-App/gradle.properties`.

Bản debug ký bằng khoá do CI tự sinh, mỗi lần một khoá khác. Cài đè báo xung đột chữ ký thì gỡ bản cũ trước.

## Phiên bản

Chỉ gồm chữ cái, chữ số và dấu chấm: `0.0.2`, `0.1.0`, `1.0.0beta`. `versionCode` suy từ 3 nhóm đầu (`0.1.0` → 100, `1.2.3` → 10203).

Đổi ở `zf.version` trong `Native-App/gradle.properties`, ở ô `version` khi chạy workflow, hoặc `gradle -Pzf.version=0.0.3 :app:assembleDebug`.

## Sửa ở đâu

| Muốn đổi | Sửa |
|---|---|
| Địa chỉ server | `zf.server` trong `Native-App/gradle.properties` |
| Tên hiện dưới icon | `app_name` trong `res/values/strings.xml` |
| Tên tệp APK | `archivesName` trong `app/build.gradle.kts` và bước đặt tên trong workflow |
| URL ảnh, video, tệp trong chat | `data/media/MediaUrls.kt` |
| Màn mở app, đăng nhập | `ui/brand/`, `ui/login/` |

## Chạy test lõi Rust

```
cd Core && cargo test --offline
```

## Giấy phép

[MIT](LICENSE). Được dùng, sửa, phát hành lại, nhưng phải giữ nguyên tên tác giả dzaycrazy và thông báo bản quyền trong mọi bản sao.
