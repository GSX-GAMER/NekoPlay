//! Android authentication helpers for `NekoplayCore`.
//!
//! On Android, the raw YouTube Music cookie string is captured in a native Android
//! WebView (`GoogleAuthWebViewScreen.kt`) and encrypted at rest using Android Keystore
//! (AES-256-GCM). Rust keeps the active `webmusic::Session` in memory, signs InnerTube
//! requests with `SAPISIDHASH`, rotates cookies as Google issues `Set-Cookie` headers,
//! and exports updated session JSON back to Kotlin so it can re-encrypt and store it.
//!
//! Cookies and tokens are never written to logs or plaintext files on Android.

use crate::webmusic::Session;
use crate::ytm;
use crate::ytmapi::Api;

use super::bridge::{AccountInfoDto, ChannelDto, NekoplayError};

/// Extract cookie names only (never values) for safe diagnostic logging.
fn cookie_names_only(cookie: &str) -> Vec<&str> {
    cookie
        .split(';')
        .filter_map(|part| {
            let (name, val) = part.trim().split_once('=')?;
            let name = name.trim();
            if name.is_empty() || val.trim().is_empty() {
                None
            } else {
                Some(name)
            }
        })
        .collect()
}

/// Validate a freshly captured Google/YouTube cookie string, sign into `api`, and
/// return the signed-in account's display name, avatar URL, and updated session JSON.
///
/// Atomic rollback: if `account/account_menu` verification fails (for example due to
/// mismatched cookies), `api.sign_out()` is immediately called so no half-broken session
/// remains active in memory.
pub(crate) async fn sign_in_with_cookie(api: &Api, cookie: &str) -> Result<AccountInfoDto, NekoplayError> {
    let trimmed = cookie.trim();
    if trimmed.is_empty() {
        return Err(NekoplayError::AuthError {
            detail: "Cookie string is empty".to_owned(),
        });
    }
    let names = cookie_names_only(trimmed);
    log::info!(
        "sign_in_with_cookie: received {} cookie(s): [{}]",
        names.len(),
        names.join(", ")
    );

    let session = api
        .session_from_cookie(trimmed)
        .await
        .map_err(|e| NekoplayError::AuthError { detail: format!("{e:#}") })?;

    api.sign_in(session);
    match fetch_account_info(api).await {
        Ok(info) => {
            if api.take_signed_out() {
                api.sign_out();
                return Err(NekoplayError::AuthError {
                    detail: "YouTube Music answered as signed out — please try signing in again.".to_owned(),
                });
            }
            Ok(info)
        }
        Err(err) => {
            log::warn!("sign_in_with_cookie: account verification failed, rolling back session: {err:?}");
            api.sign_out();
            Err(match err {
                NekoplayError::NetworkError { detail } => NekoplayError::AuthError { detail },
                other => other,
            })
        }
    }
}

/// Restore a previously saved `webmusic::Session` JSON blob (decrypted from Android
/// Keystore by Kotlin) into `api` without touching disk.
pub(crate) async fn restore_session_json(api: &Api, session_json: &str) -> Result<AccountInfoDto, NekoplayError> {
    let session: Session = serde_json::from_str(session_json).map_err(|e| NekoplayError::AuthError {
        detail: format!("Invalid saved session payload: {e}"),
    })?;
    if !session.has_auth_cookie() {
        return Err(NekoplayError::AuthError {
            detail: "Saved session is missing SAPISID authentication cookie".to_owned(),
        });
    }
    api.sign_in(session);
    api.ensure_visitor().await;
    fetch_account_info(api).await
}

/// Serialize the current in-memory `Session` (including rotated cookies) to JSON so
/// Kotlin can re-encrypt and persist it in Android Keystore.
pub(crate) fn export_session_json(api: &Api) -> Option<String> {
    let session = api.account()?;
    serde_json::to_string(session.as_ref()).ok()
}

/// Query account display name, avatar URL, active channel ID, and signed-in state.
pub(crate) async fn fetch_account_info(api: &Api) -> Result<AccountInfoDto, NekoplayError> {
    let Some(session) = api.account() else {
        return Ok(AccountInfoDto {
            signed_in: false,
            name: None,
            avatar_url: None,
            channel_id: None,
            session_json: None,
        });
    };
    let (name, avatar_url) = ytm::account(api)
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    Ok(AccountInfoDto {
        signed_in: true,
        name,
        avatar_url,
        channel_id: session.channel().map(str::to_owned),
        session_json: export_session_json(api),
    })
}

/// List YouTube brand channels available to the signed-in Google account.
pub(crate) async fn list_channels(api: &Api) -> Result<Vec<ChannelDto>, NekoplayError> {
    if api.account().is_none() {
        return Ok(Vec::new());
    }
    let current = api.account().and_then(|s| s.channel().map(str::to_owned));
    let channels = ytm::channels(api)
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    Ok(channels
        .into_iter()
        .map(|c| {
            let selected = c.page_id == current;
            ChannelDto {
                page_id: c.page_id,
                name: c.name,
                handle: c.handle,
                avatar_url: None,
                selected,
            }
        })
        .collect())
}

/// Switch the active Google account / brand channel (`None` = default personal channel)
/// and return the updated serialized session JSON for Keystore persistence.
pub(crate) fn switch_channel(api: &Api, page_id: Option<String>) -> Result<Option<String>, NekoplayError> {
    let epoch = api.epoch();
    api.switch_channel(page_id, epoch)
        .map_err(|e| NekoplayError::AuthError { detail: format!("{e:#}") })?;
    Ok(export_session_json(api))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn cookie_names_only_never_exposes_values() {
        let names = cookie_names_only("SAPISID=secret1; __Secure-3PAPISID=secret2; SID=secret3; EMPTY=");
        assert_eq!(names, vec!["SAPISID", "__Secure-3PAPISID", "SID"]);
        assert!(!names.iter().any(|n| n.contains("secret")));
    }

    #[test]
    fn parse_account_profile_supports_standard_and_no_channel_google_headers() {
        let standard = json!({
            "actions": [{
                "openPopupAction": {
                    "popup": {
                        "multiPageMenuRenderer": {
                            "header": {
                                "activeAccountHeaderRenderer": {
                                    "accountName": { "runs": [{ "text": "Neko Listener" }] },
                                    "accountPhoto": { "thumbnails": [{ "url": "https://img/a.jpg" }] }
                                }
                            }
                        }
                    }
                }
            }]
        });
        assert_eq!(
            ytm::parse_account_profile(&standard),
            Some((Some("Neko Listener".into()), Some("https://img/a.jpg".into())))
        );

        let no_channel = json!({
            "actions": [{
                "openPopupAction": {
                    "popup": {
                        "multiPageMenuRenderer": {
                            "header": {
                                "googleAccountHeaderRenderer": {
                                    "name": { "simpleText": "Dummy Test User" },
                                    "email": { "simpleText": "dummy@gmail.com" },
                                    "accountPhoto": { "thumbnails": [{ "url": "https://img/g.jpg" }] }
                                }
                            }
                        }
                    }
                }
            }]
        });
        assert_eq!(
            ytm::parse_account_profile(&no_channel),
            Some((Some("Dummy Test User".into()), Some("https://img/g.jpg".into())))
        );

        let signed_out = json!({
            "responseContext": {
                "serviceTrackingParams": [{ "params": [{ "key": "logged_in", "value": "0" }] }]
            },
            "actions": []
        });
        assert!(crate::ytmapi::logged_out(&signed_out));
        assert_eq!(ytm::parse_account_profile(&signed_out), None);
    }
}
