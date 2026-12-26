#!/usr/bin/env bash
set -euo pipefail

# Build Nekoplay Rust core (libnekoplay_core.so) for Android ABIs and generate
# UniFFI Kotlin bindings into android/app/src/main/java/.
#
# Usage:
#   ./scripts/build-android.sh                 # builds arm64-v8a + x86_64
#   TARGETS="arm64-v8a" ./scripts/build-android.sh
#   TARGETS="arm64-v8a armeabi-v7a x86_64" ./scripts/build-android.sh

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

API_LEVEL="${ANDROID_API_LEVEL:-26}"
TARGETS="${TARGETS:-arm64-v8a x86_64}"
PROFILE="${CARGO_PROFILE:-release}"
JNI_DIR="$ROOT_DIR/android/app/src/main/jniLibs"
KOTLIN_OUT="$ROOT_DIR/android/app/src/main/java"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME must be set (e.g. \$ANDROID_HOME/ndk/27.2.12479018)."
  exit 1
fi

HOST_TAG=""
case "$(uname -s)" in
  Linux*)  HOST_TAG="linux-x86_64" ;;
  Darwin*) HOST_TAG="darwin-x86_64" ;;
  *)       echo "Unsupported host OS: $(uname -s)"; exit 1 ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
if [[ ! -d "$TOOLCHAIN" ]]; then
  echo "ERROR: NDK LLVM toolchain not found at $TOOLCHAIN"
  exit 1
fi

CARGO_FLAGS=(--no-default-features --features android --lib)
if [[ "$PROFILE" == "release" ]]; then
  CARGO_FLAGS+=(--release)
fi

FIRST_LIB=""

build_abi() {
  local abi="$1"
  local target="$2"
  local clang_prefix="$3"
  local env_target="$4"

  local cc="$TOOLCHAIN/${clang_prefix}${API_LEVEL}-clang"
  local ar="$TOOLCHAIN/llvm-ar"

  echo "==> Building nekoplay_core for $abi ($target)..."
  env \
    "CC_${target//-/_}=$cc" \
    "AR_${target//-/_}=$ar" \
    "CARGO_TARGET_${env_target}_LINKER=$cc" \
    "CARGO_TARGET_${env_target}_AR=$ar" \
    cargo build "${CARGO_FLAGS[@]}" --target "$target"

  local so_src="$ROOT_DIR/target/$target/$PROFILE/libnekoplay_core.so"
  local so_dst="$JNI_DIR/$abi/libnekoplay_core.so"
  mkdir -p "$JNI_DIR/$abi"
  cp "$so_src" "$so_dst"
  echo "    Copied -> $so_dst"

  if [[ -z "$FIRST_LIB" ]]; then
    FIRST_LIB="$so_src"
  fi
}

for abi in $TARGETS; do
  case "$abi" in
    arm64-v8a)   build_abi "arm64-v8a"   "aarch64-linux-android"     "aarch64-linux-android"   "AARCH64_LINUX_ANDROID" ;;
    armeabi-v7a) build_abi "armeabi-v7a" "armv7-linux-androideabi"   "armv7a-linux-androideabi" "ARMV7_LINUX_ANDROIDEABI" ;;
    x86_64)      build_abi "x86_64"      "x86_64-linux-android"      "x86_64-linux-android"    "X86_64_LINUX_ANDROID" ;;
    *)           echo "Unknown ABI: $abi"; exit 1 ;;
  esac
done

echo "==> Building unstripped host cdylib and generating UniFFI Kotlin bindings..."
mkdir -p "$KOTLIN_OUT"
cargo build --no-default-features --features android --lib
cargo build --no-default-features --features uniffi-cli --bin uniffi-bindgen
HOST_EXT="so"
if [[ "$(uname -s)" == Darwin* ]]; then HOST_EXT="dylib"; fi
"$ROOT_DIR/target/debug/uniffi-bindgen" generate --library "$ROOT_DIR/target/debug/libnekoplay_core.$HOST_EXT" --language kotlin --out-dir "$KOTLIN_OUT"

echo "==> Android Rust build & UniFFI bindings complete."
