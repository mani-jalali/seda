#!/usr/bin/env bash
# Build Seda APK without Gradle: aapt2 + javac + d8 + NDK clang + apksigner.
# Prereqs in ../toolchain: jdk17, android-sdk (platform 34, build-tools 34, ndk 26),
# cargo/rustup with aarch64-linux-android target, and TinyASR source in ../third_party/tinyasr.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TC="$ROOT/toolchain"
SDK="$TC/android-sdk"
BT="$SDK/build-tools/34.0.0"
NDK="$SDK/ndk/26.3.11579264"
export JAVA_HOME="$TC/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
export RUSTUP_HOME="$TC/rustup" CARGO_HOME="$TC/cargo"
BUILD="$ROOT/build"
mkdir -p "$BUILD/classes" "$BUILD/gen" "$BUILD/dex" "$BUILD/lib/arm64-v8a"

# 1) TinyASR static lib (GPL-3.0-or-later) for arm64
CLANG_DIR="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CLANG_DIR/aarch64-linux-android26-clang"
export CC_aarch64_linux_android="$CLANG_DIR/aarch64-linux-android26-clang"
export AR_aarch64_linux_android="$CLANG_DIR/llvm-ar"
(cd "$ROOT/third_party/tinyasr" && "$CARGO_HOME/bin/cargo" build --release \
  --features c-api --target aarch64-linux-android)
LIBTINY="$ROOT/third_party/tinyasr/target/aarch64-linux-android/release/libtinyasr.a"

# 2) JNI shared lib
"$CLANG_DIR/aarch64-linux-android26-clang" -O2 -fPIC -shared \
  -o "$BUILD/lib/arm64-v8a/libseda.so" \
  "$ROOT/app/src/main/jni/seda_jni.c" "$LIBTINY" -lm -ldl -llog

# 3) Resources + manifest + assets
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$BUILD/res.zip"
"$BT/aapt2" link -o "$BUILD/seda-unsigned.apk" \
  -I "$SDK/platforms/android-34/android.jar" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -A "$ROOT/app/src/main/assets" --java "$BUILD/gen" "$BUILD/res.zip"

# 4) Java -> dex
find "$ROOT/app/src/main/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 11 -target 11 \
  -cp "$SDK/platforms/android-34/android.jar" -d "$BUILD/classes" @"$BUILD/sources.txt"
"$BT/d8" --lib "$SDK/platforms/android-34/android.jar" --min-api 26 \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')

# 5) Package, align, sign (debug key)
cd "$BUILD"
zip -q seda-unsigned.apk -j dex/classes.dex
zip -q seda-unsigned.apk lib/arm64-v8a/libseda.so
"$BT/zipalign" -f 4 seda-unsigned.apk seda-aligned.apk
if [ ! -f "$BUILD/debug.keystore" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$BUILD/debug.keystore" \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=DizainUI,C=IR"
fi
"$BT/apksigner" sign --ks "$BUILD/debug.keystore" --ks-pass pass:android \
  --key-pass pass:android --out "$ROOT/seda.apk" seda-aligned.apk
"$BT/apksigner" verify --verbose "$ROOT/seda.apk"
ls -lh "$ROOT/seda.apk"
sha256sum "$ROOT/seda.apk"
