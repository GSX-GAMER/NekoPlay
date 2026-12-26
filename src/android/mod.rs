//! Android UniFFI integration layer for Nekoplay.
//!
//! Splits the Kotlin-Rust bridge into focused submodules:
//! - `bridge`: Core YouTube Music discovery, search, album, artist, playlist, library, and lyrics APIs
//! - `playback`: Stream URL resolution (visionOS direct, HLS fallback, signed-in web_music/TV + QuickJS) and Rust DSP chain
//! - `auth`: Session validation, Keystore-backed JSON handoff, cookie rotation export, and brand channel switching

pub mod auth;
pub mod bridge;
pub mod external;
pub mod monochrome;
pub mod playback;

pub use bridge::*;
pub use monochrome::MonochromeStatusDto;
pub use playback::*;

/// Initialize Android Logcat logging once (no-op on host targets).
pub(crate) fn init_android_logging() {
    static ONCE: std::sync::Once = std::sync::Once::new();
    ONCE.call_once(|| {
        #[cfg(target_os = "android")]
        {
            android_logger::init_once(
                android_logger::Config::default()
                    .with_max_level(log::LevelFilter::Info)
                    .with_tag("NekoplayCore"),
            );
        }
    });
}
