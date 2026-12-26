# Notes for coding agents

Read [CONTRIBUTING.md](CONTRIBUTING.md) before you change anything or open a pull request. In short:

- At most two open pull requests per person at a time. Wait until one is merged or closed before you open another.
- Text people see is American English ("color", "center"), through `tr!` and `locales/en-US/`.
- One pull request, one change. Fill in the [pull request template](.github/pull_request_template.md).
- Before you open it, `cargo clippy --locked --all-targets -- -D warnings` and `cargo test --locked` must pass. Then run the app and say what you tried. A build alone is not a check.

## NekoPlay Android & Relay Notes

- Keep Android-specific Rust bindings isolated under `src/android/` behind `#[cfg(feature = "android")]` so desktop `cargo check` remains green.
- Keep user-facing Android strings focused on clean audio formats (`FLAC`, `HI-RES FLAC`, `OPUS`, `AAC`) without exposing internal upstream provider names.
- Never commit APKs, release keystores (`*.jks`), credentials, or local scratch/handoff files.
- Player gestures (`PlayerBannerGestures.kt`), synchronized lyric surfaces (`LyricsSurfaceCoordinator.kt`, `OriginIslandHelper.kt`, `OriginIslandLyricPill.kt`), opt-in Discord Activity Sync (`discord/`), and Listening Parties (`party/`, `server/src/lib.rs`, 8-participant cap) should remain lightweight, failure-isolated, and covered by deterministic JUnit tests in `android/app/src/test/`.
- For Android verification, run `cargo check`, `cargo test --no-default-features --features android --lib android::`, and `android/gradlew testStandardDebugUnitTest assembleStandardDebug`, plus live device/emulator verification when UI or playback changes are involved.

