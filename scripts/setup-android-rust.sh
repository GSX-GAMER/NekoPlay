#!/usr/bin/env bash
set -euo pipefail

# Nekoplay Android Rust Toolchain Setup (Linux / macOS)
# Adds required Rust Android compilation targets and validates ANDROID_NDK_HOME.

echo "==> Adding Rust Android targets..."
rustup target add aarch64-linux-android
rustup target add armv7-linux-androideabi
rustup target add x86_64-linux-android

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "WARNING: ANDROID_NDK_HOME is not set."
  echo "Set ANDROID_NDK_HOME to your Android NDK r27 installation, e.g.:"
  echo "  export ANDROID_NDK_HOME=\"\$ANDROID_HOME/ndk/27.2.12479018\""
  exit 1
fi

if [[ ! -d "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt" ]]; then
  echo "ERROR: Invalid ANDROID_NDK_HOME: $ANDROID_NDK_HOME"
  exit 1
fi

echo "==> Android Rust targets and NDK verified ($ANDROID_NDK_HOME)."
