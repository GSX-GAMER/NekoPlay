//! Host-side UniFFI binding generator binary for Nekoplay Android Kotlin bindings.
//!
//! Run via:
//! `cargo run --no-default-features --features uniffi-cli --bin uniffi-bindgen -- generate --library <path-to-libnekoplay_core> --language kotlin --out-dir android/app/src/main/java`

fn main() {
    uniffi::uniffi_bindgen_main();
}
