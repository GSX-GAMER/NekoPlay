# Nekoplay — Android Porting Status

Last updated: 2026-12-26 (v2.1 / v3.0 Redesigned Neko Frontend + Multi-Service Hub)  
Upstream base: `grapedjuice/ytm-rs` (`main` @ `e906fcf`, Aeri v0.5.0 / `ytm-rs-0.5.1-nightly.20261225`)

---

## v2.1 / v3.0 Redesigned Frontend & Visual QA Log (2026-12-26)

- **Design System & Typography (`Theme.kt`):** Implemented exact Sakura Neko, Calico Cream, Midnight Cat, and Matcha Mochi color tokens (`background`, `surface`, `surfaceContainerLow..Highest`, `outlineVariant`, `primary/secondary/tertiary` containers) plus `NekoMonoStyle` tabular monospace styling for timestamps, chart ranks, codec badges, and EQ dB readouts.
- **Shared Components & Navigation (`TrackComponents.kt`, `NekoplayNavHost.kt`):** Outlined + translucent-fill `NekoEmblem`, pause-aware 3-orb `NekoAmbientBackdrop`, pill `NekoPillChip`, card-styled `TrackRow` with rank/explicit pill/equalizer indicator and **Material 3 `ModalBottomSheet` Track Options**, ring-bordered circular artist cards, floating `20dp` `MiniPlayerBar` with circular primary Play/Pause FAB + `2.5dp` progress bar, and clean hairline-divided `NavigationBar`.
- **Redesigned Screens & Added Missing Features:**
  - **Home (`HomeScreen.kt`):** Hairline sticky top bar, pill mood chips, `See all` → Explore link, 2-column compact Quick-Pick grid, horizontal `surfaceContainerLow` carousels, pill `Load More Shelves`.
  - **Explore & Mood Category (`ExploreScreen.kt`):** New Releases, Charts with pill country selector, color-coded numbered Top Chart Songs, 2-column Moods & Genres grid with vertical pill color bars, and gradient-scrimmed Hero Artwork Banner on Mood Category.
  - **Search (`SearchScreen.kt`):** Pill search bar with inline primary `Go` button, card-styled Recent Searches + Neko Link Tip Card, horizontal Top Result hero card with Play FAB, and full-width pill `Load More Songs`.
  - **Album & Playlist Details (`CollectionScreen.kt`):** Centered `212dp` shadowed `24dp` artwork, full-width side-by-side `Play` + `Shuffle` pill buttons, batch **Download All**, **Save/Unsave** toggle, **Delete Playlist** dialog, and **Remove from Playlist** bottom-sheet action for owned playlists.
  - **Artist (`ArtistScreen.kt`):** `136dp` ring-bordered avatar, tabular audience/subscriber stats, side-by-side `Play Radio` + `Subscribe / Subscribed` pill buttons.
  - **Library (`LibraryScreen.kt`):** Gradient Liked Songs Hero Banner with Play FAB, 2-column Saved Playlists & Albums Grid, and signed-out Neko Connect Card with **Offline Downloads (Local)** visible directly below.
  - **Now Playing (`NowPlayingScreen.kt`):** **Swipe-down gesture to collapse**, monospace pill codec badge (`OPUS · 131 KBPS · SB`), `284dp` shadowed artwork, ThumbUp/ThumbDown/Download actions, monospace timestamps, 5-button transport row, pill secondary tool chips, translucent Karaoke Lyrics card with `-0.2s`/`+0.2s` monospace pills, and `NOW PLAYING` / `UP NEXT` Queue sections.
  - **Settings & Connected Accounts (`SettingsScreen.kt`, `ConnectedAccountsScreen.kt`):** 2×2 Neko Theme Grid with 3-dot palette previews (`Active • Dark`/`Light`), bordered `surfaceContainer` panels, and monospace EQ band/dB labels.
