# Building Nekoplay

This repository supports **both** the original desktop application (`ytm-rs` / Aeri) and the native Android application (**Nekoplay**).

---

## Prerequisites

### Common
- **Rust toolchain** (edition 2024, `rustc` >= 1.85): https://rustup.rs/
- **Git**

### Android Build Requirements
- **JDK 17** (recommended for Android Gradle Plugin 8.x; set `JAVA_HOME` to JDK 17)
- **Android SDK** (API 35+ platform & build-tools, `ANDROID_HOME` or `ANDROID_SDK_ROOT` set)
- **Android NDK** (r27 recommended, e.g. `27.2.12479018`; set `ANDROID_NDK_HOME`)
- **Rust Android targets:**
  ```bash
  rustup target add aarch64-linux-android
  rustup target add armv7-linux-androideabi
  rustup target add x86_64-linux-android
  ```

---

## Environment Variables

| Variable | Example (Linux/macOS) | Example (Windows PowerShell) |
|---|---|---|
| `JAVA_HOME` | `/usr/lib/jvm/java-17-openjdk` | `C:\Program Files\Amazon Corretto\jdk17.0.20_12` |
| `ANDROID_HOME` | `$HOME/Android/Sdk` | `$env:LOCALAPPDATA\Android\Sdk` |
| `ANDROID_NDK_HOME` | `$ANDROID_HOME/ndk/27.2.12479018` | `$env:LOCALAPPDATA\Android\Sdk\ndk\27.2.12479018` |

---

## Building Nekoplay (Android)

### 1. Setup Rust Android targets & verify NDK

Linux / macOS:
```bash
./scripts/setup-android-rust.sh
```

Windows (PowerShell):
```powershell
.\scripts\setup-android-rust.ps1
```

### 2. Compile Rust Core (`.so`) and Generate UniFFI Kotlin Bindings

Linux / macOS:
```bash
./scripts/build-android.sh
```

Windows (PowerShell):
```powershell
.\scripts\build-android.ps1
```

This script:
1. Compiles `nekoplay_core` (`--no-default-features --features android --lib --release`) for `aarch64-linux-android` (and optionally `x86_64-linux-android` / `armv7-linux-androideabi`).
2. Copies `libnekoplay_core.so` into `android/app/src/main/jniLibs/<abi>/`.
3. Runs `uniffi-bindgen` (`cargo run --no-default-features --features android,uniffi-cli --bin uniffi-bindgen`) to generate Kotlin bindings into `android/app/src/main/java/`.

### 3. Build the Android APK

Debug APK:
```bash
cd android
./gradlew assembleDebug
```

Release APK (unsigned unless signing properties are configured):
```bash
cd android
./gradlew assembleRelease
```

On Windows PowerShell:
```powershell
cd android
.\gradlew.bat assembleDebug
```

Outputs:
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `android/app/build/outputs/apk/release/app-release.apk`

---

## Building Desktop Aeri (`ytm-rs`) — Preserved

The upstream desktop build remains the default Cargo feature (`default = ["desktop"]`):

```bash
cargo build --release
```

Output:
- Windows: `target\release\ytm-rs.exe`
- Linux/macOS: `target/release/ytm-rs`
