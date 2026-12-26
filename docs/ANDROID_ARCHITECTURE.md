# Nekoplay — Android Porting Audit & Architecture

**Upstream project:** [grapedjuice/ytm-rs](https://github.com/grapedjuice/ytm-rs) (Aeri, v0.5.0, commit `e906fcf`)  
**License:** GNU General Public License v3.0 only (`GPL-3.0-only`)  
**Android application name:** Nekoplay (`com.nekoplay.app`)

---

## 1. License & Compliance Audit

- `LICENSE` in the repository root is **GNU General Public License v3.0 (`GPL-3.0-only`)** (`Cargo.toml`: `license = "GPL-3.0-only"`).
- **Compatibility verdict:** GPL-3.0 permits creating Nekoplay as an independent native Android port and adaptation of Aeri/ytm-rs, provided:
  1. The combined work (including the Rust core, UniFFI bridge, and Android Kotlin/Compose frontend) remains licensed under **GPL-3.0-only**.
  2. All upstream copyright notices and the verbatim `LICENSE` file are preserved.
  3. Modified versions carry prominent modification notices and dates (GPL-3.0 §5a/5b).
  4. The interactive Android UI displays Appropriate Legal Notices (GPL-3.0 §5d) in **Settings → About Nekoplay** and **Open-Source Licenses**.
  5. Corresponding Source is offered alongside any distributed APK/AAB (GPL-3.0 §6).
  6. Attribution clearly credits **grapedjuice** and upstream contributors without implying official endorsement.

---

## 2. Complete Repository Module Audit

Every module in `src/` was inspected and categorized into four buckets:

### A. Platform-Independent / Directly Reusable in Rust Core (`nekoplay_core`)

| Module | Purpose | Android Readiness | Required Adaptations |
|---|---|---|---|
| `src/model.rs` | Core data types (`Track`, `Thumb`, `Card`, `Shelf`, `Chip`, `Link`, `Target`, `BrowseLink`) | Ready | Gate `Thumb::square_uv` / `wide_uv_for` (`egui::Rect`) under `#[cfg(feature = "desktop")]`. |
| `src/ytmapi.rs` | YouTube Music InnerTube `WEB_REMIX` HTTP client, visitorData, `SAPISIDHASH` signing, cookie rotation, brand channels, retry/backoff | Ready | Use `reqwest` with `rustls-tls` on Android instead of `native-tls`/OpenSSL; supply `unix_ms()` / `unix_secs()` from crate root. |
| `src/ytm.rs` | InnerTube response parsers & mutations: Home, Explore, Moods, Search, Suggestions, Album/Playlist, Artist, Library, History, Listen Again, Radio, Related, Likes/Dislikes, Playlist CRUD | Ready | Move shared page structs (`Collection`, `ArtistPage`, `ArtistRelease*`, `PlaylistSort`, `LIKE_GAP`) into `src/types.rs` and re-export from `backend.rs` so desktop code stays untouched. |
| `src/innertube.rs` | Anonymous `/player` stream resolver (`VISIONOS`, `IOS_PRODUCER`, `ANDROID_VR` album queue) — direct Opus/AAC URLs + HLS audio manifest | Ready | Pure HTTPS/JSON. Zero external binaries. |
| `src/webmusic.rs` | Signed-in `WEB_REMIX` `/player` stream resolver + `Session` management & `SAPISIDHASH` auth | Ready | Reuse `Session` + pluggable Android Keystore persistence (Android Kotlin persists encrypted session JSON; Rust holds in-memory `Session` and emits rotated cookie updates). |
| `src/tv.rs` | Signed-in YouTube TV `/player` fallback for non-Premium accounts | Ready | Pure HTTPS + `jsc::Solver`. |
| `src/jsc.rs` | Embedded QuickJS (`rquickjs`) runner executing bundled `assets/ejs/yt.solver.{lib.min,core}.js` to solve `sig` and `n` stream challenges | Ready | Cross-compiles cleanly with Android NDK clang (`aarch64-linux-android`, `x86_64-linux-android`). |
| `src/lyrics.rs` & `src/lyrics_cache.rs` | Multi-source synced lyrics (Better Lyrics proxy, Unison, BiniLyrics, LRCLib, Legato, Portato, NetEase, YouTube plain) + compressed disk cache | Ready | Gate desktop `turnstile::obtain` (only used with `YTM_LYRICS_DIRECT=1`) under `#[cfg(feature = "desktop")]`. |
| `src/audio/eq.rs` | 10-band RBJ cookbook graphic EQ with smooth parameter gliding & 10 presets | Ready | Pure Rust math + atomics. Wrap in `AndroidDspChain` for Media3 `AudioProcessor`. |
| `src/audio/limiter.rs` | -1 dBFS lookahead peak limiter (2 ms lookahead, 100 ms release) | Ready | Pure Rust math + atomics. |
| `src/audio/reverb.rs` | Dattorro plate reverb (Room / Hall / Big Hall) | Ready | Pure Rust math + atomics. |
| `src/audio/stereo.rs` | Bauer headphone crossfeed (Light/Medium/Strong), mono downmix, constant-power balance | Ready | Pure Rust math + atomics. |
| `src/locale.rs` | YouTube `hl`/`gl` language & country definitions | Ready | None. |
| `src/covers.rs` | Cover visibility atomic flag | Ready | None. |
| `src/i18n.rs` | Fluent localization loader (`tr!` macro) | Ready | Reusable as-is (`fluent-templates` + `locales/`). |
| `src/link.rs` | URL parser for YouTube / YouTube Music / Spotify links | Ready | None. |
| `src/cache.rs` | Atomic file writes and cache directory trimming | Ready | Decouple `audio_cache::DIR` constant when `desktop` feature is off. |
| `src/proxy.rs` | Shared `reqwest::Client` builder, IPv4/IPv6 fallback, bot-check detection | Ready with minor gating | Gate `wry` webview proxy helper and Windows registry lookup under `#[cfg(feature = "desktop")]`. |
| `src/hls.rs` | HLS playlist parser (`media_playlist`) and TS/ADTS unpacking | Partially needed | Playlist parsing reusable; on Android, Media3 ExoPlayer natively plays HLS manifests (`Media3-ExoPlayer-HLS`). |
| `src/history.rs` | Local SQLite listening history (`rusqlite` bundled) | Reusable | Can be reused directly or mirrored in Android Room/SQLite; `rusqlite` `bundled` compiles for Android NDK. |

### B. Modules Requiring Android-Specific Implementations

| Upstream Module | Desktop Behavior | Android Implementation |
|---|---|---|
| `src/audio.rs` | `rodio` + `cpal` desktop audio thread + `AirPlay`/`Chromecast` | **Media3 ExoPlayer** + **`MediaSessionService`** (`MusicPlaybackService.kt`) with custom **`RustDspAudioProcessor`** calling into `eq`/`stereo`/`reverb`/`limiter` in `nekoplay_core`. |
| `src/login.rs` | Spawns child process with `tao` + `wry` (WebView2/WKWebView/WebKitGTK) | Native **Android `WebView` sign-in activity/screen** (`GoogleAuthWebViewScreen.kt`) capturing `.youtube.com` cookies via `CookieManager` upon landing on `https://music.youtube.com/` with `SAPISID` / `__Secure-1PAPISID`, persisted encrypted with **Android Keystore (AES-256-GCM)**. |
| `src/vault.rs` | `keyring` (Windows Credential Manager / macOS Keychain / Linux Secret Service) + DPAPI file | **Android Keystore (`AndroidKeyStore`) AES-256-GCM** encrypted session store (`SecureSessionStore.kt`). Rust does not write plaintext session files on Android. |
| `src/media.rs` | `souvlaki` (Windows SMTC / Linux MPRIS / macOS Now Playing) + Windows taskbar thumbbar | **AndroidX Media3 `MediaSession` + `MediaSessionService`** providing lock-screen controls, notification media style, Bluetooth AVRCP, headset buttons, audio focus, and noisy-becoming handling. |
| `src/discord.rs` | `discord-rich-presence` (desktop local IPC socket/named pipe) | **Decoupled Android Discord RPC layer** (`discord/DiscordPresenceManager.kt`, `DiscordPlaybackObserver.kt`). See Section 6 for full Android compatibility investigation. |
| `src/notify.rs` | Windows Toast / Linux D-Bus desktop notifications | Android Media3 playback notification channel (managed automatically by `MediaSessionService`). |
| `src/downloads.rs` | Desktop download manager writing to `Music\Aeri` | Android scoped-storage app downloads (`DownloadsRepository.kt` + WorkManager/coroutines + offline playback index). |

### C. Desktop-Only Modules (Preserved for Desktop, Excluded from Android Target)

- `src/main.rs` & `src/ui/**` (`eframe` / `egui` desktop UI)
- `src/tray.rs` (`tray-icon` / `ksni`)
- `src/hotkeys.rs` (`global-hotkey`)
- `src/autostart.rs` (Registry / XDG autostart / LaunchAgent)
- `src/update.rs` (Desktop self-updater)
- `src/awake.rs` (Windows/macOS/Linux screensaver inhibit)
- `src/ytdlp.rs` & `src/node.rs` (Downloads desktop binaries and executes `std::process::Command` — disallowed by Android W^X / SELinux `noexec` policies and unnecessary given native `innertube` + `webmusic`/`tv` + embedded `rquickjs`)
- `src/destination.rs`, `src/airplay.rs`, `src/chromecast.rs` (Desktop network audio casting; Android uses native MediaRouter/Cast)
- `src/recognize/` (Desktop audio loopback capture via `cpal` / WASAPI / CoreAudio tap)
- `src/sing/` (Desktop ONNX Runtime worker process)
- `src/turnstile.rs` (`wry` child-process Cloudflare Turnstile)
- `src/macos.rs`, `src/dock_icon.rs`, `src/rtss.rs`, `src/backdrop.rs`, `src/renderer.rs`, `src/shader.rs`, `src/occluded.rs`, `src/fullscreen.rs`, `src/appicon.rs`

---

## 3. Cargo Dependency Compatibility Audit

| Crate | Desktop | Android (`--no-default-features --features android`) | Notes |
|---|---|---|---|
| `tokio`, `serde`, `serde_json`, `anyhow`, `bytes`, `url`, `base64`, `sha1`, `sha2`, `hmac`, `log`, `crossbeam-channel`, `uuid`, `flate2`, `roxmltree`, `unicode-normalization`, `localzone`, `fluent-templates` | Yes | Yes | Pure Rust, cross-compile cleanly. |
| `reqwest` | `default-tls` (`native-tls`) | `rustls-tls` (`rustls-tls-webpki-roots`, `gzip`, `json`, `socks`) | Avoids cross-compiling OpenSSL on Windows/Linux hosts and ships Mozilla root CAs reliably across Android API levels. |
| `rquickjs` | Yes | Yes | Compiles embedded QuickJS C library via Android NDK `clang`. Enables signed-in stream challenge solving without Node.js or yt-dlp! |
| `uniffi` | No | Yes (`0.28` / `0.29` proc-macro based) | Generates idiomatic Kotlin bindings with `suspend` / error types and JNA native loading. |
| `android_logger` | No | Yes (Android only) | Routes Rust `log::*` macros to Android Logcat (never logging cookies/tokens). |
| `eframe`, `egui`, `egui_extras`, `wgpu`, `wry`, `tao`, `souvlaki`, `rodio`, `cpal`, `rfd`, `global-hotkey`, `tray-icon`, `discord-rich-presence`, `openh264`, `ort`, `keyring`, `native-tls`, `zip`, `tar`, `liblzma`, `mdns-sd` | Yes (`desktop` feature) | **Excluded** | Gated as `optional = true` under `default = ["desktop"]`. Zero impact on desktop `cargo build --release`. |

---

## 4. YouTube Extraction & Playback Architecture on Android

A critical finding of this audit is that Aeri **already implements pure-Rust + embedded-QuickJS stream extraction** and only falls back to `yt-dlp` / `node` for rare desktop edge cases:

1. **Primary anonymous & standard playback (`innertube.rs`)**:
   - Calls YouTube InnerTube `/player` as `VISIONOS` (and `IOS_PRODUCER` for Made-for-Kids tracks).
   - Returns direct unciphered HTTPS stream URLs (`itag 251` Opus ~130–160 kbps, `itag 140` AAC-LC ~128 kbps, `itag 139` HE-AAC) with loudness metadata (`loudness_db`), duration, and content length.
   - Also provides an **HLS manifest URL (`hlsManifestUrl`, `itag 234` AAC)** fallback when progressive URLs are throttled on certain networks. Media3 ExoPlayer plays both direct progressive HTTP streams and HLS manifests natively!
2. **Signed-in Premium & age-restricted playback (`webmusic.rs` + `tv.rs` + `jsc.rs`)**:
   - Uses the user's `SAPISIDHASH`-signed session cookies against `WEB_REMIX` (`webmusic.rs`) or YouTube TV (`tv.rs`).
   - Solves `sig` and `n` URL challenges **in-process** via `rquickjs` (QuickJS embedded in `libnekoplay_core.so`) using the bundled `assets/ejs/yt.solver.{lib.min,core}.js` scripts.
   - Zero `std::process::Command`, zero external `yt-dlp` or `node` binaries!
3. **Clean separation of extraction vs playback**:
   - Rust (`nekoplay_core`) resolves `StreamResolution { url, hls_url, user_agent, headers, mime_type, duration_ms, loudness_db, bitrate_bps, is_opus, itag }`.
   - Kotlin (`MusicPlaybackService`) feeds the resolved URL/headers into **Media3 ExoPlayer**, handles buffering, seeking, audio focus, lock-screen controls, and passes decoded PCM frames through `RustDspAudioProcessor` (Rust `Eq` + `Stereo` + `Reverb` + `Limiter`).
4. **Known limitation**:
   - Age-restricted tracks on *non-Premium* accounts that also fail YouTube TV client playback cannot invoke desktop `yt-dlp` on Android; this is surfaced clearly as a typed error rather than hanging or faking playback.

---

## 5. Authentication Architecture on Android

YouTube Music's `WEB_REMIX` InnerTube API requires **first-party Google/YouTube browser cookies** (`SAPISID`, `__Secure-1PAPISID`, `__Secure-3PAPISID`, `SID`, `HSID`, `SSID`, `APISID`, etc.) to compute `SAPISIDHASH` authorization headers.

### Evaluation of Approaches

| Approach | Compatible with `WEB_REMIX` `SAPISIDHASH`? | Verdict |
|---|---|---|
| Standard Google OAuth 2.0 (`GoogleSignIn` / Credential Manager) | **No.** OAuth bearer tokens do not grant YouTube Music `WEB_REMIX` web session access or `SAPISID` cookies. | Not viable for YTM `WEB_REMIX`. |
| Chrome Custom Tabs / External Browser | **No.** Android isolates Chrome's cookie jar from the calling app; an app cannot read `.youtube.com` `HttpOnly` cookies from Chrome Custom Tabs. | Not viable without a separate external cookie-export step. |
| **Android `WebView` + `CookieManager`** | **Yes.** Loads `https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F`. Once redirected to `https://music.youtube.com/`, `CookieManager.getInstance().getCookie("https://music.youtube.com")` returns the full session cookie string including `HttpOnly` cookies (`SAPISID`, `__Secure-1PAPISID`, etc.). | **Selected approach.** Mirrors desktop `src/login.rs` safely on Android. |

### Security & Storage Guarantees

- **Zero plaintext cookie storage:** Cookies are encrypted with an **Android Keystore (`AndroidKeyStore`) AES-256-GCM key** before writing to app-private storage (`SecureSessionStore.kt`).
- **Rust does not persist raw cookies on Android:** On Android, Rust's `NekoplayEngine` receives the decrypted cookie string in memory from Kotlin at startup/sign-in, uses it for `SAPISIDHASH` headers, and returns rotated cookies via a secure callback/query so Kotlin re-encrypts them in Keystore-backed storage.
- **No logging of secrets:** Neither Kotlin nor Rust logs cookie values, `Authorization` headers, or tokens.
- **WebView hygiene:** After extracting cookies on sign-in (and on sign-out), WebView cookies and cache are cleared (`CookieManager.removeAllCookies`, `WebStorage.deleteAllData`) so stale browser sessions do not linger.
- **Documented limitation:** Google occasionally blocks embedded WebViews on strict accounts or displays anti-abuse checks if the WebView User-Agent indicates a bare WebView (`wv`). Using a clean standard mobile/desktop browser User-Agent mitigation helps, and Nekoplay also supports switching Google Brand Channels (`X-Goog-PageId`) after sign-in. If Google rejects WebView login on a specific account, the error is surfaced honestly to the user.

---

## 6. Discord Rich Presence — Android Compatibility Investigation

### Investigation Findings

- Upstream `src/discord.rs` uses the `discord-rich-presence` crate, which opens a local desktop Unix domain socket (`/run/user/$UID/discord-ipc-0`) or Windows named pipe (`\\.\pipe\discord-ipc-0`) provided by the **desktop** Discord client.
- **Android Limitation:**
  1. The official **Discord Android client does NOT expose a local IPC socket (`discord-ipc-0`)** to third-party Android apps due to Android app sandboxing and SELinux isolation.
  2. Discord's official **Social SDK / Embedded App SDK** is targeted at registered games with Discord OAuth2 / Partner integrations, not arbitrary third-party music players publishing arbitrary "Listening to" activities on Android.
  3. Publishing arbitrary `Listening` Rich Presence on Android without desktop IPC requires either:
     - **Unsupported private Gateway/user-token spoofing** (violates Discord Terms of Service and compromises account security — explicitly **prohibited** by Nekoplay's engineering rules), OR
     - **A companion desktop/local RPC bridge** (opt-in user-hosted local bridge running on the user's own PC/LAN that forwards Nekoplay's playback state to desktop Discord IPC via a user-configured endpoint).

### Nekoplay Android Discord Architecture

To satisfy Section 18 honestly, safely, and modularly without fake presence or unsafe private APIs:

1. **Decoupled architecture** in `com.nekoplay.app.discord`:
   - `DiscordPresenceManager` interface (connect, disconnect, updatePresence, updatePlaybackState, clearPresence, connectionState `StateFlow`).
   - `DiscordPresence` & `DiscordSettings` immutable data models (opt-in enable toggle, show title/artist/album/progress, clear on exit, optional companion RPC relay URL).
   - `DiscordPlaybackObserver` observing `PlaybackController` state with throttling/deduplication (track start, track change, pause, resume, seek timestamp recalculation, stop, disable) completely independent of Compose UI and isolated with error boundaries so Discord errors can never crash or interrupt playback.
   - `AndroidDiscordManager` implementation:
     - Clearly reports Android's native Discord IPC limitation in Settings (`UnsupportedOnDevice` when no companion bridge is configured) — **never pretends to be connected**.
     - Supports an optional, opt-in **Local Companion Bridge** mode (HTTP/WebSocket JSON payload sent strictly to a user-configured LAN address running a local desktop Discord IPC bridge, never requesting Discord passwords or tokens, and only sending currently playing track metadata enabled by the user).

---

## 7. Hybrid Architecture Diagram

```mermaid
flowchart TB
    subgraph Android["Android Native App (Kotlin + Jetpack Compose + Material 3)"]
        UI["Compose Screens\nHome · Search · Album · Artist · Library · Now Playing · Settings"]
        VM["ViewModels & StateFlow\n(Hilt DI)"]
        Auth["GoogleAuthWebViewScreen\n+ SecureSessionStore (Android Keystore AES-GCM)"]
        Svc["MusicPlaybackService\n(Media3 MediaSessionService + ExoPlayer)"]
        DSPBridge["RustDspAudioProcessor\n(Media3 BaseAudioProcessor)"]
        Discord["DiscordPlaybackObserver\n+ AndroidDiscordManager (Opt-in)"]
    end

    subgraph Bridge["UniFFI Kotlin <-> Rust Bridge (libnekoplay_core.so)"]
        FFI["NekoplayCore / NekoplayDsp\n(uniffi proc-macros + JNA)"]
    end

    subgraph Rust["Reusable Rust Core (src/lib.rs, --features android)"]
        YTM["ytmapi.rs + ytm.rs\n(InnerTube WEB_REMIX + rustls)"]
        Extract["innertube.rs + webmusic.rs + tv.rs + jsc.rs\n(visionOS / HLS / Embedded QuickJS)"]
        Lyrics["lyrics.rs + lyrics_cache.rs\n(Better Lyrics / Unison / LRCLib / YTM)"]
        DSP["audio/eq.rs · stereo.rs · reverb.rs · limiter.rs\n(Pure Rust DSP)"]
    end

    UI --> VM
    VM --> FFI
    Auth --> FFI
    VM --> Svc
    Svc --> DSPBridge
    Svc --> Discord
    DSPBridge --> FFI
    FFI --> YTM
    FFI --> Extract
    FFI --> Lyrics
    FFI --> DSP
```

---

## 8. Desktop Build Preservation Strategy

- Root `Cargo.toml` defines:
  - `default = ["desktop"]`
  - `desktop = [...]` (enables all upstream `eframe`/`egui`/`rodio`/`wry`/`souvlaki`/`ort` crates and `[[bin]] name = "ytm-rs"`)
  - `android = ["dep:uniffi", "dep:android_logger", "reqwest/rustls-tls"]` (compiles `[lib] name = "nekoplay_core"` with zero desktop GUI dependencies)
  - `uniffi-cli = ["uniffi/cli"]` (host-side Kotlin binding generator binary `uniffi-bindgen`)
- Running `cargo build --release` on Windows, macOS, or Linux builds the exact upstream `ytm-rs` (Aeri) desktop application unchanged.