- **Verified Build & Live Emulator Visual QA (`Medium_Phone_API_37.0`):**
  - `.\gradlew.bat assembleDebug assembleRelease --no-daemon` — **BUILD SUCCESSFUL** (`0` errors, `0` warnings)
    - Debug APK: `43.34 MB` (`app-debug.apk`)
    - Release APK: `23.29 MB` (`app-release-unsigned.apk`, R8 + `shrinkResources`)
  - Visually inspected live on emulator across **Home**, **Explore**, **Search Suggestions & Top Result**, **MiniPlayer**, **Now Playing** (`OPUS · 131 KBPS · SB`), **Library**, **Connected Services**, **Settings (2×2 Theme Grid)**, and **Google Sign-In WebView** — **zero `AndroidRuntime:E` crashes**.

---

## v2.1 / v3.0 Reliability, Multi-Service Hub & Optimization Log (2026-12-26)

- **Google Login Deep Fix:** Removed `passive=true&uilel=3`, stripped `X-Requested-With` via `androidx.webkit:webkit:1.12.1`, preserved device Chromium UA (removing only `; wv` / `Version/4.0`), delayed cookie capture until `onPageFinished` + 1.2s settle + complete `SAPISID`+`SID`/`LOGIN_INFO` cookies, added `__Secure-3PAPISID` support in `src/webmusic.rs`, and added an InnerTube `account/account_menu` verification fallback in `src/ytmapi.rs`.
- **Self-Healing Playback (Zero Source Errors):** Multi-tier `resolve_stream(..., fallback_tier)` (Tier 0 direct → Tier 1 HLS/iOS Producer bypassing 1 MiB range cutoffs → Tier 2 fresh visitorData), exact per-stream `User-Agent`/`Origin` sync in `MusicPlaybackService`, silent auto-recovery on `PlaybackException` resuming at exact position, 20-entry/20-min LRU stream cache, and 3.5s next-track pre-fetcher.
- **Multi-Service Connected Accounts Hub:** Added **Google (YouTube Music)**, **Spotify** (in-app sign-in + upstream `src/transfer/spotify.rs` fetching personal playlists & Liked Songs), **Amazon Music** (in-app WebView sign-in & playlist extractor), **Deezer** (official open JSON API), and **Apple Music / Public Playlist URL Import** with parallel YouTube Music matching (`Play All` & `Save to YTM`).
- **RAM, Battery & Size Optimization:** ExoPlayer `DefaultLoadControl` (4 MB buffer cap, 1s start), Coil `ImageLoader` (`RGB_565`, 10% heap cap, 40 MB disk cache, shared `OkHttpClient`), compact Tokio runtime (`worker_threads(2)`, 1 MB stacks), zero-idle-wakeup progress ticker, paused ambient backdrop GPU animation, and R8 minification + resource shrinking.
- **Verified Build & Live Emulator QA (`Medium_Phone_API_37.0`):**
  - `cargo check` (desktop) — **PASS** (`0` errors, `0` warnings)
  - `cargo test --no-default-features --features android --lib android::bridge::tests` — **PASS** (`2/2`)
  - `.\gradlew.bat assembleDebug assembleRelease --no-daemon` (R8 + `shrinkResources`) — **BUILD SUCCESSFUL**
    - Debug APK: `42.80 MB` (`app-debug.apk`)
    - Release APK: **`23.23 MB`** (`app-release-unsigned.apk`, down from `35.07 MB` — **33.8% smaller!**)
  - **Live Deezer Account Connect + Match + 5-Song Stress Test:** Connected Deezer profile `2529` (`90 playlists loaded`), opened playlist (`6 tracks`), tapped **Play All**, and skipped through **5 consecutive songs** (`Depressed`, `Move Yo Body`, `Irresistible`, `Black Celebration`, `Satisfaction`) — **5/5 `state=PLAYING(3)`, `error=null`, zero Source Errors, zero crashes**!
  - **Live RAM Profile (`dumpsys meminfo com.nekoplay.app.debug` during active streaming):** Dalvik Heap **`11.8 MB`**, Native Heap **`45.9 MB`**, Total PSS **`179 MB`**.

---

## v2.0 Neko Edition Overhaul Summary

