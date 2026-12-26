//! Multi-service external account & playlist fetchers for Nekoplay Android.
//!
//! Supports:
//! - **Spotify** (authenticated via `sp_dc` cookie using upstream Aeri's `spotify::Client`
//!   to read the user's personal Library, Liked Songs, and private/public playlists; plus
//!   anonymous public playlist links).
//! - **Deezer** (official open JSON API — user accounts, playlists, and tracklists with zero keys).
//! - **Apple Music** & **Amazon Music** (public playlist URL metadata extraction).
//! - **Universal YouTube Music Track Matcher** (parallel matching of external tracklists to
//!   playable YouTube Music `TrackDto`s).

use std::path::Path;
use std::time::Duration;

use futures_util::{StreamExt, stream};
use serde_json::Value;

use crate::proxy;
use crate::spotify::{self, Source as SpotifySource};
use crate::ytm;
use crate::ytmapi::Api;

use super::bridge::{NekoplayError, TrackDto, track_to_dto};

#[derive(Clone, Debug, uniffi::Record)]
pub struct ExternalTrackDto {
    pub title: String,
    pub artist: String,
    pub album: Option<String>,
    pub duration_secs: Option<u32>,
    pub thumbnail_url: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ExternalPlaylistSummaryDto {
    pub service: String,
    pub id: String,
    pub name: String,
    pub owner: String,
    pub track_count: Option<u32>,
    pub thumbnail_url: Option<String>,
    pub is_liked: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ExternalAccountDto {
    pub service: String,
    pub display_name: String,
    pub playlists: Vec<ExternalPlaylistSummaryDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ExternalPlaylistDetailDto {
    pub service: String,
    pub id: String,
    pub name: String,
    pub owner: String,
    pub thumbnail_url: Option<String>,
    pub tracks: Vec<ExternalTrackDto>,
}

/// Connect to Spotify with the user's `sp_dc` cookie and return their display name,
/// Liked Songs, and all library playlists.
pub(crate) async fn spotify_get_account(sp_dc: &str, data_dir: &Path) -> Result<ExternalAccountDto, NekoplayError> {
    let token = sp_dc.trim();
    if token.is_empty() {
        return Err(NekoplayError::AuthError {
            detail: "Spotify session cookie (sp_dc) is empty".to_owned(),
        });
    }
    let client = spotify::Client::connect(Some(token), data_dir)
        .await
        .map_err(|e| NekoplayError::AuthError { detail: format!("{e:#}") })?;
    let account = client
        .account()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    let playlists = account
        .library
        .into_iter()
        .map(|entry| {
            let (id, is_liked) = match entry.source {
                SpotifySource::Liked => ("liked".to_owned(), true),
                SpotifySource::Playlist(pid) => (pid, false),
            };
            ExternalPlaylistSummaryDto {
                service: "spotify".to_owned(),
                id,
                name: entry.name,
                owner: entry.owner,
                track_count: entry.count.map(|c| c as u32),
                thumbnail_url: entry.art,
                is_liked,
            }
        })
        .collect();

    Ok(ExternalAccountDto {
        service: "spotify".to_owned(),
        display_name: if account.name.is_empty() {
            "Spotify Account".to_owned()
        } else {
            account.name
        },
        playlists,
    })
}

/// Fetch all tracks from a Spotify playlist (by ID or URL) or Liked Songs.
pub(crate) async fn spotify_get_playlist(
    sp_dc: Option<&str>,
    playlist_id_or_url: &str,
    is_liked: bool,
    data_dir: &Path,
) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
    let source = if is_liked || playlist_id_or_url.trim().eq_ignore_ascii_case("liked") {
        SpotifySource::Liked
    } else {
        SpotifySource::parse(playlist_id_or_url)
            .map_err(|e| NekoplayError::NotFound { detail: format!("{e:#}") })?
    };

    let client = spotify::Client::connect(sp_dc.filter(|s| !s.trim().is_empty()), data_dir)
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    let (id, playlist) = match source {
        SpotifySource::Liked => (
            "liked".to_owned(),
            client
                .liked(|_, _| {})
                .await
                .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?,
        ),
        SpotifySource::Playlist(pid) => {
            let p = client
                .playlist(&pid, |_, _| {})
                .await
                .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
            (pid, p)
        }
    };

    Ok(ExternalPlaylistDetailDto {
        service: "spotify".to_owned(),
        id,
        name: playlist.name,
        owner: "Spotify".to_owned(),
        thumbnail_url: playlist.art,
        tracks: playlist
            .tracks
            .into_iter()
            .map(|t| ExternalTrackDto {
                title: t.name,
                artist: t.artists.join(", "),
                album: None,
                duration_secs: t.duration,
                thumbnail_url: t.art,
            })
            .collect(),
    })
}

/// Fetch a Deezer user's public playlists using Deezer's open official JSON API.
pub(crate) async fn deezer_get_user_playlists(user_id_or_url: &str) -> Result<ExternalAccountDto, NekoplayError> {
    let uid = extract_numeric_id(user_id_or_url).ok_or_else(|| NekoplayError::NotFound {
        detail: "Enter a Deezer numeric User ID or profile URL (e.g. deezer.com/profile/12345)".to_owned(),
    })?;
    let http = proxy::http();
    let user_val: Value = http
        .get(format!("https://api.deezer.com/user/{uid}"))
        .timeout(Duration::from_secs(12))
        .send()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .json()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    if let Some(msg) = user_val["error"]["message"].as_str() {
        return Err(NekoplayError::NotFound { detail: msg.to_owned() });
    }
    let display_name = user_val["name"].as_str().unwrap_or("Deezer User").to_owned();

    let pl_val: Value = http
        .get(format!("https://api.deezer.com/user/{uid}/playlists?limit=100"))
        .timeout(Duration::from_secs(12))
        .send()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .json()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    let playlists = pl_val["data"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|p| {
            let id = p["id"].as_u64()?.to_string();
            let name = p["title"].as_str()?.trim().to_owned();
            let owner = p["creator"]["name"].as_str().unwrap_or(&display_name).to_owned();
            let track_count = p["nb_tracks"].as_u64().map(|n| n as u32);
            let thumbnail_url = p["picture_medium"]
                .as_str()
                .or_else(|| p["picture"].as_str())
                .map(str::to_owned);
            Some(ExternalPlaylistSummaryDto {
                service: "deezer".to_owned(),
                id,
                name,
                owner,
                track_count,
                thumbnail_url,
                is_liked: false,
            })
        })
        .collect();

    Ok(ExternalAccountDto {
        service: "deezer".to_owned(),
        display_name,
        playlists,
    })
}

/// Fetch all tracks from a Deezer playlist using Deezer's official open JSON API.
pub(crate) async fn deezer_get_playlist(playlist_id_or_url: &str) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
    let pid = extract_numeric_id(playlist_id_or_url).ok_or_else(|| NekoplayError::NotFound {
        detail: "Invalid Deezer playlist ID or URL".to_owned(),
    })?;
    let http = proxy::http();
    let val: Value = http
        .get(format!("https://api.deezer.com/playlist/{pid}"))
        .timeout(Duration::from_secs(15))
        .send()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .json()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    if let Some(msg) = val["error"]["message"].as_str() {
        return Err(NekoplayError::NotFound { detail: msg.to_owned() });
    }

    let name = val["title"].as_str().unwrap_or("Deezer Playlist").to_owned();
    let owner = val["creator"]["name"].as_str().unwrap_or("Deezer").to_owned();
    let thumbnail_url = val["picture_medium"].as_str().or_else(|| val["picture"].as_str()).map(str::to_owned);

    let tracks = val["tracks"]["data"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|t| {
            let title = t["title"].as_str()?.trim().to_owned();
            let artist = t["artist"]["name"].as_str().unwrap_or_default().trim().to_owned();
            if title.is_empty() {
                return None;
            }
            Some(ExternalTrackDto {
                title,
                artist,
                album: t["album"]["title"].as_str().map(str::to_owned),
                duration_secs: t["duration"].as_u64().map(|d| d as u32),
                thumbnail_url: t["album"]["cover_medium"].as_str().map(str::to_owned),
            })
        })
        .collect();

    Ok(ExternalPlaylistDetailDto {
        service: "deezer".to_owned(),
        id: pid,
        name,
        owner,
        thumbnail_url,
        tracks,
    })
}

/// Auto-detect and fetch a public playlist URL from Spotify, Deezer, Apple Music, or Amazon Music.
pub(crate) async fn fetch_public_playlist_url(
    raw_url: &str,
    sp_dc: Option<&str>,
    data_dir: &Path,
) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
    let url = raw_url.trim();
    let lower = url.to_ascii_lowercase();

