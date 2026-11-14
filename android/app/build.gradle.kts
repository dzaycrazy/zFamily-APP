plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// versionCode do CI truyền vào (-PzfVersionCode=<số lần chạy workflow>), chạy tay thì mặc định 3
val zfVersionCode = (project.findProperty("zfVersionCode") as String?)?.toIntOrNull() ?: 3

android {
    namespace = "org.dzaycrazy.zfamily"
    compileSdk = 34

    defaultConfig {
        applicationId = "org.dzaycrazy.zfamily"
        minSdk = 24
        targetSdk = 34
        versionCode = zfVersionCode
        versionName = "2.15.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // Cùng debug.keystore với bản cargo-apk cũ → cài đè được v26…v31
    signingConfigs {
        create("zf") {
            storeFile = file("../../debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("zf")
            isMinifyEnabled = false
        }
    }
    // libzfamily.so do cargo-ndk xuất vào đây (xem .github/workflows/android.yml)
    sourceSets["main"].jniLibs.srcDir("src/main/jniLibs")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