- **Google Login Rework:** Fixed async `CookieManager.removeAllCookies` race, replaced blocked Android WebView UA with clean Chrome mobile UA, merged cookies across `youtube.com` + `www.youtube.com` + `music.youtube.com`, added explicit **Finish** capture button + **Import Cookie Header** fallback, and hardened Rust `ytmapi::session_from_cookie()` (`SOCS=CAISAiAD` + `music.youtube.com` fallback verification).
- **Rewind / Forward / Seek / Transport Rework:** Added Media3 `ForwardingPlayer` (`PlaybackTransportBridge`) routing notification, lock-screen, headset, and Bluetooth controls into `PlaybackController`; added `-10s` Rewind & `+10s` Forward UI controls + 900ms seek-guard; added `playedHistory` stack for Previous and YouTube Music Radio auto-continuation for Next.
- **Search Stability & Link Resolution:** Pre-warmed `visitor_data` on init & before concurrent Search calls, added 1x retry on transient InnerTube failure, added monotonic `searchGen` + IME duplicate-query guard, explicit Search button, YouTube/YTM URL resolution, recent searches, Videos tab, and Songs Load More pagination.
- **Full Aeri Feature Parity & Cute Neko UI:** Added 4 Neko themes (**Sakura Neko**, **Calico Cream**, **Midnight Cat**, **Matcha Mochi**), custom vector `NekoEmblem` & animated `NekoAmbientBackdrop`, **Explore** tab (New Releases, Top Charts + country selector, Moods & Genres), **Karaoke word-synced Lyrics** (+ sync offset stepper & manual search), **Related** panel, **Speed & Pitch**, **Sleep Timer**, **A-B Loop**, **Song Credits**, **SponsorBlock** auto-skip, **Volume Normalization**, **Skip Silence**, **ListenBrainz** scrobbling (Keystore-encrypted token), **Uploads** library tab, and **Create Playlist**.

---

## Verified v2.0 Build & Live Emulator QA Log (2026-12-26)

1. `cargo check` (default `desktop` feature) — **PASS** (0 errors, 0 warnings; upstream Aeri desktop build preserved)
2. `cargo test --no-default-features --features android --lib android::bridge::tests` — **PASS** (`2 passed; 0 failed`)
3. `.\scripts\build-android.ps1 -Targets @('arm64-v8a','x86_64') -Profile release` — **PASS** (rebuilt `libnekoplay_core.so` & regenerated v2 UniFFI Kotlin bindings)
4. `.\gradlew.bat assembleDebug assembleRelease --no-daemon` (JDK 17, AGP 8.9.2, Kotlin 2.1.20) — **BUILD SUCCESSFUL**
   - `android/app/build/outputs/apk/debug/app-debug.apk` (`51.53 MB`)
   - `android/app/build/outputs/apk/release/app-release-unsigned.apk` (`35.07 MB`)
5. **Live Emulator QA (`Medium_Phone_API_37.0`, Android 17 `x86_64`):**
   - **Home & Explore:** Live YouTube Music shelves, mood chips, New Releases, Charts + country chips (`IN`, `Global`, `AR`, `AU`, ...), Moods & Moments tiles — **PASS**
   - **Search:** `"daft punk get lucky"` loaded cleanly on first submit with Top Result, category tabs, and Songs list (zero glitches) — **PASS**
   - **Now Playing + Rewind / Forward:** Streamed `Get Lucky` (`Opus · 134 kbps · SponsorBlock`), `MediaSession` exposed full transport actions (`actions=7340027`); 2× **+10s Forward** jumped `29.2s → 51.5s`, 1× **-10s Rewind** jumped `51.5s → 44.4s` — **PASS**
   - **Karaoke Lyrics & Related:** Word-synced lyrics (`QQ Music (Portato) (word)` + `Better Lyrics` + `BiniLyrics` chips, sync offset stepper, manual search) and live "You might also like" Related tracks — **PASS**
   - **Background Playback (Screen Off):** Under `KEYCODE_SLEEP`, `MusicPlaybackService` stayed `state=PLAYING(3)` and advanced from `50.0s` to `59.0s` — **PASS**
   - **Neko Themes & Settings:** Verified live switching between **Sakura Neko** (dark) and **Calico Cream** (warm light) + 10-band Rust EQ + ListenBrainz + Discord + About — **PASS**
   - **Google Sign-In WebView:** Loaded Google's live "Sign in to continue to YouTube" page cleanly with zero WebView block error, plus **Finish** and **Cookie Import** actions — **PASS**
   - **Runtime stability:** `adb logcat -d -s AndroidRuntime:E` empty (zero crashes) — **PASS**

