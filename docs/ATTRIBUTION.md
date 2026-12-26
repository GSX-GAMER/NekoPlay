# Attribution and Licensing

## Nekoplay Android Port Creator & Contributors

- **Creator:** **GSX-GAMER**
- **GitHub:** https://github.com/GSX-GAMER
- **Contributor:** **Antigravity** (Google DeepMind) — AI engineering contributor (Android Jetpack Compose port, Rust/UniFFI bridge, Monochrome FLAC integration, Aeri animations, OEM live media capsules, and testing)
- **Android Port Name:** Nekoplay (`com.nekoplay.app`)

## Upstream Project Attribution

Nekoplay is an independent Android port and adaptation of the original open-source **ytm-rs / Aeri** project by **grapedjuice**.

- **Original repository:** https://github.com/grapedjuice/ytm-rs
- **Original creator:** grapedjuice
- **Original project name:** ytm-rs (subsequently renamed Aeri)

Original implementation and upstream contributions are credited to their respective authors. Nekoplay's Android-specific implementation and modifications are maintained separately and are **not** officially endorsed by or affiliated with grapedjuice, YouTube, Google, or Discord.

---

## License (GNU GPL v3.0)

In accordance with the upstream project's license, Nekoplay is licensed under the **GNU General Public License v3.0 only (`GPL-3.0-only`)**.

- The full license text is preserved verbatim in [`LICENSE`](../LICENSE).
- Under GPL-3.0 Section 5:
  - This repository carries prominent notices identifying modifications made for the Nekoplay Android port (begun December 2026).
  - The entire combined work — including the shared Rust core, UniFFI bridge, and Android Kotlin/Jetpack Compose application — is distributed under `GPL-3.0-only`.
  - The Android application displays Appropriate Legal Notices, license information, and upstream attribution in **Settings → About Nekoplay**.
- There is **NO WARRANTY** for the program, to the extent permitted by applicable law (GPL-3.0 §§15–16).

---

## Third-Party Components & Acknowledgements

### Upstream & Rust Core Credits
- **ytm-rs / Aeri** by grapedjuice and contributors (`GPL-3.0-only`) — InnerTube client, parsers, stream resolution, lyrics aggregation, and audio DSP algorithms.
- **yt-dlp / EJS** (`assets/ejs/`, Unlicense; bundling `meriyah` ISC and `astring` MIT) — JavaScript challenge solver executed in embedded QuickJS (`rquickjs`).
- **QuickJS / rquickjs** (MIT) — Embedded JavaScript engine for signed-in stream URL deobfuscation.
- **Better Lyrics**, **Unison**, **BiniLyrics**, **LRCLib** — Community lyrics providers accessed by the lyrics module.
- **UniFFI** (MPL-2.0) — Mozilla's Rust-to-Kotlin FFI bindings generator.
- **Tokio**, **Reqwest**, **Rustls**, **Serde**, **Fluent** — Core Rust async, networking, TLS, serialization, and localization libraries.
- **SongRec** (GPL-3.0) — Audio fingerprinting code in upstream desktop `src/recognize/`.
- **egui / eframe / rodio / Symphonia / winit / souvlaki** — Upstream desktop UI and audio stack preserved for desktop builds.

### Android Frontend Credits
- **Kotlin & Kotlin Coroutines** (Apache-2.0)
- **Jetpack Compose & Material 3** (Apache-2.0)
- **AndroidX Media3 (ExoPlayer & MediaSession)** (Apache-2.0)
- **AndroidX Navigation, Lifecycle, DataStore, Core, Activity Compose** (Apache-2.0)
- **Hilt / Dagger** (Apache-2.0)
- **Coil** (Apache-2.0)
- **JNA (Java Native Access)** (Apache-2.0 / LGPL-2.1) — Required by UniFFI Kotlin bindings.

### Fonts & Icons
- **Inter, DM Sans, Figtree, Instrument Sans, Google Sans Flex** (SIL OFL 1.1, upstream `assets/fonts/`).
- **Material Icons** (Apache-2.0) & **Lucide** (ISC, upstream desktop).