    if lower.contains("spotify.com") || lower.starts_with("spotify:playlist:") {
        return spotify_get_playlist(sp_dc, url, false, data_dir).await;
    }
    if lower.contains("deezer.com") {
        return deezer_get_playlist(url).await;
    }
    if lower.contains("music.apple.com") {
        return apple_music_get_playlist(url).await;
    }
    if lower.contains("music.amazon.") {
        return amazon_music_get_public_playlist(url).await;
    }

    Err(NekoplayError::NotFound {
        detail: "Unsupported playlist link. Supported: Spotify, Apple Music, Deezer, Amazon Music.".to_owned(),
    })
}

async fn apple_music_get_playlist(url: &str) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
    let http = proxy::http();
    let html = http
        .get(url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        )
        .timeout(Duration::from_secs(15))
        .send()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .error_for_status()
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .text()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    let mut name = extract_meta_content(&html, "og:title")
        .or_else(|| crate::ytmapi::between(&html, "<title>", "</title>").map(str::to_owned))
        .unwrap_or_else(|| "Apple Music Playlist".to_owned());
    if let Some(trimmed) = name.strip_suffix(" - Apple Music") {
        name = trimmed.to_owned();
    }
    let thumbnail_url = extract_meta_content(&html, "og:image");
    let mut tracks = Vec::new();

    // Parse Apple Music's embedded JSON-LD `MusicPlaylist` / `MusicAlbum` block.
    let mut search_from = 0;
    while let Some(rel) = html[search_from..].find("application/ld+json") {
        let start = search_from + rel;
        let Some(gt) = html[start..].find('>') else { break };
        let body_start = start + gt + 1;
        let Some(end) = html[body_start..].find("</script>") else { break };
        let raw_json = &html[body_start..body_start + end];
        if let Ok(v) = serde_json::from_str::<Value>(raw_json) {
            if let Some(arr) = v["track"].as_array() {
                for t in arr {
                    let title = t["name"].as_str().unwrap_or_default().trim();
                    if title.is_empty() {
                        continue;
                    }
                    let artist = t["byArtist"]
                        .as_array()
                        .and_then(|a| a.first())
                        .and_then(|a| a["name"].as_str())
                        .or_else(|| t["byArtist"]["name"].as_str())
                        .unwrap_or_default()
                        .trim();
                    let duration_secs = t["duration"].as_str().and_then(parse_iso8601_duration);
                    tracks.push(ExternalTrackDto {
                        title: title.to_owned(),
                        artist: artist.to_owned(),
                        album: t["inAlbum"]["name"].as_str().map(str::to_owned),
                        duration_secs,
                        thumbnail_url: None,
                    });
                }
            }
        }
        search_from = body_start + end + 9;
    }

    if tracks.is_empty() {
        return Err(NekoplayError::NotFound {
            detail: "Could not read tracks from this Apple Music link (it may be private or region-locked).".to_owned(),
        });
    }

    Ok(ExternalPlaylistDetailDto {
        service: "apple_music".to_owned(),
        id: url.to_owned(),
        name,
        owner: "Apple Music".to_owned(),
        thumbnail_url,
        tracks,
    })
}