---

## Milestone Overview

| Milestone | Scope | Status | Verification / Notes |
|---|---|---|---|
| **Milestone 1** — Repository Audit | Full source audit, GPL-3.0 compliance check, architecture, attribution, and build docs | **Done** | Created `ANDROID_ARCHITECTURE.md`, `ATTRIBUTION.md`, `BUILDING.md`, `PORTING_STATUS.md`. |
| **Milestone 2** — Rust Core Extraction | `src/lib.rs`, `src/types.rs`, Cargo feature gates (`default = ["desktop"]`, `android`), vendored Android ABI bindings for `rquickjs-sys`, desktop preservation | **Done** | Verified: desktop `cargo check` passes (0 errors, 0 warnings); `libnekoplay_core.so` compiled in release mode for `aarch64-linux-android` (9.61 MB) and `x86_64-linux-android` (10.29 MB). |
| **Milestone 3** — Kotlin-Rust Bridge | UniFFI `0.28` bridge (`src/android/{mod,bridge,playback,auth}.rs`), `uniffi-bindgen` host generator, Kotlin bindings (`uniffi/nekoplay_core/nekoplay_core.kt`) | **Done** | Verified: 160 KB Kotlin bindings generated; Rust DSP & bridge tests pass (`2 passed; 0 failed`); verified live on Android 17 emulator (`NekoplayCore initialized`). |
| **Milestone 4** — Native Android UI | Jetpack Compose + Material 3 app (`com.nekoplay.app`): Home, Search, Album, Playlist, Artist, Library, Now Playing, Settings, MiniPlayer, Bottom Navigation, custom branding & adaptive icon | **Done** | Verified live on `Medium_Phone_API_37.0` (`x86_64`) emulator with real YouTube Music Home shelves, mood chips, artwork, Search results, Library, and Settings. |
| **Milestone 5** — Playback & Background Service | Media3 ExoPlayer + HLS + `MediaSessionService` (`MusicPlaybackService.kt`), `PlaybackController.kt`, audio focus, lock-screen/notification controls, `RustDspAudioProcessor.kt` bridging Aeri's Rust EQ/Stereo/Reverb/Limiter | **Done** | Verified live on emulator: `visionOS` Opus 251 (133 kbps) stream played smoothly; `MediaSession` active (`PLAYING`), foreground media notification posted (`isForeground=true`), and **playback continued with the screen turned off (`KEYCODE_SLEEP`)** from `2.7s` to `20.7s`. Fixed `ENCODING_PCM_16BIT` AudioTrack compatibility found during live QA. |
| **Milestone 6** — Authentication | `GoogleAuthWebViewScreen.kt` (WebView + `CookieManager` `SAPISID` capture + automatic cleanup), `SecureSessionStore.kt` (Android Keystore AES-256-GCM), brand channel switching | **Implemented (Interactive Account Login Pending User Credentials)** | WebView auth screen, Keystore AES-256-GCM storage, and Rust `SAPISIDHASH` validation built & compiled cleanly; requires interactive user Google account credentials to test live signed-in session. |
| **Milestone 7** — Remaining Features & Discord | Synced lyrics panel (Better Lyrics syllable + QQ Music Portato verified live!), offline downloads, 10-band Rust EQ/Reverb/Crossfeed/Mono/Limiter UI, opt-in decoupled Discord Rich Presence layer (`AndroidDiscordManager` + `DiscordPlaybackObserver`) | **Done** | Verified live on emulator: Better Lyrics & QQ Music synced lyrics highlighted active lyric line in real time; fixed recursive `getEqPresets()`/`getEqBandsHz()` shadowing bug found during live QA; verified 10-band Rust EQ UI & Discord settings live. |
| **Milestone 8** — Testing & Release | Emulator end-to-end QA, Debug APK & Release APK built (`lintVitalRelease` passed) | **Done (Unsigned Release APK Built)** | Debug APK (`43.74 MB`) verified live on `Medium_Phone_API_37.0` emulator; Release APK (`app-release-unsigned.apk`, `36.12 MB`) built cleanly. Physical device testing & user release keystore signing remain optional user steps. |

