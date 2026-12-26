# Nekoplay Android Rust Toolchain Setup (Windows PowerShell)
$ErrorActionPreference = "Stop"

Write-Host "==> Adding Rust Android targets..."
rustup target add aarch64-linux-android
rustup target add armv7-linux-androideabi
rustup target add x86_64-linux-android

$ndk = $env:ANDROID_NDK_HOME
if (-not $ndk) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
    $ndkRoot = Join-Path $sdk "ndk"
    if (Test-Path $ndkRoot) {
        $latest = Get-ChildItem $ndkRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if ($latest) { $ndk = $latest.FullName }
    }
}

if (-not $ndk -or -not (Test-Path (Join-Path $ndk "toolchains\llvm\prebuilt\windows-x86_64\bin"))) {
    Write-Error "Android NDK not found. Set ANDROID_NDK_HOME to your NDK r27 folder."
}

Write-Host "==> Android Rust targets and NDK verified ($ndk)."