async fn amazon_music_get_public_playlist(url: &str) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
    let http = proxy::http();
    let html = http
        .get(url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        )
        .timeout(Duration::from_secs(15))
        .send()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .error_for_status()
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?
        .text()
        .await
        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

    let name = extract_meta_content(&html, "og:title").unwrap_or_else(|| "Amazon Music Playlist".to_owned());
    let thumbnail_url = extract_meta_content(&html, "og:image");
    let mut tracks = Vec::new();

    // Parse any JSON-LD track items if exposed in SSR markup.
    let mut search_from = 0;
    while let Some(rel) = html[search_from..].find("application/ld+json") {
        let start = search_from + rel;
        let Some(gt) = html[start..].find('>') else { break };
        let body_start = start + gt + 1;
        let Some(end) = html[body_start..].find("</script>") else { break };
        if let Ok(v) = serde_json::from_str::<Value>(&html[body_start..body_start + end]) {
            if let Some(arr) = v["track"].as_array() {
                for t in arr {
                    let title = t["name"].as_str().unwrap_or_default().trim();
                    if title.is_empty() {
                        continue;
                    }
                    let artist = t["byArtist"]["name"]
                        .as_str()
                        .or_else(|| t["byArtist"].as_array().and_then(|a| a.first()).and_then(|a| a["name"].as_str()))
                        .unwrap_or_default()
                        .trim();
                    tracks.push(ExternalTrackDto {
                        title: title.to_owned(),
                        artist: artist.to_owned(),
                        album: t["inAlbum"]["name"].as_str().map(str::to_owned),
                        duration_secs: t["duration"].as_str().and_then(parse_iso8601_duration),
                        thumbnail_url: None,
                    });
                }
            }
        }
        search_from = body_start + end + 9;
    }

    if tracks.is_empty() {
        return Err(NekoplayError::NotFound {
            detail: "Amazon Music renders playlists dynamically — open Amazon Music inside the Accounts Hub WebView to fetch your signed-in playlists directly!".to_owned(),
        });
    }

    Ok(ExternalPlaylistDetailDto {
        service: "amazon_music".to_owned(),
        id: url.to_owned(),
        name,
        owner: "Amazon Music".to_owned(),
        thumbnail_url,
        tracks,
    })
}