---

## Verified Build & Live Emulator QA Log (2026-12-25)

1. `cargo test --no-default-features --features android --lib android::bridge::tests` — **PASS** (`2 passed; 0 failed`)
2. `.\scripts\build-android.ps1 -Targets @('arm64-v8a','x86_64') -Profile release` — **PASS**
   - `android/app/src/main/jniLibs/arm64-v8a/libnekoplay_core.so` (`9,607,624` bytes)
   - `android/app/src/main/jniLibs/x86_64/libnekoplay_core.so` (`10,294,888` bytes)
   - `android/app/src/main/java/uniffi/nekoplay_core/nekoplay_core.kt` (`160,220` bytes)
3. `cargo check` (default `desktop` feature) — **PASS** (0 errors, 0 warnings)
4. `.\gradlew.bat assembleDebug assembleRelease --no-daemon` (JDK 17, AGP 8.9.2, Kotlin 2.1.20) — **BUILD SUCCESSFUL**
   - `android/app/build/outputs/apk/debug/app-debug.apk` (`43,738,832` bytes)
   - `android/app/build/outputs/apk/release/app-release-unsigned.apk` (`36,120,635` bytes)
5. **Live Emulator QA (`Medium_Phone_API_37.0`, Android 17 `x86_64`):**
   - App boot & Rust FFI load: `NekoplayCore initialized (data_dir configured)` — **PASS**
   - Live Home feed: `music.youtube.com client 1.20261213.16.00`, mood chips + shelves + Coil cover art — **PASS**
   - Live Search: `"Night Changes"` returned Top Result, Songs, Albums, Artists, Playlists — **PASS**
   - Real Audio Playback: `VISIONOS player: 8BiLurrzFRw OK (IPv4)` -> `itag 251 (133 kbps)`, `MediaSession` `state=PLAYING(3)`, `error=null` — **PASS**
   - Synced Lyrics: Better Lyrics (syllable) & QQ Music (Portato) (word) synced live to playback position — **PASS**
   - Screen-Off Background Playback: Under `KEYCODE_SLEEP`, `MusicPlaybackService` stayed `isForeground=true` with media notification active and playback advanced from `2,737 ms` to `20,751 ms` — **PASS**
   - Library, Settings, 10-Band Rust EQ, Discord Rich Presence (Opt-In), About Nekoplay (GPL-3.0 + grapedjuice attribution): zero crashes (`AndroidRuntime:E` empty) — **PASS**

---

## Live QA Bugs Found & Fixed

1. **`ERROR_CODE_AUDIO_TRACK_INIT_FAILED` on Android Emulator HAL:** `RustDspAudioProcessor` originally output `C.ENCODING_PCM_FLOAT`, which emulator/certain device `AudioTrack` HALs reject. Updated to process in IEEE-754 float32 inside Rust and output universal `C.ENCODING_PCM_16BIT` with zero-overhead bypass when DSP is off.
2. **`StackOverflowError` opening Settings:** `NekoplayRepository.getEqPresets()` / `getEqBandsHz()` shadowed the top-level UniFFI functions of the same name. Fixed by qualifying `uniffi.nekoplay_core.getEqPresets()` and `uniffi.nekoplay_core.getEqBandsHz()`.
3. **UI Polish:** Fixed dark-mode status bar icon contrast via `SystemBarStyle.dark` in `MainActivity.kt`, auto-dismissed keyboard on search submit in `SearchScreen.kt`, and filtered blank spacer lyric lines in `NowPlayingScreen.kt`.

---

## Optional Remaining Steps for Distribution

- Test signed-in Google WebView authentication with a real Google account on a physical device or emulator.
- Optionally build `armeabi-v7a` (`.\scripts\build-android.ps1 -Targets @('arm64-v8a','armeabi-v7a','x86_64')`) if supporting 32-bit ARM devices.
- Configure a release signing keystore in `android/app/build.gradle.kts` (via environment variables or `keystore.properties`, never committed to git) to sign `app-release-unsigned.apk` or generate a signed AAB (`.\gradlew.bat bundleRelease`).
