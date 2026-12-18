#!/usr/bin/env bash
# Build lõi Rust cho Android và sinh binding Kotlin vào ../Native-App/app.
# Cần: rustup (có target Android), cargo-ndk, ANDROID_NDK_HOME, mạng (tải crate uniffi).
#   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
#   cargo install cargo-ndk
set -euo pipefail
cd "$(dirname "$0")"
APP=../Native-App/app
cd uniffi
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o "../$APP/src/main/jniLibs" build --release
# binding sinh từ chính thư viện vừa build (bản host để đọc metadata)
cargo build --release
LIB=target/release/libzf_uniffi.so
cargo run --release --bin uniffi-bindgen -- generate --library "$LIB" --language kotlin --out-dir "../$APP/build/generated/uniffi"
echo "xong: jniLibs + binding Kotlin"
