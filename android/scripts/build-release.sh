#!/usr/bin/env bash
# Build signed Seda release APK without Gradle (same pipeline as build-apk.sh,
# but signed with release/seda-release.keystore, output in release/).
# Passwords are read from release/KEYSTORE-PASSWORDS.txt and never printed.
# The debug seda.apk at the repo root is not touched.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TC="$ROOT/toolchain"
SDK="$TC/android-sdk"
BT="$SDK/build-tools/34.0.0"
NDK="$SDK/ndk/26.3.11579264"
export JAVA_HOME="$TC/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
export RUSTUP_HOME="$TC/rustup" CARGO_HOME="$TC/cargo"
BUILD="$ROOT/build/release"
REL="$ROOT/release"
mkdir -p "$BUILD/classes" "$BUILD/gen" "$BUILD/dex" "$BUILD/lib/arm64-v8a" "$REL"

KS="$REL/seda-release.keystore"
PWFILE="$REL/KEYSTORE-PASSWORDS.txt"
[ -f "$KS" ] || { echo "missing keystore: $KS" >&2; exit 1; }
[ -f "$PWFILE" ] || { echo "missing passwords file: $PWFILE" >&2; exit 1; }
SEDA_KS_PASS="$(grep -m1 '^STORE_PASSWORD=' "$PWFILE" | cut -d= -f2-)"
SEDA_KEY_PASS="$(grep -m1 '^KEY_PASSWORD=' "$PWFILE" | cut -d= -f2-)"
KEY_ALIAS="$(grep -m1 '^KEY_ALIAS=' "$PWFILE" | cut -d= -f2-)"
[ -n "$SEDA_KS_PASS" ] && [ -n "$SEDA_KEY_PASS" ] && [ -n "$KEY_ALIAS" ] || {
  echo "passwords file incomplete" >&2; exit 1; }
export SEDA_KS_PASS SEDA_KEY_PASS

VERSION="$(grep -o 'android:versionName="[^"]*"' "$ROOT/app/src/main/AndroidManifest.xml" | head -1 | cut -d'"' -f2)"
OUT="$REL/seda-${VERSION}-release.apk"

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
rm -rf "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/classes" "$BUILD/dex"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 11 -target 11 \
  -cp "$SDK/platforms/android-34/android.jar" -d "$BUILD/classes" @"$BUILD/sources.txt"
"$BT/d8" --lib "$SDK/platforms/android-34/android.jar" --min-api 26 \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')

# 5) Package, align, sign (release key, v2+v3; minSdk 26 so no v1 needed)
cd "$BUILD"
zip -q seda-unsigned.apk -j dex/classes.dex
zip -q seda-unsigned.apk lib/arm64-v8a/libseda.so
"$BT/zipalign" -f -p 4 seda-unsigned.apk seda-aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass env:SEDA_KS_PASS --key-pass env:SEDA_KEY_PASS \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" seda-aligned.apk
unset SEDA_KS_PASS SEDA_KEY_PASS
"$BT/zipalign" -c -p 4 "$OUT"
"$BT/apksigner" verify --verbose --print-certs "$OUT"
ls -lh "$OUT"
sha256sum "$OUT"
