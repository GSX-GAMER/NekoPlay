//! Nekoplay reusable Rust core library (`nekoplay_core`).
//!
//! Derived from upstream `ytm-rs` / Aeri by grapedjuice (GPL-3.0-only).
//! Exposes the platform-independent YouTube Music InnerTube client, parsers,
//! stream resolvers (visionOS, HLS, web_music/TV + embedded QuickJS), synced
//! lyrics fetcher, and audio DSP algorithms through a UniFFI Kotlin-Rust bridge.
//!
//! When compiled with default features (`desktop`), this crate is an empty shell
//! so the upstream desktop binary (`src/main.rs`) compiles once with zero overhead.
//! Build for Android with:
//! `cargo build --release --no-default-features --features android --lib --target aarch64-linux-android`

#[cfg(feature = "android")]
uniffi::setup_scaffolding!();

#[cfg(feature = "android")]
#[macro_use]
mod i18n;

#[cfg(feature = "android")]
pub mod cache;
#[cfg(feature = "android")]
pub mod covers;
#[cfg(feature = "android")]
pub mod innertube;
#[cfg(feature = "android")]
pub mod jsc;
#[cfg(feature = "android")]
pub mod link;
#[cfg(feature = "android")]
pub mod locale;
#[cfg(feature = "android")]
pub mod lyrics;
#[cfg(feature = "android")]
pub mod lyrics_cache;
#[cfg(feature = "android")]
pub mod model;
#[cfg(feature = "android")]
pub mod proxy;
#[cfg(feature = "android")]
pub mod sponsorblock;
#[cfg(feature = "android")]
#[path = "transfer/spotify.rs"]
pub mod spotify;
#[cfg(feature = "android")]
pub mod tv;
#[cfg(feature = "android")]
pub mod types;
#[cfg(feature = "android")]
pub mod vault;
#[cfg(feature = "android")]
pub mod webmusic;
#[cfg(feature = "android")]
pub mod ytm;
#[cfg(feature = "android")]
pub mod ytmapi;

/// Pure-Rust audio DSP modules reused directly from upstream `src/audio/`.
#[cfg(feature = "android")]
#[path = "audio"]
pub mod audio_dsp {
    pub mod eq;
    pub mod limiter;
    pub mod reverb;
    pub mod stereo;
}

#[cfg(feature = "android")]
pub mod android;

/// Milliseconds since 1970, by the system clock (0 should it be set before then).
#[cfg(feature = "android")]
pub fn unix_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as u64)
}

/// Seconds since 1970, by the system clock.
#[cfg(feature = "android")]
pub fn unix_secs() -> u64 {
    unix_ms() / 1000
}