/// Match a batch of external tracks (Spotify, Amazon Music, Apple Music, Deezer) to
/// playable YouTube Music `TrackDto`s in parallel with duration & title scoring.
pub(crate) async fn match_external_tracks(
    api: &Api,
    tracks: Vec<ExternalTrackDto>,
) -> Result<Vec<TrackDto>, NekoplayError> {
    let _ = api.visitor_data(false).await;
    let capped: Vec<(usize, ExternalTrackDto)> = tracks.into_iter().take(60).enumerate().collect();

    let mut matched: Vec<(usize, TrackDto)> = stream::iter(capped)
        .map(|(idx, ext)| async move {
            let query = if ext.artist.is_empty() {
                ext.title.clone()
            } else {
                format!("{} {}", ext.title, ext.artist)
            };
            let page = ytm::search_songs_page(api, &query, false).await.ok()?;
            let best = page
                .tracks
                .iter()
                .take(5)
                .min_by_key(|cand| {
                    let dur_diff = match (ext.duration_secs, cand.duration) {
                        (Some(a), Some(b)) => a.abs_diff(b),
                        _ => 15,
                    };
                    let title_penalty = if cand.title.to_ascii_lowercase().contains(&ext.title.to_ascii_lowercase()) {
                        0
                    } else {
                        20
                    };
                    dur_diff + title_penalty
                })?;
            Some((idx, track_to_dto(best, None)))
        })
        .buffer_unordered(6)
        .filter_map(|x| async move { x })
        .collect()
        .await;

    matched.sort_by_key(|(idx, _)| *idx);
    Ok(matched.into_iter().map(|(_, t)| t).collect())
}

fn extract_numeric_id(input: &str) -> Option<String> {
    let trimmed = input.trim();
    if !trimmed.is_empty() && trimmed.bytes().all(|b| b.is_ascii_digit()) {
        return Some(trimmed.to_owned());
    }
    trimmed
        .split(['/', '?', '&', '#'])
        .rev()
        .find(|seg| !seg.is_empty() && seg.len() >= 4 && seg.bytes().all(|b| b.is_ascii_digit()))
        .map(str::to_owned)
}

fn extract_meta_content(html: &str, property: &str) -> Option<String> {
    let needle = format!("property=\"{property}\"");
    let pos = html.find(&needle)?;
    let slice = &html[pos..html.len().min(pos + 512)];
    crate::ytmapi::between(slice, "content=\"", "\"").map(|s| s.replace("&amp;", "&").replace("&#39;", "'"))
}

fn parse_iso8601_duration(s: &str) -> Option<u32> {
    // Handles PT3M45S, PT4M, PT210S
    let rest = s.strip_prefix("PT")?;
    let mut total: u32 = 0;
    let mut num: u32 = 0;
    for ch in rest.chars() {
        if let Some(d) = ch.to_digit(10) {
            num = num.saturating_mul(10).saturating_add(d);
        } else {
            match ch {
                'H' => total = total.saturating_add(num.saturating_mul(3600)),
                'M' => total = total.saturating_add(num.saturating_mul(60)),
                'S' => total = total.saturating_add(num),
                _ => {}
            }
            num = 0;
        }
    }
    (total > 0).then_some(total)
}
