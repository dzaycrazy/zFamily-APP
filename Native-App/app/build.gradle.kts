plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("com.google.gms.google-services")
}

val serverUrl: String = (project.findProperty("zf.server") as String?) ?: "https://zchat.zfamily.cv"

// Phiên bản: `zf.version` trong gradle.properties, CI ghi đè bằng -Pzf.version=... (ô "version" của workflow).
// Chỉ nhận chữ cái và chữ số, các nhóm cách nhau bằng dấu chấm (0.0.2, 1.0.0beta); gạch ngang, gạch dưới, dấu cộng, khoảng trắng... bị từ chối.
val zfVersion: String = ((project.findProperty("zf.version") as String?)?.trim()).orEmpty()
require(Regex("[0-9A-Za-z]+(\\.[0-9A-Za-z]+)*").matches(zfVersion)) {
    "zf.version \"$zfVersion\" không hợp lệ: chỉ dùng chữ cái, chữ số và dấu chấm giữa các nhóm (vd 0.0.2, 1.0.0beta)"
}
// versionCode suy từ 3 nhóm đầu (chỉ lấy phần số đứng đầu mỗi nhóm): 0.0.2 -> 2, 0.1.0 -> 100, 1.2.3 -> 10203. Mỗi nhóm tối đa 99.
val zfVersionCode: Int = zfVersion.split('.').let { parts ->
    fun num(i: Int): Int = Regex("^[0-9]+").find(parts.getOrElse(i) { "0" })?.value?.toIntOrNull() ?: 0
    require((0..2).all { num(it) in 0..99 }) { "zf.version \"$zfVersion\": mỗi nhóm số trong 3 nhóm đầu phải từ 0 đến 99" }
    num(0) * 10000 + num(1) * 100 + num(2)
}

// APK ra là zFamily-debug.apk (không còn app-debug.apk); workflow đổi tiếp thành zFamily.apk để tải thẳng.
configure<BasePluginExtension> { archivesName.set("zFamily") }

android {
    namespace = "org.dzaycrazy.zfamily.next"
    compileSdk = 35

    defaultConfig {
        // khác appId bản WebView (org.dzaycrazy.zfamily) để cài song song khi thử
        applicationId = "org.dzaycrazy.zfamily.next"
        minSdk = 26
        targetSdk = 35
        versionCode = zfVersionCode
        versionName = zfVersion
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            // chưa có keystore phát hành: bản release phải ký riêng (xem Readme.md, phase 8)
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions { unitTests.isReturnDefaultValues = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }

    sourceSets["main"].java.srcDir("build/generated/uniffi") // binding do ../Core/build-android.sh sinh
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Mạng: Retrofit + OkHttp (HTTP), SSE tự đọc bằng OkHttp (server không có WebSocket)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // DI
    implementation("com.google.dagger:hilt-android:2.52")
    ksp("com.google.dagger:hilt-compiler:2.52")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Lưu cục bộ: Room (tin nhắn, danh sách, hàng đợi gửi) + DataStore (phiên, cài đặt)
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Ảnh/GIF/avatar (Coil dùng chung OkHttp nên ảnh cũng đi kèm token) và phát video/thoại (Media3 ExoPlayer qua OkHttp, có Range)
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0") // sticker dựng sẵn của server là SVG
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")

    // Mã hoá mã QR hồ sơ (View Java `QrView`); chỉ phần ghi, không dùng phần đọc ảnh của ZXing
    implementation("com.google.zxing:core:3.5.3")

    // WebRTC (bản dựng sẵn của Stream, nhận cập nhật đều; cách thay bằng bản khác: xem Docs/ARCHITECTURE.md mục 6)
    implementation("io.getstream:stream-webrtc-android:1.3.9")

    // Tin đẩy FCM khi app đã tắt (cần app/google-services.json; xem Docs/ARCHITECTURE.md mục tin đẩy)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    // UniFFI (Kotlin) nạp .so qua JNA
    implementation("net.java.dev.jna:jna:5.15.0@aar")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
