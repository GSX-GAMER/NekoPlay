# Build Nekoplay Rust core (libnekoplay_core.so) for Android ABIs and generate
# UniFFI Kotlin bindings into android/app/src/main/java/ (Windows PowerShell).
param(
    [string[]]$Targets = @("arm64-v8a", "x86_64"),
    [int]$ApiLevel = 26,
    [ValidateSet("release", "debug")]
    [string]$Profile = "release"
)

$ErrorActionPreference = "Stop"
$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $RootDir

$ndk = $env:ANDROID_NDK_HOME
if (-not $ndk) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
    $ndkRoot = Join-Path $sdk "ndk"
    if (Test-Path $ndkRoot) {
        $latest = Get-ChildItem $ndkRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if ($latest) { $ndk = $latest.FullName }
    }
}

$toolchain = Join-Path $ndk "toolchains\llvm\prebuilt\windows-x86_64\bin"
if (-not (Test-Path $toolchain)) {
    throw "Android NDK LLVM toolchain not found at: $toolchain"
}

$jniDir = Join-Path $RootDir "android\app\src\main\jniLibs"
$kotlinOut = Join-Path $RootDir "android\app\src\main\java"
$firstLib = $null

$abiMap = @{
    "arm64-v8a"   = @{ Triple = "aarch64-linux-android";   Clang = "aarch64-linux-android";    Env = "AARCH64_LINUX_ANDROID";   CcEnv = "aarch64_linux_android" }
    "armeabi-v7a" = @{ Triple = "armv7-linux-androideabi"; Clang = "armv7a-linux-androideabi"; Env = "ARMV7_LINUX_ANDROIDEABI"; CcEnv = "armv7_linux_androideabi" }
    "x86_64"      = @{ Triple = "x86_64-linux-android";    Clang = "x86_64-linux-android";     Env = "X86_64_LINUX_ANDROID";    CcEnv = "x86_64_linux_android" }
}

foreach ($abi in $Targets) {
    if (-not $abiMap.ContainsKey($abi)) { throw "Unsupported ABI: $abi" }
    $info = $abiMap[$abi]
    $triple = $info.Triple
    $clangCmd = Join-Path $toolchain "$($info.Clang)$ApiLevel-clang.cmd"
    $clangExe = Join-Path $toolchain "clang.exe"
    $arExe = Join-Path $toolchain "llvm-ar.exe"

    # Use clang.exe + --target flag for CC (cc-rs handles .exe cleanly on Windows) and .cmd for Cargo linker
    $env:ANDROID_NDK_HOME = $ndk
    Set-Item -Path "Env:CC_$($info.CcEnv)" -Value $clangExe
    Set-Item -Path "Env:CFLAGS_$($info.CcEnv)" -Value "--target=$($info.Clang)$ApiLevel"
    Set-Item -Path "Env:AR_$($info.CcEnv)" -Value $arExe
    Set-Item -Path "Env:CARGO_TARGET_$($info.Env)_LINKER" -Value $clangCmd
    Set-Item -Path "Env:CARGO_TARGET_$($info.Env)_AR" -Value $arExe

    $cargoArgs = @("build", "--no-default-features", "--features", "android", "--lib", "--target", $triple)
    if ($Profile -eq "release") { $cargoArgs += "--release" }

    Write-Host "==> Building nekoplay_core for $abi ($triple)..."
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $soSrc = Join-Path $RootDir "target\$triple\$Profile\libnekoplay_core.so"
    $abiOut = Join-Path $jniDir $abi
    New-Item -ItemType Directory -Force -Path $abiOut | Out-Null
    Copy-Item -Force $soSrc (Join-Path $abiOut "libnekoplay_core.so")
    Write-Host "    Copied -> $abiOut\libnekoplay_core.so"

    if (-not $firstLib) { $firstLib = $soSrc }
}

Write-Host "==> Building unstripped host cdylib and generating UniFFI Kotlin bindings..."
New-Item -ItemType Directory -Force -Path $kotlinOut | Out-Null
& cargo build --no-default-features --features android --lib
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& cargo build --no-default-features --features uniffi-cli --bin uniffi-bindgen
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$hostLib = Join-Path $RootDir "target\debug\nekoplay_core.dll"
$bindgenExe = Join-Path $RootDir "target\debug\uniffi-bindgen.exe"
& $bindgenExe generate --library $hostLib --language kotlin --out-dir $kotlinOut
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Android Rust build & UniFFI bindings complete."
