# Project: Nekoplay (v3.1 — Lossless FLAC, High Refresh Rate & Material 3 Expressive Edition) — Native Android Port of Aeri

> **Document Version:** 3.1 (Revised & Expanded Specification — December 2026)  
> **Nekoplay Android Creator:** **GSX-GAMER** (https://github.com/GSX-GAMER)  
> **Contributor:** **Antigravity** (Google DeepMind)  
> **Original Repository:** https://github.com/grapedjuice/ytm-rs  
> **Original Project:** ytm-rs (subsequently renamed **Aeri**) by **grapedjuice**  
> **Android Port Name:** **Nekoplay** (`com.nekoplay.app`)  
> **License:** GNU General Public License v3.0 only (`GPL-3.0-only`)

---

## Prompt Changelog & Upgrades (v1.0 → v2.0)

This specification refines and expands the original Nekoplay Android porting prompt with the following improvements and required fixes:

1. **Cute Neko / Cat-Themed Native Android UI (Aeri Feature Parity):**
   - Preserve and bring over **every mobile-appropriate feature and UI capability** from upstream Aeri (Home feed & mood chips, Explore with New Releases / Charts / Moods & Genres, Search with suggestions & URL paste resolution, Albums, Artists, Playlists, Library including Liked Songs / History / Uploads / Offline Downloads, Now Playing with animated ambient cover-art backdrop, karaoke word-by-word synced lyrics + timing offset, Up Next Queue, Related songs, Song Credits, Playback Speed & Pitch, Sleep Timer, A-B Loop repeat, SponsorBlock skip segments, Volume Normalization, 10-Band Rust Equalizer, Dattorro Reverb, Bauer Crossfeed, Mono/Balance, Peak Limiter, ListenBrainz scrobbling, and opt-in Discord Rich Presence).
   - Re-skin the native Jetpack Compose + Material 3 experience with a cohesive, polished **Neko / Cat aesthetic** optimized for Android phones: custom cat-ear & paw iconography, curated Neko theme presets (*Sakura Neko Dark*, *Calico Cream Light*, *Midnight Black Cat AMOLED*, *Matcha Mochi*, plus *Material You Dynamic Color*), drifting ambient album-art glow, smooth gesture-friendly controls, and playful Neko micro-copy.
2. **Backend & API Layer Rework (`src/ytmapi.rs`, `src/android/`):**
   - Pre-warm InnerTube `visitorData` and client version before concurrent search/browse calls so parallel requests never contend or stall on cold start.
   - Add resilient retry/fallback handling in Search (serializing initial `visitorData` warm-up, running lead/songs/videos/albums/artists/playlists with per-section resilience, exposing pagination `search_more`, and parsing pasted YouTube / YouTube Music URLs via `link::parse`).
   - Expand the UniFFI Rust API to expose **Explore** (New Releases, Charts by country, Moods & Genres, Mood category pages), **Listen Again**, **Uploads**, **Song Rating** (`like`/`dislike`/`indifferent`), **Song Credits**, **Related shelves**, **Playlist CRUD** (create, add, remove, delete), **SponsorBlock** skip segments (`src/sponsorblock.rs`), **Manual Lyrics Search** (`lyrics::Client::search_manual`), and **ListenBrainz** scrobbling (`src/listenbrainz.rs`).
   - Add stream auto-refresh on HTTP 403/expiry and keep all third-party network calls cleanly abstracted behind `reqwest/rustls-tls`.
3. **Authentication Rework (Fixing WebView Sign-In):**
   - Eliminate the async `CookieManager.removeAllCookies` race condition by chaining `loadUrl` inside the `removeAllCookies` callback.
   - Use a clean standard mobile Chrome User-Agent (stripping `; wv` and `Version/4.0`) so Google Sign-In does not reject the embedded WebView.
   - Merge cookies across `https://music.youtube.com`, `https://www.youtube.com`, and `https://youtube.com` so `SAPISID` / `__Secure-1PAPISID` / `SID` are always captured reliably.
   - Upgrade Rust `ytmapi::Api::session_from_cookie` to fall back to `https://music.youtube.com/` verification (and preserve `SOCS` consent cookie) with clear diagnostics.
   - Provide an explicit **"Finish Sign-In"** button inside the WebView bar plus a secure **"Import Cookie Header"** fallback for accounts with strict WebView challenges — all persisted exclusively in **Android Keystore (AES-256-GCM)**.
4. **Playback Transport, Rewind, Forward & Seeking Rework:**
   - Wire a custom Media3 `ForwardingPlayer` inside `MusicPlaybackService` so **Next**, **Previous**, **-10s Rewind**, **+10s Forward**, and **Seek** work identically from the UI, lock screen, notification shade, headset buttons, and Bluetooth AVRCP.
   - Implement a seek-guard window so periodic progress polling never snaps the seek bar backward while ExoPlayer seeks or buffers.
   - Add dedicated **-10s Rewind** and **+10s Forward** transport controls in Now Playing, history-backed **Previous**, and Radio-backed **Next** auto-continuation when reaching the end of a queue.
   - Wire **Volume Normalization** (from InnerTube `loudnessDb`), **Skip Silence**, **Playback Speed & Pitch**, **Sleep Timer**, **A-B Loop**, and **SponsorBlock** automatic non-music skipping into `PlaybackController`.
   - Ensure `RustDspAudioProcessor` outputs universal `ENCODING_PCM_16BIT` after float32 Rust DSP processing for 100% Android HAL/emulator compatibility.

---

## 1. Role & Core Vision

Act as a senior Android engineer, Rust engineer, and software architect. Transform the existing open-source **Aeri** (`ytm-rs`) repository into **Nekoplay**, a fully functional, native Android music application powered by the shared Rust backend.

- Work directly with the existing upstream codebase; preserve and reuse its Rust core rather than rewriting from scratch or wrapping a desktop UI in a WebView.
- Deliver a **native Android experience** built entirely with Kotlin, Jetpack Compose, Material 3, and AndroidX Media3.
- Give the app a **cute, polished Neko / Cat identity** while maintaining Aeri's clean, fluid, music-first craftsmanship.
- Keep the original desktop **Aeri (`ytm-rs`)** application intact and buildable.

---

## 2. Technology Stack

### Android Frontend (`android/`)
- Kotlin 2.1+, Jetpack Compose, Material 3
- Navigation Compose, Lifecycle ViewModel Compose, Coroutines & StateFlow
- Hilt (DI via KSP), Coil (image loading), DataStore Preferences
- Android Keystore (`AndroidKeyStore`, AES-256-GCM) for session secrets
- AndroidX Media3 (`ExoPlayer`, `ExoPlayer-HLS`, `MediaSessionService`, `MediaSession`, `OkHttpDataSource`)

### Reusable Rust Core (`src/lib.rs`, `src/android/`)
- Rust (edition 2024), Cargo feature gates (`default = ["desktop"]`, `android`)
- Tokio multi-threaded runtime, Reqwest (`rustls-tls` on Android, `default-tls` on desktop)
- UniFFI (`0.28`) + JNA AAR for Kotlin-Rust interoperability
- Embedded QuickJS (`rquickjs` + vendored Android ABI bindings in `vendor/rquickjs-sys`) executing bundled `assets/ejs/yt.solver.{lib.min,core}.js`
- Reused upstream modules: `ytmapi`, `ytm`, `innertube`, `webmusic`, `tv`, `jsc`, `lyrics`, `lyrics_cache`, `sponsorblock`, `listenbrainz`, `model`, `types`, `link`, `locale`, `covers`, `cache`, `proxy`, `i18n`, and pure-Rust DSP (`audio/eq.rs`, `audio/stereo.rs`, `audio/reverb.rs`, `audio/limiter.rs`)
- Compiled Android ABIs: `arm64-v8a`, `x86_64` (emulator), and optional `armeabi-v7a`

---

## 3. Target Hybrid Architecture

```text
NekoPlay/
├── android/
│   ├── app/src/main/
│   │   ├── java/
│   │   │   ├── com/nekoplay/app/
│   │   │   │   ├── MainActivity.kt & NekoplayApp.kt
│   │   │   │   ├── ui/
│   │   │   │   │   ├── theme/        (Neko theme palettes + animated backdrops)
│   │   │   │   │   ├── components/   (Neko emblems, TrackRow, MediaCard, MiniPlayer)
│   │   │   │   │   ├── navigation/   (5-tab BottomBar + Expandable Now Playing)
│   │   │   │   │   └── screens/      (Home, Explore, Search, Album/Playlist, Artist, Library, Now Playing, Settings)
│   │   │   │   ├── player/           (PlaybackController, RustDspAudioProcessor)
│   │   │   │   ├── service/          (MusicPlaybackService + ForwardingPlayer)
│   │   │   │   ├── auth/             (GoogleAuthWebViewScreen, SecureSessionStore)
│   │   │   │   ├── discord/          (DiscordPresenceManager, AndroidDiscordManager, DiscordPlaybackObserver)
│   │   │   │   ├── domain/           (Models)
│   │   │   │   ├── repository/       (NekoplayRepository + Offline Downloads)
│   │   │   │   ├── settings/         (SettingsDataStore)
│   │   │   │   └── di/               (Hilt AppModule)
│   │   │   └── uniffi/nekoplay_core/ (Generated UniFFI Kotlin bindings)
│   │   ├── jniLibs/                  (arm64-v8a / x86_64 libnekoplay_core.so)
│   │   ├── res/
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts, settings.gradle.kts, gradle.properties
├── src/
│   ├── lib.rs, main.rs, types.rs
│   ├── android/                      (mod.rs, bridge.rs, playback.rs, auth.rs)
│   ├── bin/uniffi_bindgen.rs
│   └── existing upstream Rust modules...
├── vendor/                           (epaint, souvlaki, winit, rquickjs-sys)
├── scripts/                          (build-android.{sh,ps1}, setup-android-rust.{sh,ps1})
├── docs/                             (ANDROID_ARCHITECTURE.md, BUILDING.md, PORTING_STATUS.md, ATTRIBUTION.md)
├── Cargo.toml, Cargo.lock, LICENSE, README.md, NekoPlay.md
```

---

## 4. Reworked Rust-Kotlin Bridge & Backend API

All network operations run off the Android UI thread via `NekoplayRepository` (`Dispatchers.IO`) calling `NekoplayCore` (Tokio multi-threaded runtime).

### Discovery & Browsing
- `get_home(params, include_videos)` & `get_home_more(continuation, include_videos)`
- `get_explore(country)` (New Releases, Top Charts, Country list, Moods & Genres)
- `get_mood_category(params)` (Mood & Genre detail shelves)
- `get_listen_again(params)` & `get_listen_again_more(continuation)`
- `search(query)` (Pre-warmed visitorData, resilient multi-section fetch, automatic retry) & `search_more(continuation)` & `get_search_suggestions(input)`
- `resolve_link(url)` (Parse and open pasted YouTube / YouTube Music song, album, artist, or playlist URLs)
- `get_album(album_id)`, `get_playlist(playlist_id, limit)`, `get_artist(artist_id)`
- `get_radio(video_id, mix_id, limit)`, `get_related(video_id)`, `get_song_credits(video_id)`

### Lyrics, SponsorBlock & Scrobbling
- `get_lyrics(video_id, title, artist, album, duration_secs)` — Word/syllable/line/plain lyrics from Better Lyrics proxy, Unison, BiniLyrics, LRCLib, QQ Music (Portato), Legato, and YouTube Music
- `search_lyrics_manual(video_id, title, artist, album, duration_secs)`
- `get_sponsorblock_segments(video_id)` — Privacy-preserving SHA-256 prefix lookup (`music_offtopic`, `sponsor`, `selfpromo`, `interaction`)
- `submit_listenbrainz_now_playing(...)` / `submit_listenbrainz_listen(...)` (opt-in user token stored in Android Keystore)

### Playback Stream Extraction & Rust DSP
- `resolve_stream(video_id, prefer_opus)` — Pure-Rust extraction chain:
  1. Signed-in Premium `web_music` + embedded QuickJS (`rquickjs`)
  2. Anonymous `VISIONOS` direct unciphered Opus 251 / AAC 140
  3. `VISIONOS` HLS `itag 234` AAC manifest (native ExoPlayer HLS)
  4. `IOS_PRODUCER` (Made for Kids)
  5. Signed-in YouTube `TV` + embedded QuickJS
- `NekoplayDsp` — Real-time `Eq` (10-band RBJ cookbook + 10 presets + no-clip) → `Stereo` (Bauer crossfeed / mono / balance) → `Reverb` (Dattorro Room/Hall/Big Hall) → `Limiter` (-1 dBFS lookahead)

### Library, Playlists & Account
- `get_library()`, `get_liked_songs(limit)`, `get_history()`, `get_uploads()`
- `get_song_rating(video_id)`, `set_like(video_id, like)`, `dislike(video_id)`
- `set_subscribed(channel_id, subscribed)`, `save_collection(playlist_id, save)`
- `create_playlist(title, video_ids)`, `add_to_playlist(playlist_id, video_ids)`, `remove_from_playlist(playlist_id, video_id, set_video_id)`, `delete_playlist(playlist_id)`
- `sign_in_with_cookie(cookie)`, `restore_session_json(session_json)`, `export_session_json()`, `get_account_info()`, `get_channels()`, `switch_channel(page_id)`, `sign_out()`

---

## 5. Authentication Standards

- Use **Android WebView + `CookieManager`** loading `https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F` with:
  - Deterministic cookie cleanup via `removeAllCookies { loadUrl(...) }` before login and after extraction.
  - Clean mobile Chrome User-Agent without `; wv` / `Version/4.0` WebView markers.
  - Merged cookie extraction across `music.youtube.com`, `www.youtube.com`, and `youtube.com`.
  - Automatic detection on landing at `music.youtube.com` **plus** manual "Complete Sign-In" and "Import Cookie Header" fallback options.
- Store all sessions encrypted with **Android Keystore AES-256-GCM** (`SecureSessionStore.kt`). Never write plaintext cookies or log secrets.
- Clearly surface validation errors and documented Google WebView limitations.

---

## 6. Cute Neko / Cat UI & Full Feature Screens

### Neko Theme System
- **Sakura Neko (Dark — Default):** Deep plush night surface, sakura-pink primary, pastel lavender secondary, warm high-contrast text.
- **Calico Cream (Light):** Warm milk-tea background, berry-coral primary, cozy caramel accents.
- **Midnight Black Cat (AMOLED):** Pure `#07060A` black, vivid sakura-crimson accents.
- **Matcha Mochi (Dark):** Deep forest-matcha surfaces, soft mint-green primary.
- Optional **Material You Dynamic Colors** (Android 12+).

### Required Screens & Navigation
1. **Home:** Nekoplay cat-ears top bar, mood filter chips, personalized shelves, Listen Again, Quick Picks, Load More, Refresh.
2. **Explore:** New Releases albums/singles, Top Charts (with country picker), Moods & Genres browser opening category shelves.
3. **Search:** Instant debounced suggestions, URL/link paste detection (YouTube / YTM links), explicit Search action button, recent searches, resilient filter tabs (All, Songs, Videos, Albums, Artists, Playlists), Load More, clean loading/empty/error states with Retry.
4. **Album & Playlist (`CollectionScreen`):** Large artwork, metadata, Play, Shuffle, Save to Library, Download All, full track list with overflow menu (Play Next, Add to Queue, Download, Add to Playlist, Go to Album/Artist, Song Credits).
5. **Artist:** Banner/avatar, monthly audience & subscribers, Subscribe button, Play Top Songs, Popular Tracks, Albums/Singles shelves, Playlists, Similar Artists.
6. **Library:** Filter chips for Liked Songs, Playlists, Albums, Artists, History, Uploads, Offline Downloads (with Create Playlist dialog and Delete Download support).
7. **Now Playing (Expandable Sheet over MiniPlayer):**
   - Animated ambient album-art gradient backdrop.
   - Panel switcher: **Player**, **Karaoke Lyrics** (word/syllable/line synced + tap-to-seek + timing offset `-2s..+2s` + provider switcher), **Queue** (reorder/jump/remove), **Related** (radio & similar shelves).
   - Full transport controls: **Shuffle**, **Previous**, **-10s Rewind**, **Play/Pause**, **+10s Forward**, **Next**, **Repeat (Off/All/One)**, smooth seek bar with seek-guard.
   - Quick tools strip: **Like/Dislike**, **Sleep Timer**, **Speed & Pitch**, **A-B Loop**, **Audio DSP / EQ**, **Download**, **Song Credits**, **Stream Quality badge**.
8. **Settings:**
   - **Account** (Sign in with Google WebView, Import Cookie fallback, Switch Brand Channel, Sign out).
   - **Appearance & Neko Themes** (Sakura Neko, Calico Cream, Midnight Black Cat, Matcha Mochi, Dynamic Color).
   - **Playback** (Prefer Opus, Autoplay Radio, Volume Normalization, Skip Silence, SponsorBlock auto-skip, Show Podcasts, Restricted Mode).
   - **Audio DSP & Equalizer (Rust Engine)** (10-Band EQ + 10 presets + Auto-headroom, Dattorro Reverb + Room/Hall/Big Hall, Bauer Headphone Crossfeed, Mono, L/R Balance, -1 dBFS Peak Limiter).
   - **Connections:** **Discord Rich Presence** (opt-in, honest Android IPC status, companion bridge URL, granular privacy toggles) & **ListenBrainz** (opt-in token stored in Android Keystore).
   - **Downloads & Storage** (Downloaded count, Clear cache).
   - **About Nekoplay** (Version, full upstream attribution to **grapedjuice** / `ytm-rs` / Aeri, `GPL-3.0-only` Legal Notice, Open-Source Licenses dialog).

---

## 7. Background Playback & Media3 Integration

- Foreground `MusicPlaybackService` (`MediaSessionService`, `foregroundServiceType="mediaPlayback"`).
- Custom `ForwardingPlayer` wrapping `ExoPlayer` so notification, lock-screen, headset, and Bluetooth `Next`, `Previous`, `SeekBack`, `SeekForward`, and `SeekTo` events route seamlessly through `PlaybackController`'s queue and history.
- Audio Focus, Audio Becoming Noisy (headphone unplug pause), Network Wake Lock, and `RustDspAudioProcessor` outputting universal `ENCODING_PCM_16BIT`.
- Verified to keep playing smoothly with the screen turned off.

---

## 8. Discord Rich Presence (Opt-In & Honest)

- Decoupled layer under `com.nekoplay.app.discord` (`DiscordPresenceManager`, `DiscordPresence`, `DiscordSettings`, `AndroidDiscordManager`, `DiscordPlaybackObserver`).
- Never requests Discord credentials/tokens and never calls unsupported private Discord Gateway endpoints.
- Honestly reports Android's lack of local `discord-ipc` socket exposure and supports an optional user-configured local companion RPC bridge with throttling, exponential backoff, and strict failure isolation so playback is never affected.

---

## 9. Attribution, Licensing & Engineering Rules

- Preserve `GPL-3.0-only` (`LICENSE`) across the entire combined work.
- Credit **grapedjuice** and `https://github.com/grapedjuice/ytm-rs` in `README.md`, `docs/ATTRIBUTION.md`, and the Android About screen without implying official endorsement.
- Never break the desktop `ytm-rs` / Aeri build (`cargo check` / `cargo build --release`).
- Never fabricate data, never leave non-functional buttons, never block the UI thread, never log tokens/cookies, and verify every milestone with real executed builds and emulator/device tests.

---

## 10. v2.1 / v3.0 Reliability, Multi-Service Accounts & Resource Optimization Update (2026-12-26)

1. **Google Sign-In Deep Fix:**
   - Removed deprecated `passive=true&uilel=3` parameters from `GoogleAuthWebViewScreen` (now matches upstream Aeri's exact `ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F`).
   - Stripped Android's `X-Requested-With` WebView header via AndroidX WebKit (`REQUESTED_WITH_HEADER_ALLOW_LIST`) and preserved the device's real Chromium UA (stripping only `; wv` / `Version/4.0`) so Client Hints match.
   - Waits for `onPageFinished` on `music.youtube.com` + 1.2s cookie settle delay + requires complete `SAPISID` + session (`SID`/`__Secure-1PSID`/`LOGIN_INFO`) cookies before capturing.
   - Added `__Secure-3PAPISID` support in `Session::has_auth_cookie()` and an InnerTube `account/account_menu` verification fallback in `ytmapi::session_from_cookie()`.
2. **Zero "Source Error" Self-Healing Playback Engine:**
   - Multi-tier Rust stream fallback (`resolve_stream(video_id, prefer_opus, fallback_tier)`): Tier 0 fast direct → Tier 1 HLS manifest (`visionos_hls`, immune to 1 MiB progressive cutoffs) / `ios_producer` → Tier 2 fresh `visitor_data` + alternate clients.
   - Synchronized per-stream `User-Agent` and `Origin` into `MusicPlaybackService`'s `OkHttpDataSource` for both progressive and HLS requests.
   - Automatic `PlaybackController.onPlayerError` recovery (up to 2 silent fallback retries resuming at exact `positionMs`) + 20-minute LRU stream URL cache + background next-track pre-fetcher.
3. **Connected Services & Multi-Service Playlist Hub (`ConnectedAccountsScreen`):**
   - **YouTube Music (Google)**, **Spotify** (in-app `accounts.spotify.com` sign-in + upstream `spotify::Client` fetching personal playlists & Liked Songs), **Amazon Music** (in-app sign-in & playlist page extractor), **Deezer** (open official JSON API for user accounts & playlists), and **Apple Music / Universal Playlist Link Import**, all backed by parallel Rust YouTube Music track matching (`match_external_tracks`) for 1-tap **Play All** or **Save to YTM**.
4. **Minimal RAM, CPU, GPU & APK Footprint:**
   - Memory-capped ExoPlayer `DefaultLoadControl` (6 MB target buffer tuned for 24-bit FLAC bursts, 1s playback start).
   - Shared `OkHttpClient` connection pool + tuned Coil `ImageLoader` (10% heap cap, 40 MB disk cache, `RGB_565` bitmaps halving artwork RAM).
   - Compact Rust Tokio runtime (`worker_threads(2)`, `max_blocking_threads(4)`, 1 MB thread stacks).
   - Zero-idle-wakeup progress ticker (suspends when paused) and paused GPU animation in `NekoAmbientBackdrop` and `NekoCompanionOverlay`.
   - R8 code minification + resource shrinking enabled for Release APKs.

---

## 11. v3.1 Secondary Monochrome FLAC Source, 90–165Hz+ Optimization, Material 3 Expressive & 3D Neko Companion (2026-12-26)

1. **Secondary Lossless FLAC Streaming Engine (`src/android/monochrome.rs` + Media3 DASH/FLAC):**
   - Integrated **Monochrome (`https://monochrome.st/`)** as a secondary lossless FLAC audio source alongside YouTube Music:
     - Dynamic mirror discovery from `https://monochrome.st/instances.json` (15-min cache) merged with built-in defaults and an optional user-configured custom Monochrome / HiFi instance URL (`https://` or local `http://`).
     - Fast-fail 5s total budget & 2-minute per-mirror failure cooldown so unreachable/ISP-filtered mirrors never stall playback.
     - Smart normalized title/artist/duration scoring (`pick_best_candidate`) rejecting mismatched karaoke/slowed/tribute tracks.
     - Full support for both direct **16-bit FLAC BTS JSON manifests** (`audio/flac`) and **24-bit Hi-Res FLAC DASH `<MPD>` manifests** (`application/dash+xml`, up to 192 kHz) played natively via AndroidX Media3 `media3-exoplayer-dash` + `MimeTypes.APPLICATION_MPD` / `MimeTypes.AUDIO_FLAC`.
     - Added **`FLAC` filter tab in Search** (`search_monochrome_tracks`) for direct lossless searches (`mono:<id>` tracks) and a **Secondary Lossless FLAC Source (Monochrome)** card in Settings with **Prefer Lossless FLAC**, **Hi-Res 24-bit FLAC**, **Custom Instance URL**, and live **Test Mirrors** diagnostics.
     - Seamless automatic fallback to YouTube Music (`web_music` / `visionOS` Opus / HLS / `ios_producer`) whenever a song isn't found on Monochrome or mirrors are unavailable.
2. **High Refresh Rate Optimization (90Hz / 120Hz / 144Hz / 165Hz / 240Hz+):**
   - Added [HighRefreshRateHelper.kt](android/app/src/main/java/com/nekoplay/app/ui/theme/HighRefreshRateHelper.kt) selecting the highest native-resolution `Display.Mode` (`preferredDisplayModeId` + `preferredRefreshRate`) on Android API 26–35+ without changing physical resolution, plus a **Display Refresh Rate** selector in Settings (**Auto Maximum (90–165Hz+)** vs **Battery Saver (60Hz)**) with live Hz readout.
   - Marked hot Compose domain models (`Track`, `CardItem`, `Shelf`, `MoodChip`, `PlaybackState`, `StreamSource`, `LyricLine`, `LyricWord`, `AppSettings`, `DspSettings`) `@Immutable` for maximum Compose Strong Skipping during 120–165Hz scrolls, enabled explicit `android:hardwareAccelerated="true"` in `AndroidManifest.xml`, and kept background animations strictly GPU `graphicsLayer`-accelerated and paused when idle.
3. **Material 3 Expressive Integration (`androidx.compose.material3:material3:1.4.0-alpha15`):**
   - Upgraded Material 3 to `1.4.0-alpha15` (compatible with AGP 8.9.2 / `compileSdk 35`) and integrated official **`MotionScheme.expressive()`** (toggleable in Settings) + `NekoExpressiveShapes` + `NekoExpressiveMotion` spatial spring specs tuned for 90–165Hz+ displays.
   - Added Material 3 Expressive **morphing squircle ↔ circle Play/Pause controls** in both `NowPlayingScreen` (`68.dp` hero button) and `MiniPlayerBar` (`40.dp` action button), spring-interpolated progress tracking, and crisp `HI-RES FLAC` / `FLAC` monospace badges.
4. **Google Sign-In v3.1 Hardening & 3D Interactive Anime Neko Companion:**
   - Eliminated `.google.com` cookie poisoning in `GoogleAuthWebViewScreen` (strictly reads YouTube origins only), switched to YouTube Music's official mobile `www.youtube.com/signin?action_handle_signin=true&app=m&next=https%3A%2F%2Fmusic.youtube.com%2F&noapp=1` `SetSID` handoff URL with an automatic redirect guard off `myaccount.google.com`, added inline verification + atomic Rust rollback + `googleAccountHeaderRenderer` / `accounts_list` support, and auto-refreshed Home & Library on sign-in.
   - Added the floating draggable **3D Interactive Anime Neko Companion** (`NekoCompanionOverlay.kt`) with 3D perspective tilt, gaze tracking, periodic blinking, petted `^ ^` expression + context-aware speech bubbles, music-synced gentle sway, minimize/expand badge, and Settings toggle.

---

## 12. v3.1 OEM Live Media Capsule Support (Vivo/iQOO Origin Island & OPPO/Realme/OnePlus Fluid Cloud / Live Alerts)

1. **Unified Isolated OEM Capsule Layer (`OriginIslandHelper.kt` & `NekoMediaNotificationProvider.kt`):**
   - **Device Detection:** Case-insensitive `Build.MANUFACTURER` / `Build.BRAND` detection covering **Vivo / iQOO** (OriginOS Origin Island), **OPPO** (ColorOS Fluid Cloud), **Realme** (Realme UI Live Alerts), **OnePlus** (OxygenOS Live Alerts), and **Standard Android** (all other OEMs untouched).
   - **Standard Media3 `MediaSessionService` & `MediaStyle` Baseline:**
     - Dedicated notification channel (`nekoplay_media_playback`) guaranteed at `NotificationManager.IMPORTANCE_LOW` (never `IMPORTANCE_NONE`) with `VISIBILITY_PUBLIC` for lock-screen and AOD capsules.
     - Complete `MediaMetadata` (title, artist, album, artwork URI/bitmap, and exact `durationMs`) plus accurate `PlaybackState` (position, speed, and full Previous / Play-Pause / Next actions).
     - Keeps `MediaSession` and foreground notification active with `FLAG_ONGOING_EVENT` (`setOngoing(true)`) even while paused (`onUpdateNotification` keeps foreground alive whenever a track is loaded) so ColorOS, Realme UI, OxygenOS, and OriginOS SystemUI do not dismiss the capsule on pause.
   - **Vivo / iQOO OriginOS Proprietary `notification.extras`:**
     - Attaches `MEDIA_PLAYBACK` scene extras (`CREATE` → `UPDATE` → `END` lifecycle operations, title, artist, album, playing state, duration/position, artwork bitmap, and click `PendingIntent`) exclusively on Vivo/iQOO devices, wrapped safely in `runCatching`.
2. **Personal / Local Sideload Testing Build Flavor (`oemCapsuleTest` in `android/app/build.gradle.kts`):**
   - Keeps `standard` (`com.nekoplay.app` / `com.nekoplay.app.debug`) completely clean for normal debug & release distribution.
   - Adds `oemCapsuleTest` flavor with configurable allowlisted `applicationId` (default `"com.apple.android.music"`, overridable via `-PoemCapsuleAppId=org.videolan.vlc`, `com.spotify.music`, `com.google.android.apps.youtube.music`, or `com.soundcloud.android`) with no `.debug` suffix so native OEM capsules can be tested locally without affecting release builds:
     - `.\gradlew.bat assembleOemCapsuleTestDebug` (Vivo / OPPO / Realme / OnePlus via `com.apple.android.music`)
     - `.\gradlew.bat assembleOemCapsuleTestDebug -PoemCapsuleAppId=org.videolan.vlc` (ColorOS / Realme UI / OxygenOS via VLC package ID)
   - Displays live detected OEM Capsule platform & active package ID in **Settings → Playback & Content**.

---

## 13. v3.1 Upstream Windows Aeri Animation Parity (`AeriAnimations.kt`)

Every animation from the upstream Windows Aeri (`ytm-rs`) desktop source has been audited and faithfully ported to GPU-accelerated Jetpack Compose (`graphicsLayer` / AGSL `RuntimeShader` / `Animatable`) in [AeriAnimations.kt](android/app/src/main/java/com/nekoplay/app/ui/components/AeriAnimations.kt) while respecting `expressiveMotion` (matching Aeri's `theme::anim_off()`) and pausing frame ticks cleanly when idle/paused:

1. **Core Motion Primitives (`src/theme.rs` & `src/ui/karaoke.rs`):** Exact cubic `easeOut`, `easeInOut`, quintic `easeOutQuint`, overshoot `easeOutBack`, `smoothstep`, and Newton-Raphson + bisection CSS `CubicBezier` solver (`EASE`, `EASE_IN`, `EASE_OUT`, `EASE_IN_OUT`, `DECO_EASE`, `SCROLL_EASE`).
2. **Cascade Arrival (`src/ui/arrive.rs` → `Modifier.aeriArrive`):** Shelves, media cards, track rows, queue items, and search results glide in from `12–16dp` below (`easeOutQuint`) while fading in slightly behind movement (`smoothstep(0, 0.85)`), staggered by `45 ms` per item and capped at item `14`, using pure GPU `graphicsLayer` so tap targets remain immediately responsive.
3. **Layered Cover Dissolve & Remote Image Shimmer (`src/ui/cover_fade.rs` & `src/ui/widgets.rs::paint_remote`):** `AeriCoverFadeArtwork` maintains up to `4` stacked layers and dissolves new artwork over the previous cover (`500 ms easeInOut`, `800 ms` load-wait guard) so rapid skipping never flashes an empty slot; `ArtworkImage` displays Aeri's sweeping `AeriShimmerBox` band while downloading and fades in over `220 ms`.
4. **Kawarp Animated Album-Art Backdrop (`src/shader.rs` & `src/ui/nowplaying.rs::backdrop`):** `AeriKawarpBackdrop` runs a native Android 13+ (API 33+) **AGSL `RuntimeShader`** 2-octave simplex noise (`snoise`) warp + vignette beneath crossfading, softly blurred, gently drifting album artwork and a readable vertical scrim (with smooth radial-orb fallback on API 26–32), freezing cleanly when paused (`0%` idle GPU).
5. **Organic 3-Bar Equalizer & 24-Band Now Playing Visualizer (`src/ui/widgets.rs::equalizer` & `src/ui/nowplaying.rs::visualizer`):** `AeriEqualizerBars` implements Aeri's exact dual-sine frequencies (`[(4.1, 2.3), (3.3, 5.2), (4.7, 2.9)]`) on active `TrackRow` thumbnails and trailing indicators, settling smoothly to `[0.35, 0.60, 0.45]` on pause; `AeriSpectrumVisualizer` renders 24 subtle accent bars along the bottom edge of Now Playing.
6. **Morphing Blob Loader & Shimmer Skeletons (`src/ui/widgets.rs::loader`, `skeleton`, `skeleton_rows`):** `AeriMorphLoader` morphs a 64-vertex organic lobe shape smoothly through `3 → 5 → 8 → 12` lobes as it rotates; `AeriHomeSkeleton` and `AeriTrackListSkeleton` sweep Aeri's translucent shimmer band across loading shelves and track lists (`Home`, `Explore`, `Search`, `Library`, `Collection`, `Artist`).
7. **Spinning Vinyl Peek, Bar Swipe & Rubber-Band Skip (`src/ui/shell.rs` & `src/ui/bar_swipe.rs`):** `MiniPlayerBar` peeks a gently rotating vinyl disc (`AeriSpinningVinylPeek`) out from behind the cover while playing (tucking back on pause), scrolls long titles via `basicMarquee`, opens Now Playing on steep upward swipe (`>= 40dp`, `>= 1.5x` vertical steepness), and supports horizontal rubber-band swipe-to-skip (also enabled on Now Playing artwork, along with swipe-down to dismiss).
8. **Better-Lyrics Karaoke Physics (`src/ui/karaoke.rs`):** `LyricsPanelContent` applies `150 ms` rich-sync / `115 ms` line-sync timing lead, progressive word highlight sweep (`1.6×` duration, `10%` lead) with decaying active glow (`max(1.2×, 1.2s)`), `0.95 → 1.0` active-line scale (`166 ms`), neighbor depth-of-field alpha & soft blur ladder, `AeriInstrumentalBreakDots` (`• • •`) during intro and interlude gaps, and scroll-respecting auto-centering.
9. **Now Playing Sheet, Panel Motion & Route Transitions (`src/ui/nowplaying.rs` & `src/ui/shell.rs`):** Smooth `AnimatedContent` panel transitions (`Player` ↔ `Lyrics` ↔ `Queue` ↔ `Related`), `easeOutQuint` Now Playing sheet entry, smooth `MiniPlayerBar` & `NavHost` route transitions, tactile `aeriPressScale` card/row press springs, and Aeri-styled elevated rounded toast snackbars.
10. **Unit Test Coverage:** Added [AeriAnimationsTest.kt](android/app/src/test/java/com/nekoplay/app/ui/components/AeriAnimationsTest.kt) validating cascade stagger/cap, easing & CSS `CubicBezier` math, equalizer oscillation vs resting settle, karaoke sweep/glow/depth-of-field math, vertical bar swipe thresholds, morph loader bounds, and panel motion visibility.

---

## 14. v3.2 Smooth Song Transitions, Predictive Pre-Caching, Search Format Badges & Interactive Mid-Song FLAC Switcher

1. **Interactive Mid-Song Audio Format & Monochrome FLAC Switcher (`NowPlayingScreen.kt` + `PlaybackController.kt`):**
   - The audio format badge at the top of Now Playing (`OPUS · 128 KBPS` / `HI-RES FLAC · 24-BIT / 96 KHZ`) is now an interactive switcher pill opening an **Audio Format & Source** bottom sheet with full freedom to choose:
     - **Hi-Res FLAC (24-bit · Monochrome)** — searches Monochrome API/database for the currently playing track
     - **Lossless FLAC (16-bit · Monochrome)** — searches Monochrome CD-quality 16-bit FLAC
     - **YouTube Opus** — high-efficiency low-latency Opus stream
     - **YouTube AAC / M4A** — universal AAC / HLS audio stream
   - **Exact Mid-Song Timestamp Preservation:** Keeps the current song playing seamlessly while resolving the requested format in the background, captures the exact live `currentPosition` right before swapping, dips volume cleanly (`80 ms`), prepares the new stream at the **exact millisecond** (`setMediaItem(item, finalResumeMs)` — never restarts from `0:00`), and eases volume back up on `STATE_READY`.
   - **Graceful Fallback:** If Monochrome does not have the requested track in FLAC (or mirrors are unreachable), Nekoplay smoothly keeps/plays the available stream (`Opus` / `AAC` / etc.), shows a clean live notice pill, and preserves full freedom to switch formats anytime.
   - Bidirectional support in [bridge.rs](src/android/bridge.rs): tracks started from the `FLAC` tab (`mono:<id>`) can also switch cleanly to YouTube `Opus` or `AAC` mid-song!
2. **Smooth Song Transitions & Dual-Direction Predictive Pre-Caching (`PlaybackController.kt`, `MusicPlaybackService.kt`, `NekoplayRepository.kt`):**
   - Click-free **volume dip & ease-out ramp** (`85 ms` out / `160 ms` in) on every track change and mid-song format swap.
   - **Predictive queue pre-caching:** pre-resolves stream URLs + warms Coil artwork for `currentIndex + 1` (`900 ms` into playback) and `currentIndex + 2` + `currentIndex - 1` (`+2.2 s`) into a 48-entry format-aware TTL LRU stream cache (`trackId|flac|hires|opus`).
   - Tuned ExoPlayer `DefaultLoadControl` (`bufferForPlaybackMs = 500 ms`, `bufferForPlaybackAfterRebufferMs = 1200 ms`, `8 MB` target ceiling) for near-instant song starts and snappy mid-song switches.
3. **Parallel Search, Dedicated FLAC Tab & Audio Format Badges (`SearchScreen.kt`, `TrackComponents.kt`, `src/android/monochrome.rs`):**
   - **Parallel Search Engine:** Submitting a search races YouTube Music search and Monochrome FLAC search **concurrently**, with bounded LRU search caches (3 min YTM / 5 min Monochrome) so switching tabs or re-querying is instant.
   - **Audio Format Badges on Every Searched Song:** `TrackRow` displays crisp monospace format pills (`HI-RES FLAC`, `FLAC`, `OPUS`, `AAC`, `OFFLINE`) alongside every searched song, plus a live count pill on the dedicated **`FLAC`** tab.
   - **Rust Monochrome Speedups ([monochrome.rs](src/android/monochrome.rs)):** Concurrent 3-mirror hedged racing (`tokio::task::JoinSet`), fastest-mirror stickiness (`LAST_FASTEST_API` / `LAST_FASTEST_STREAM`), 5-minute in-memory Rust search cache, parallel health probe in `test_monochrome_source`, and `clean_youtube_title` noise stripping (`- Video Song | ...`, `(Official Music Video)`, `HD`) for much higher FLAC match rates.
   - **Unit Tests:** Added [AudioFormatSwitchAndCacheTest.kt](android/app/src/test/java/com/nekoplay/app/player/AudioFormatSwitchAndCacheTest.kt) (`5` JVM tests) + `2` new Rust tests in `src/android/monochrome.rs` (`10/10` Rust Android tests).

### v3.3 — Live Monochrome `apiv2` FLAC Engine, YouTube Music Open/Close Animations & Vivo/iQOO Origin Island SuperX Fix

1. **Fixed Monochrome FLAC Search & Lossless Streaming ([monochrome.rs](src/android/monochrome.rs), [MonochromeVerifyWebViewScreen.kt](android/app/src/main/java/com/nekoplay/app/auth/MonochromeVerifyWebViewScreen.kt)):**
   - Migrated off defunct v1 HiFi mirrors (`*.monochrome.tf` / `*.squid.wtf`) to Monochrome's live **`https://apiv2.monochrome.st/catalog/search/tracks`** catalog API so the **FLAC** search tab and song format badges return live results immediately with artwork, durations, and `FLAC` tags.
   - Wired lossless streaming via `https://apiv2.monochrome.st/listen/{id}?q=lossless&s={session}` backed by a visible in-app verification WebView (`MonochromeVerifyWebViewScreen.kt`) where the user completes Monochrome's official human verification directly in UI; Nekoplay reads `localStorage.getItem('playback-session')` into `filesDir/nekoplay_core/monochrome_session.json` and falls back seamlessly to YouTube Music whenever unverified or unavailable.
   - Accessible from the Search **FLAC** tab banner, Now Playing **Audio Format Switcher** sheet, and **Settings → Secondary Lossless FLAC Source**.
2. **YouTube Music-Style App Opening & Closing Animations ([MainActivity.kt](android/app/src/main/java/com/nekoplay/app/MainActivity.kt), [themes.xml](android/app/src/main/res/values/themes.xml), [ic_splash_neko.xml](android/app/src/main/res/drawable/ic_splash_neko.xml), `res/anim/ytm_*.xml`):**
   - Integrated Android 12+ `androidx.core:core-splashscreen:1.0.1` (`Theme.Nekoplay.Splash`) with centered Sakura Neko vector badge and YouTube Music-style exit pop/scale (`1.0 → 1.24`, `300 ms`) + backdrop cross-dissolve (`280 ms`).
   - Added Compose launch bloom (`scale 0.96 → 1.0`, `alpha 0 → 1`, `AeriMotionMath.easeOutQuint`), custom open/close Activity window animations (`overrideActivityTransition` API 34+ / `overridePendingTransition` API 26–33), and `android:enableOnBackInvokedCallback="true"` for native Android 14+ predictive back zoom-out.
3. **Fixed Vivo / iQOO OriginOS Origin Island Integration ([OriginIslandHelper.kt](android/app/src/main/java/com/nekoplay/app/service/OriginIslandHelper.kt), [NekoMediaNotificationProvider.kt](android/app/src/main/java/com/nekoplay/app/service/NekoMediaNotificationProvider.kt), [MusicPlaybackService.kt](android/app/src/main/java/com/nekoplay/app/service/MusicPlaybackService.kt)):**
   - Replaced guessed extras with Vivo OriginOS 4/5/6 **`notification.superx.*`** keys (`scene`, `operation`, `operationCode`, `template`, `showCapsule`, `capsule` sub-bundle, `title`, `content`, `subTitle`, `icon`, `clickIntent`, `keepDuration`, `isPlaying`) alongside backward-compatible `origin_island_*` keys.
   - Added Android 16 / OriginOS 6 Live Updates (`POST_PROMOTED_NOTIFICATIONS`, `android.requestPromotedOngoing = true`, `android.shortCriticalText`) and enforced `FLAG_ONGOING_EVENT | FLAG_NO_CLEAR` so the island never drops while paused.
   - Guaranteed album art `Bitmap` on both `MediaSession` (`CacheBitmapLoader(DataSourceBitmapLoader)`) and foreground `Notification` (LRU-cached Coil async bitmap loader pushing `EXTRA_LARGE_ICON` + `notification.superx.icon`).
   - Added one-tap **"Open Notification & Island Settings"** button and package-allowlist diagnostics in Settings (plus signed `oemCapsuleTest` APK using `com.apple.android.music` for strict Global OriginOS ROM whitelists).
4. **Verification:** `cargo check` clean, `12/12` Rust Android tests pass, all Android JVM unit tests pass (including `OriginIslandHelperTest` + `MonochromeSessionHelper` normalization tests), all 4 APK flavors build cleanly, and live emulator E2E confirmed `FLAC (25)` live Monochrome results, `android.largeIcon` Bitmap + `android.requestPromotedOngoing=true` + `ONGOING_EVENT|NO_CLEAR`, and `ZERO_CRASHES`.

### v1.3 (`nekoplay-v1.3`) — Live Native FLAC Playback Fix, Multi-Node Monochrome `apiv2n2` Failover & Zero-Auth Open Archive FLAC

1. **Root-Cause Fixes for Monochrome FLAC ([monochrome.rs](src/android/monochrome.rs), [bridge.rs](src/android/bridge.rs), [PlaybackController.kt](android/app/src/main/java/com/nekoplay/app/player/PlaybackController.kt)):**
   - **Fixed FLAC-tab playback bug:** Tapping a track in the Search **FLAC** tab (`mono:` / `arch:`) now always forces lossless-first resolution even when the global Settings toggle `Prefer Lossless FLAC` is off.
   - **Multi-node Monochrome failover & upstream retry:** Races BOTH `https://apiv2.monochrome.st` and `https://apiv2n2.monochrome.st` for catalog search, `/session`, and `/listen/{id}?q=lossless&s={session}` across upstream attempts `&n=0,1,2` (7.5 s timeout, RFC-3986 path segment encoding).
   - **Real 42-byte `fLaC` `STREAMINFO` header parser:** Extracts exact `(bit_depth, sample_rate_hz)` (e.g., `16-bit / 44.1 kHz`, `24-bit / 96 kHz`) directly from raw `fLaC` stream bytes, and avoids forcing `MimeTypes.AUDIO_FLAC` on non-raw containers so ExoPlayer sniffs cleanly.
   - **Upgraded Monochrome Verification ([MonochromeVerifyWebViewScreen.kt](android/app/src/main/java/com/nekoplay/app/auth/MonochromeVerifyWebViewScreen.kt)):** Uses Monochrome's official dedicated challenge frame (`https://monochrome.st/challenge` hosted inside `https://tauri.localhost/`) with automatic token exchange (`POST /session`) plus a **"Full Site"** toggle.
2. **Zero-Auth Real Lossless FLAC Workaround (Open Archive FLAC `archive.org`):**
   - Races live Open Archive `format:Flac` recordings (`arch:` IDs) alongside Monochrome in the Search **FLAC** tab (`FREE FLAC` badge) and as a zero-auth lossless fallback before YouTube Music.
   - Added a 1-tap **"Play Live FLAC Audio Test (16-bit / 44.1 kHz)"** button in **Settings → Secondary Lossless FLAC Source**.
3. **Live Emulator Verification (`Medium_Phone_API_37.0`):**
   - Verified real native `audio/flac` streams resolved at both **`24-bit / 96000 Hz`** and **`16-bit / 44100 Hz`**, actively playing (`state=PLAYING(3)`, advancing `position=3007 → 6022 → 12000 ms`, `FLAC · 16-BIT / 44.1 KHZ` live Now Playing pill, **0 crashes**), with **13/13** Rust Android tests and all Android JVM tests passing.
4. **Search Hardening, Real-Origin Verification & Format-Only UI Scrub:**
   - **Normal Search Spelling & Fallback Fix ([bridge.rs](src/android/bridge.rs), [NekoplayRepository.kt](android/app/src/main/java/com/nekoplay/app/repository/NekoplayRepository.kt), [SearchScreen.kt](android/app/src/main/java/com/nekoplay/app/ui/screens/SearchScreen.kt)):** Automatically follows YouTube Music's spelling corrections (`ShowingFor`/`DidYouMean`), strips filler `" by "`, retries anonymously if signed-in search returns empty, merges lead shelves, never caches empty search responses, and fires a smart second-pass FLAC search using the top matched song's clean title/artist.
   - **Real HTTPS Origin for Verification ([MonochromeVerifyWebViewScreen.kt](android/app/src/main/java/com/nekoplay/app/auth/MonochromeVerifyWebViewScreen.kt)):** Serves the verification host via `shouldInterceptRequest` at a genuine `https://tauri.localhost/verify` origin (instead of opaque `loadDataWithBaseURL`) so `ancestorOrigins[0]` matches and the verification callback token delivers reliably.
   - **Clean Format-Only UI:** Removed all user-facing `"Monochrome"` / `"Open Archive"` / `"FREE FLAC"` labels across Search, Now Playing, Format Switcher, Settings, and Verification so the UI strictly displays clean audio formats (`FLAC`, `HI-RES FLAC`, `OPUS`, `AAC`).
   - **Live `"sunflowe by postmalone"` Verification:** Top Result = `Sunflower` (`Post Malone & Swae Lee`), #1 Song = `Sunflower (Spider-Man: Into the Spider-Verse)` (`FLAC`), **`FLAC (25)`** tab #1 = `Sunflower (Spider-Man: Into the Spider-Verse)`, actively playing in native **`audio/flac` (`16-bit / 44.1 kHz`)** (`state=PLAYING(3)`, `51.4s` buffered, `0` crashes).

---

## 15. v1.4 (`nekoplay-v1.4`) — Player Banner Gestures, Synchronized Lyrics Surfaces, Discord Activity Sync & Listening Parties

1. **Modestly Larger Responsive Player Banner & Conflict-Free Tap Gestures ([PlayerBannerGestures.kt](android/app/src/main/java/com/nekoplay/app/ui/components/PlayerBannerGestures.kt), [NowPlayingScreen.kt](android/app/src/main/java/com/nekoplay/app/ui/screens/NowPlayingScreen.kt), [AeriAnimations.kt](android/app/src/main/java/com/nekoplay/app/ui/components/AeriAnimations.kt)):**
   - **Responsive Banner Sizing:** `PlayerBannerMath.computeBannerSizeDp(...)` scales the square artwork banner responsively (`232–344 dp`, modestly larger than the previous `284 dp` on standard phones) without crowding controls on compact screens.
   - **Conflict-Free Single & Double Tap Disambiguation:** Uses Compose `detectTapGestures(onTap, onDoubleTap)` cleanly separated from drag gestures so single taps and double taps never misfire each other:
     - **Single tap on banner** → switches to the **Lyrics** panel.
     - **Double tap left third** → seeks backward `5s` with a lightweight `-5s` overlay badge.
     - **Double tap center third** → toggles play/pause with a `Play` / `Pause` overlay badge.
     - **Double tap right third** → seeks forward `5s` with a `+5s` overlay badge.
     - **Double tap anywhere on the Lyrics screen** (container, karaoke word line, or plain line) → returns cleanly to the music banner & artwork without triggering seek.
2. **Synchronized Live Lyrics in Notifications & Origin Island ([LyricsSurfaceCoordinator.kt](android/app/src/main/java/com/nekoplay/app/service/LyricsSurfaceCoordinator.kt), [OriginIslandHelper.kt](android/app/src/main/java/com/nekoplay/app/service/OriginIslandHelper.kt), [OriginIslandLyricPill.kt](android/app/src/main/java/com/nekoplay/app/ui/components/OriginIslandLyricPill.kt), [NekoMediaNotificationProvider.kt](android/app/src/main/java/com/nekoplay/app/service/NekoMediaNotificationProvider.kt)):**
   - **Zero-Polling Efficiency:** `LyricsSurfaceCoordinator` observes `PlaybackController.state` (which suspends while paused), fetches lyrics once per track, deduplicates updates by `(trackId, lineIndex, text, isPlaying)`, and clears stale lyrics immediately on track change or playback stop.
   - **Notification & Origin Island Integration:** Publishes timed lyrics (`syllable` → `word` → `line` priority) into Android media notification subtext (`EXTRA_SUB_TEXT`), Android 16 live update pill (`EXTRA_SHORT_CRITICAL_TEXT`), Vivo/iQOO OriginOS SuperX extras (`notification.superx.lyric`, `lyricNext`, `lyricSeq`, `lyricAnimation="fade_slide"`, `capsule_title`, `capsule_content`), and an in-app `OriginIslandLyricPill` with lightweight `180 ms` fade + vertical slide transitions. Gracefully falls back to track title when lyrics or timing are missing or paused.
3. **Opt-In Discord Activity Sync ([DiscordSettings.kt](android/app/src/main/java/com/nekoplay/app/discord/DiscordSettings.kt), [DiscordPresence.kt](android/app/src/main/java/com/nekoplay/app/discord/DiscordPresence.kt), [AndroidDiscordManager.kt](android/app/src/main/java/com/nekoplay/app/discord/AndroidDiscordManager.kt), [DiscordPlaybackObserver.kt](android/app/src/main/java/com/nekoplay/app/discord/DiscordPlaybackObserver.kt), [SettingsScreen.kt](android/app/src/main/java/com/nekoplay/app/ui/screens/SettingsScreen.kt)):**
   - Strictly opt-in (`enabled = false` by default) with granular toggles for song title, artist, album, playback progress timestamps, paused state visibility (`showWhenPaused`), audio format badge (`FLAC`/`OPUS`), and Listening Party room size (`Party N/8`).
   - Includes a live **Activity Preview** card and **Test Connection** check in Settings, respects privacy (no Discord tokens/passwords), isolates unreachable/missing bridges with backoff, and never impacts audio playback.
4. **Synchronized Listening Parties (Up to 8 Participants + Compact Chat) ([server/src/lib.rs](server/src/lib.rs), [PartyModels.kt](android/app/src/main/java/com/nekoplay/app/party/PartyModels.kt), [ListeningPartyManager.kt](android/app/src/main/java/com/nekoplay/app/party/ListeningPartyManager.kt), [ListeningPartySheet.kt](android/app/src/main/java/com/nekoplay/app/ui/screens/ListeningPartySheet.kt), [AndroidManifest.xml](android/app/src/main/AndroidManifest.xml)):**
   - **Create & Join via Code or Invite Link:** Supports 6-character codes (`ABCDEFGHJKMNPQRSTUVWXYZ23456789`), shareable links (`https://nekoplay.app/party?c=CODE`), and deep links (`nekoplay://party/CODE`), accessible from Home, Now Playing, and Settings.
   - **8-Participant Cap & Compact Chat:** Enforces a maximum of **8 participants total** (including host) in both the relay (`server/src/lib.rs`) and Android client (`PartyProtocol.MAX_PARTICIPANTS = 8`), plus validated compact party chat (280-char limit, control-character sanitization, 40-message server history) with graceful degradation on older v1 relays.
   - **Clock-Synchronized Playback & Reconnect Recovery:** Uses NTP midpoint clock-offset calibration (`ping`/`pong`), host state + 4s playhead ticks, drift-threshold seek correction (`>= 1.8 s`), guest Resync action, optional guest playback controls, `wss://` (and private/LAN `ws://` only) relay URL security validation, and exponential reconnect backoff.
5. **Automated Test Coverage:** Added [PlayerBannerGesturesTest.kt](android/app/src/test/java/com/nekoplay/app/ui/components/PlayerBannerGesturesTest.kt), [LyricsSurfaceSyncTest.kt](android/app/src/test/java/com/nekoplay/app/service/LyricsSurfaceSyncTest.kt), [DiscordActivitySyncTest.kt](android/app/src/test/java/com/nekoplay/app/discord/DiscordActivitySyncTest.kt), and [ListeningPartyTest.kt](android/app/src/test/java/com/nekoplay/app/party/ListeningPartyTest.kt) alongside existing Rust & JVM suites.






