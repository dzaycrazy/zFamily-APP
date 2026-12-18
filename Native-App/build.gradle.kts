// Phiên bản plugin/thư viện chọn theo hiểu biết, CHƯA kiểm với registry (môi trường dựng không có mạng): nếu CI báo
// không tìm thấy, chỉnh số phiên bản ở đây và app/build.gradle.kts.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
    id("com.google.dagger.hilt.android") version "2.52" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false // FCM: đọc app/google-services.json
}
