//! Secondary lossless FLAC audio source backed by Monochrome (`https://monochrome.st/`)
//! and HiFi-compatible public / self-hosted API instances.
//!
//! Design goals:
//! - Zero impact on YouTube Music primary reliability: strict fast-fail budgets & per-mirror
//!   health cooldowns (2 min) so unreachable/ISP-blocked mirrors never stall playback.
//! - Dynamic instance discovery from `https://monochrome.st/instances.json` (cached 15 min)
//!   merged with built-in defaults and an optional user-configured custom instance URL.
//! - Supports BOTH direct FLAC JSON manifests (`application/vnd.tidal.bts`, `LOSSLESS` 16-bit)
//!   and DASH XML manifests (`application/dash+xml`, `HI_RES_LOSSLESS` 24-bit up to 192 kHz)
//!   stored as short-lived local `.mpd` files for native Android Media3 `DashMediaSource`.

use std::collections::{HashMap, HashSet};
use std::path::Path;
use std::sync::{LazyLock, Mutex};
use std::time::{Duration, Instant};

use base64::Engine as _;
use serde_json::Value;

use super::bridge::{LinkDto, NekoplayError, TrackDto};
use super::playback::StreamInfoDto;

const INSTANCES_URL: &str = "https://monochrome.st/instances.json";
const MONOCHROME_UA: &str = "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36";

const DEFAULT_API_INSTANCES: &[&str] = &[
    "https://eu-central.monochrome.tf",
    "https://us-west.monochrome.tf",
    "https://arran.monochrome.tf",
    "https://api.monochrome.tf",
    "https://triton.squid.wtf",
    "https://wolf.qqdl.site",
    "https://maus.qqdl.site",
    "https://vogel.qqdl.site",
    "https://hund.qqdl.site",
    "https://tidal.kinoplus.online",
];

const DEFAULT_STREAMING_INSTANCES: &[&str] = &[
    "https://arran.monochrome.tf",
    "https://triton.squid.wtf",
    "https://wolf.qqdl.site",
    "https://maus.qqdl.site",
    "https://vogel.qqdl.site",
    "https://katze.qqdl.site",
    "https://hund.qqdl.site",
    "https://hifi.p1nkhamster.xyz",
];

const INSTANCES_CACHE_TTL: Duration = Duration::from_secs(15 * 60);
const SEARCH_CACHE_TTL: Duration = Duration::from_secs(5 * 60);
const MAX_SEARCH_CACHE_ENTRIES: usize = 48;
const FAILURE_COOLDOWN: Duration = Duration::from_secs(120);
const SEARCH_TIMEOUT: Duration = Duration::from_millis(2_400);
const TRACK_TIMEOUT: Duration = Duration::from_millis(3_000);
const TOTAL_RESOLVE_BUDGET: Duration = Duration::from_millis(4_200);

#[derive(Clone, Debug)]
struct DiscoveredInstances {
    fetched_at: Instant,
    api: Vec<String>,
    streaming: Vec<String>,
}

#[derive(Clone, Debug)]
struct CachedSearch {
    fetched_at: Instant,
    results: Vec<MonochromeCandidate>,
}

static INSTANCE_CACHE: LazyLock<Mutex<Option<DiscoveredInstances>>> = LazyLock::new(|| Mutex::new(None));
static FAILED_MIRRORS: LazyLock<Mutex<HashMap<String, Instant>>> = LazyLock::new(|| Mutex::new(HashMap::new()));
static LAST_FASTEST_API: LazyLock<Mutex<Option<String>>> = LazyLock::new(|| Mutex::new(None));
static LAST_FASTEST_STREAM: LazyLock<Mutex<Option<String>>> = LazyLock::new(|| Mutex::new(None));
static SEARCH_CACHE: LazyLock<Mutex<HashMap<String, CachedSearch>>> = LazyLock::new(|| Mutex::new(HashMap::new()));

/// Diagnostic report returned to Settings when testing Monochrome FLAC instances.
#[derive(Clone, Debug, uniffi::Record)]
pub struct MonochromeStatusDto {
    pub reachable_count: u32,
    pub total_checked: u32,
    pub active_instance: Option<String>,
    pub latency_ms: Option<u64>,
    pub summary: String,
}

#[derive(Clone, Debug, PartialEq)]
pub(crate) struct MonochromeCandidate {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub artists: Vec<String>,
    pub album: Option<String>,
    pub duration_secs: Option<u32>,
    pub thumbnail_url: Option<String>,
    pub audio_quality: Option<String>,
    pub explicit: bool,
}

#[derive(Clone, Debug, PartialEq)]
pub(crate) struct DecodedManifest {
    pub url: String,
    pub is_dash: bool,
    pub mime_type: String,
    pub dash_xml: Option<String>,
}

/// Normalize a user-supplied custom instance base URL (only `https://` or local `http://`).
pub(crate) fn sanitize_instance_url(raw: Option<&str>) -> Option<String> {
    let s = raw?.trim().trim_end_matches('/');
    if s.is_empty() {
        return None;
    }
    let parsed = url::Url::parse(s).ok()?;
    let scheme = parsed.scheme();
    let host = parsed.host_str()?.to_ascii_lowercase();
    let allowed = scheme == "https"
        || (scheme == "http"
            && (host == "localhost"
                || host == "127.0.0.1"
                || host.starts_with("192.168.")
                || host.starts_with("10.")
                || host.ends_with(".local")));
    if !allowed {
        return None;
    }
    Some(s.to_owned())
}

fn is_cooling_down(base: &str) -> bool {
    let guard = FAILED_MIRRORS.lock().unwrap_or_else(|e| e.into_inner());
    guard
        .get(base)
        .is_some_and(|failed_at| failed_at.elapsed() < FAILURE_COOLDOWN)
}

fn mark_failed(base: &str) {
    let mut guard = FAILED_MIRRORS.lock().unwrap_or_else(|e| e.into_inner());
    guard.insert(base.to_owned(), Instant::now());
}

fn mark_healthy(base: &str) {
    let mut guard = FAILED_MIRRORS.lock().unwrap_or_else(|e| e.into_inner());
    guard.remove(base);
}

fn note_fastest(slot: &LazyLock<Mutex<Option<String>>>, base: &str) {
    let mut guard = slot.lock().unwrap_or_else(|e| e.into_inner());
    *guard = Some(base.to_owned());
}

fn get_fastest(slot: &LazyLock<Mutex<Option<String>>>) -> Option<String> {
    slot.lock().unwrap_or_else(|e| e.into_inner()).clone()
}

async fn discover_instances(http: &reqwest::Client) -> (Vec<String>, Vec<String>) {
    {
        let guard = INSTANCE_CACHE.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(cached) = guard.as_ref() {
            if cached.fetched_at.elapsed() < INSTANCES_CACHE_TTL {
                return (cached.api.clone(), cached.streaming.clone());
            }
        }
    }

    let mut api: Vec<String> = Vec::new();
    let mut streaming: Vec<String> = Vec::new();

    if let Ok(resp) = http
        .get(INSTANCES_URL)
        .header("User-Agent", MONOCHROME_UA)
        .header("Accept", "application/json")
        .timeout(Duration::from_millis(2_500))
        .send()
        .await
    {
        if resp.status().is_success() {
            if let Ok(val) = resp.json::<Value>().await {
                if let Some(arr) = val.get("api").and_then(|v| v.as_array()) {
                    for u in arr.iter().filter_map(|v| v.as_str()) {
                        if let Some(clean) = sanitize_instance_url(Some(u)) {
                            api.push(clean);
                        }
                    }
                }
                if let Some(arr) = val.get("streaming").and_then(|v| v.as_array()) {
                    for u in arr.iter().filter_map(|v| v.as_str()) {
                        if let Some(clean) = sanitize_instance_url(Some(u)) {
                            streaming.push(clean);
                        }
                    }
                }
            }
        }
    }

    if api.is_empty() {
        api = DEFAULT_API_INSTANCES.iter().map(|s| (*s).to_owned()).collect();
    }
    if streaming.is_empty() {
        streaming = DEFAULT_STREAMING_INSTANCES.iter().map(|s| (*s).to_owned()).collect();
    }

    let mut guard = INSTANCE_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    *guard = Some(DiscoveredInstances {
        fetched_at: Instant::now(),
        api: api.clone(),
        streaming: streaming.clone(),
    });
    (api, streaming)
}

fn build_mirror_list(
    custom: Option<&str>,
    preferred_fastest: Option<String>,
    discovered: Vec<String>,
    ignore_cooldown: bool,
) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    if let Some(c) = sanitize_instance_url(custom) {
        if seen.insert(c.clone()) {
            out.push(c);
        }
    }
    if let Some(fast) = preferred_fastest {
        if (ignore_cooldown || !is_cooling_down(&fast)) && seen.insert(fast.clone()) {
            out.push(fast);
        }
    }
    for url in discovered {
        if seen.insert(url.clone()) && (ignore_cooldown || !is_cooling_down(&url)) {
            out.push(url);
        }
    }
    out
}

/// Convert a Tidal UUID cover identifier (`"a1b2c3d4-..."`) into a 640x640 artwork URL.
pub(crate) fn tidal_cover_url(cover_id: Option<&str>) -> Option<String> {
    let raw = cover_id?.trim();
    if raw.is_empty() {
        return None;
    }
    if raw.starts_with("http://") || raw.starts_with("https://") {
        return Some(raw.to_owned());
    }
    let path = raw.replace('-', "/");
    Some(format!("https://resources.tidal.com/images/{path}/640x640.jpg"))
}

/// Parse Monochrome / HiFi `/search/?s=...` JSON responses across all known API shapes.
pub(crate) fn parse_search_candidates(v: &Value) -> Vec<MonochromeCandidate> {
    let items = v
        .pointer("/data/tracks/items")
        .or_else(|| v.pointer("/data/items"))
        .or_else(|| v.pointer("/tracks/items"))
        .or_else(|| v.pointer("/items"))
        .and_then(|x| x.as_array());

    let Some(items) = items else {
        return Vec::new();
    };

    items
        .iter()
        .filter_map(|item| {
            let id = item
                .get("id")
                .and_then(|v| v.as_u64().map(|n| n.to_string()).or_else(|| v.as_str().map(str::to_owned)))?;
            let title = item.get("title")?.as_str()?.trim().to_owned();
            if title.is_empty() {
                return None;
            }
            let version = item
                .get("version")
                .and_then(|v| v.as_str())
                .map(str::trim)
                .filter(|s| !s.is_empty());
            let full_title = match version {
                Some(ver) if !title.to_ascii_lowercase().contains(&ver.to_ascii_lowercase()) => {
                    format!("{title} ({ver})")
                }
                _ => title,
            };

            let mut artists: Vec<String> = item
                .get("artists")
                .and_then(|a| a.as_array())
                .map(|arr| {
                    arr.iter()
                        .filter_map(|a| a.get("name").and_then(|n| n.as_str()).map(|s| s.trim().to_owned()))
                        .filter(|s| !s.is_empty())
                        .collect()
                })
                .unwrap_or_default();
            if artists.is_empty() {
                if let Some(primary) = item.pointer("/artist/name").and_then(|n| n.as_str()) {
                    let clean = primary.trim();
                    if !clean.is_empty() {
                        artists.push(clean.to_owned());
                    }
                }
            }
            if artists.is_empty() {
                return None;
            }
            let artist = artists.join(", ");
            let album = item
                .pointer("/album/title")
                .and_then(|v| v.as_str())
                .map(|s| s.trim().to_owned())
                .filter(|s| !s.is_empty());
            let duration_secs = item.get("duration").and_then(|v| v.as_u64()).map(|d| d as u32);
            let cover = item
                .pointer("/album/cover")
                .and_then(|v| v.as_str())
                .or_else(|| item.get("cover").and_then(|v| v.as_str()));
            let audio_quality = item
                .get("audioQuality")
                .and_then(|v| v.as_str())
                .map(str::to_owned);
            let explicit = item.get("explicit").and_then(|v| v.as_bool()).unwrap_or(false);

            Some(MonochromeCandidate {
                id,
                title: full_title,
                artist,
                artists,
                album,
                duration_secs,
                thumbnail_url: tidal_cover_url(cover),
                audio_quality,
                explicit,
            })
        })
        .collect()
}

fn normalize_text(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut last_space = true;
    for ch in s.chars() {
        let low = ch.to_ascii_lowercase();
        if low.is_alphanumeric() {
            out.push(low);
            last_space = false;
        } else if !last_space {
            out.push(' ');
            last_space = true;
        }
    }
    out.trim().to_owned()
}

fn strip_brackets(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut depth = 0u32;
    for ch in s.chars() {
        match ch {
            '(' | '[' | '【' => depth += 1,
            ')' | ']' | '】' => depth = depth.saturating_sub(1),
            _ if depth == 0 => out.push(ch),
            _ => {}
        }
    }
    out
}

/// Clean YouTube video-title noise (e.g. `Song - Official Video | Artist`, `Lyric Video`, `Full Song`)
/// so Monochrome/Tidal matching succeeds cleanly on YouTube Music titles.
pub(crate) fn clean_youtube_title(raw: &str) -> String {
    let no_brackets = strip_brackets(raw);
    let head = no_brackets.split('|').next().unwrap_or(&no_brackets).trim();
    let mut cleaned = head.to_owned();
    let noise_suffixes = [
        " - official music video",
        " - official video",
        " - official audio",
        " - official lyric video",
        " - lyric video",
        " - video song",
        " - full video song",
        " - full song",
        " - audio song",
        " - lyrical",
        " official music video",
        " official video",
        " official audio",
        " lyric video",
        " video song",
        " full song",
        " full video",
        " hd",
        " 4k",
    ];
    loop {
        let lower = cleaned.to_ascii_lowercase();
        let mut stripped = false;
        for suffix in noise_suffixes {
            if lower.ends_with(suffix) {
                let new_len = cleaned.len().saturating_sub(suffix.len());
                cleaned = cleaned[..new_len].trim_end_matches([' ', '-', '–', '—', ':']).trim().to_owned();
                stripped = true;
                break;
            }
        }
        if !stripped {
            break;
        }
    }
    if cleaned.is_empty() {
        raw.trim().to_owned()
    } else {
        cleaned
    }
}

fn token_overlap(a: &str, b: &str) -> f32 {
    let ta: HashSet<&str> = a.split_whitespace().filter(|t| t.len() > 1).collect();
    let tb: HashSet<&str> = b.split_whitespace().filter(|t| t.len() > 1).collect();
    if ta.is_empty() || tb.is_empty() {
        return 0.0;
    }
    let inter = ta.intersection(&tb).count() as f32;
    inter / (ta.len().max(tb.len()) as f32)
}

/// Select the best matching Monochrome FLAC track for a requested `(title, artist, duration_secs)`.
pub(crate) fn pick_best_candidate<'a>(
    candidates: &'a [MonochromeCandidate],
    want_title: &str,
    want_artist: &str,
    want_duration_secs: Option<u32>,
) -> Option<&'a MonochromeCandidate> {
    let target_title = normalize_text(&clean_youtube_title(want_title));
    let target_artist = normalize_text(want_artist);
    let want_lower = want_title.to_ascii_lowercase();
    let wants_remix = want_lower.contains("remix")
        || want_lower.contains("live")
        || want_lower.contains("karaoke")
        || want_lower.contains("instrumental")
        || want_lower.contains("slowed")
        || want_lower.contains("sped up");

    let mut best: Option<(f32, &MonochromeCandidate)> = None;

    for cand in candidates {
        let cand_title = normalize_text(&strip_brackets(&cand.title));
        let cand_artist = normalize_text(&cand.artist);
        let cand_lower = cand.title.to_ascii_lowercase();

        // Reject unwanted karaoke / slowed / remix mismatches unless requested.
        if !wants_remix
            && (cand_lower.contains("karaoke")
                || cand_lower.contains("tribute")
                || cand_lower.contains("8-bit")
                || cand_lower.contains("slowed"))
        {
            continue;
        }

        let title_score = if cand_title == target_title {
            1.0
        } else if cand_title.contains(&target_title) || target_title.contains(&cand_title) {
            0.85
        } else {
            token_overlap(&target_title, &cand_title)
        };

        let artist_score = if !target_artist.is_empty()
            && (cand_artist.contains(&target_artist) || target_artist.contains(&cand_artist))
        {
            1.0
        } else {
            token_overlap(&target_artist, &cand_artist)
        };

        if title_score < 0.45 || (!target_artist.is_empty() && artist_score < 0.30) {
            continue;
        }

        let mut score = title_score * 0.55 + artist_score * 0.30;

        if let (Some(w), Some(c)) = (want_duration_secs, cand.duration_secs) {
            let diff = w.abs_diff(c);
            if diff > 20 {
                continue;
            }
            score += match diff {
                0..=3 => 0.15,
                4..=8 => 0.10,
                _ => 0.03,
            };
        }

        if cand
            .audio_quality
            .as_deref()
            .is_some_and(|q| q.eq_ignore_ascii_case("HI_RES_LOSSLESS"))
        {
            score += 0.04;
        } else if cand
            .audio_quality
            .as_deref()
            .is_some_and(|q| q.eq_ignore_ascii_case("LOSSLESS"))
        {
            score += 0.02;
        }

        if best.is_none_or(|(best_score, _)| score > best_score) {
            best = Some((score, cand));
        }
    }

    best.filter(|(score, _)| *score >= 0.62).map(|(_, c)| c)
}

/// Decode a Monochrome `/track/` base64 manifest (either Tidal BTS JSON or DASH `<MPD>` XML).
pub(crate) fn decode_monochrome_manifest(
    manifest_raw: &str,
    track_id: &str,
    data_dir: &Path,
) -> Option<DecodedManifest> {
    let decoded_str = match base64::engine::general_purpose::STANDARD.decode(manifest_raw.trim()) {
        Ok(bytes) => String::from_utf8(bytes).ok()?,
        Err(_) => manifest_raw.trim().to_owned(),
    };

    // Case 1: DASH MPD XML (24-bit HI_RES_LOSSLESS FLAC segments)
    if decoded_str.contains("<MPD") {
        let dir = data_dir.join("monochrome_dash");
        let _ = std::fs::create_dir_all(&dir);
        let safe_id: String = track_id
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
            .collect();
        let file_path = dir.join(format!("{}.mpd", if safe_id.is_empty() { "track" } else { &safe_id }));
        if std::fs::write(&file_path, decoded_str.as_bytes()).is_ok() {
            let file_url = format!("file://{}", file_path.to_string_lossy().replace('\\', "/"));
            return Some(DecodedManifest {
                url: file_url,
                is_dash: true,
                mime_type: "application/dash+xml".to_owned(),
                dash_xml: Some(decoded_str),
            });
        }
        return None;
    }

    // Case 2: Direct BTS JSON manifest (`{"mimeType":"audio/flac","codecs":"flac","urls":[...]}`)
    let parsed: Value = serde_json::from_str(&decoded_str).ok()?;
    let mime = parsed
        .get("mimeType")
        .and_then(|v| v.as_str())
        .unwrap_or("audio/flac")
        .to_owned();
    let urls = parsed.get("urls").and_then(|v| v.as_array())?;
    let mut valid_urls: Vec<String> = urls
        .iter()
        .filter_map(|v| v.as_str())
        .filter(|u| u.starts_with("https://") || u.starts_with("http://"))
        .map(str::to_owned)
        .collect();
    if valid_urls.is_empty() {
        return None;
    }

    let priority = ["flac", "lossless", "hi-res", "high"];
    valid_urls.sort_by_key(|u| {
        let low = u.to_ascii_lowercase();
        priority
            .iter()
            .position(|k| low.contains(k))
            .unwrap_or(999)
    });

    Some(DecodedManifest {
        url: valid_urls.remove(0),
        is_dash: false,
        mime_type: mime,
        dash_xml: None,
    })
}

async fn fetch_json_checked(http: &reqwest::Client, url: &str, timeout: Duration) -> Option<Value> {
    let resp = http
        .get(url)
        .header("User-Agent", MONOCHROME_UA)
        .header("Accept", "application/json")
        .timeout(timeout)
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let ct = resp
        .headers()
        .get(reqwest::header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .unwrap_or_default()
        .to_ascii_lowercase();
    if ct.contains("text/html") {
        return None;
    }
    let text = resp.text().await.ok()?;
    let trimmed = text.trim_start();
    if !trimmed.starts_with('{') && !trimmed.starts_with('[') {
        return None;
    }
    serde_json::from_str::<Value>(trimmed).ok()
}

/// Search Monochrome HiFi mirrors concurrently (hedged race across top 3 healthy mirrors)
/// with 5-minute in-memory result caching for snappy FLAC tab loading and mid-song upgrades.
pub(crate) async fn search_tracks_raw(
    http: &reqwest::Client,
    query: &str,
    custom_instance: Option<&str>,
) -> Vec<MonochromeCandidate> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let cache_key = format!("{}|{}", q.to_ascii_lowercase(), custom_instance.unwrap_or("").trim());
    {
        let guard = SEARCH_CACHE.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(hit) = guard.get(&cache_key) {
            if hit.fetched_at.elapsed() < SEARCH_CACHE_TTL {
                return hit.results.clone();
            }
        }
    }

    let (discovered_api, _) = discover_instances(http).await;
    let mirrors = build_mirror_list(
        custom_instance,
        get_fastest(&LAST_FASTEST_API),
        discovered_api,
        false,
    );
    let raced: Vec<String> = mirrors.into_iter().take(3).collect();
    if raced.is_empty() {
        return Vec::new();
    }

    let mut set = tokio::task::JoinSet::new();
    for base in raced {
        let client = http.clone();
        let q_owned = q.to_owned();
        set.spawn(async move {
            let Ok(mut url) = url::Url::parse(&format!("{base}/search/")) else {
                return (base, None);
            };
            url.query_pairs_mut().append_pair("s", &q_owned);
            let parsed = fetch_json_checked(&client, url.as_str(), SEARCH_TIMEOUT)
                .await
                .map(|json| parse_search_candidates(&json));
            (base, parsed)
        });
    }

    let mut winner: Vec<MonochromeCandidate> = Vec::new();
    let deadline = tokio::time::Instant::now() + TOTAL_RESOLVE_BUDGET;
    while let Ok(Some(joined)) = tokio::time::timeout_at(deadline, set.join_next()).await {
        if let Ok((base, Some(candidates))) = joined {
            mark_healthy(&base);
            if !candidates.is_empty() {
                note_fastest(&LAST_FASTEST_API, &base);
                winner = candidates;
                set.abort_all();
                break;
            }
        } else if let Ok((base, None)) = joined {
            mark_failed(&base);
        }
    }
    set.abort_all();

    if !winner.is_empty() {
        let mut guard = SEARCH_CACHE.lock().unwrap_or_else(|e| e.into_inner());
        if guard.len() >= MAX_SEARCH_CACHE_ENTRIES {
            guard.retain(|_, v| v.fetched_at.elapsed() < SEARCH_CACHE_TTL);
            if guard.len() >= MAX_SEARCH_CACHE_ENTRIES {
                if let Some(oldest_k) = guard
                    .iter()
                    .min_by_key(|(_, v)| v.fetched_at)
                    .map(|(k, _)| k.clone())
                {
                    guard.remove(&oldest_k);
                }
            }
        }
        guard.insert(
            cache_key,
            CachedSearch {
                fetched_at: Instant::now(),
                results: winner.clone(),
            },
        );
    }

    winner
}

/// Public UniFFI search helper returning Monochrome FLAC results as `TrackDto` with `mono:` IDs.
pub(crate) async fn search_monochrome_tracks(
    query: &str,
    custom_instance: Option<&str>,
) -> Result<Vec<TrackDto>, NekoplayError> {
    let http = crate::proxy::http();
    let results = search_tracks_raw(&http, query, custom_instance).await;
    Ok(results
        .into_iter()
        .take(25)
        .map(|c| {
            let badge = match c.audio_quality.as_deref() {
                Some("HI_RES_LOSSLESS") => "Hi-Res FLAC",
                Some("LOSSLESS") => "FLAC",
                _ => "Monochrome",
            };
            let album_label = match c.album {
                Some(alb) => Some(format!("{alb} · {badge}")),
                None => Some(badge.to_owned()),
            };
            TrackDto {
                id: format!("mono:{}", c.id),
                title: c.title,
                artist_line: c.artist,
                artists: c
                    .artists
                    .into_iter()
                    .map(|name| LinkDto { name, id: None })
                    .collect(),
                album_name: album_label,
                album_id: None,
                duration_secs: c.duration_secs,
                thumbnail_url: c.thumbnail_url,
                track_nr: None,
                explicit: c.explicit,
                is_video: false,
                set_video_id: None,
            }
        })
        .collect())
}

/// Resolve a direct Monochrome track ID (`id` without `mono:` prefix) into a playable FLAC `StreamInfoDto`
/// by racing the top 3 healthy streaming mirrors concurrently.
pub(crate) async fn resolve_monochrome_track_id(
    http: &reqwest::Client,
    track_id: &str,
    video_id_key: &str,
    duration_fallback_secs: Option<u32>,
    hi_res_flac: bool,
    custom_instance: Option<&str>,
    data_dir: &Path,
) -> Option<StreamInfoDto> {
    let (_, discovered_stream) = discover_instances(http).await;
    let mirrors = build_mirror_list(
        custom_instance,
        get_fastest(&LAST_FASTEST_STREAM),
        discovered_stream,
        false,
    );
    let raced: Vec<String> = mirrors.into_iter().take(3).collect();
    if raced.is_empty() {
        return None;
    }

    let qualities: Vec<&'static str> = if hi_res_flac {
        vec!["HI_RES_LOSSLESS", "LOSSLESS"]
    } else {
        vec!["LOSSLESS"]
    };

    let mut set = tokio::task::JoinSet::new();
    for base in raced {
        let client = http.clone();
        let tid = track_id.to_owned();
        let vkey = video_id_key.to_owned();
        let dir = data_dir.to_path_buf();
        let qs = qualities.clone();
        set.spawn(async move {
            let mut any_response = false;
            for quality in qs {
                let url = format!("{base}/track/?id={tid}&quality={quality}");
                let Some(json) = fetch_json_checked(&client, &url, TRACK_TIMEOUT).await else {
                    break;
                };
                any_response = true;

                let td = json.get("data").unwrap_or(&json);
                let manifest_raw = td.get("manifest").and_then(|v| v.as_str());
                let decoded = manifest_raw.and_then(|m| decode_monochrome_manifest(m, &tid, &dir));

                let (stream_url, is_dash, mime_type) = if let Some(d) = decoded {
                    (d.url, d.is_dash, d.mime_type)
                } else if let Some(direct) = td
                    .get("OriginalTrackUrl")
                    .or_else(|| td.get("originalTrackUrl"))
                    .or_else(|| td.get("url"))
                    .and_then(|v| v.as_str())
                    .filter(|u| u.starts_with("https://") || u.starts_with("http://"))
                {
                    (direct.to_owned(), false, "audio/flac".to_owned())
                } else {
                    continue;
                };

                let bit_depth = td
                    .get("bitDepth")
                    .and_then(|v| v.as_u64())
                    .map(|n| n as u32)
                    .or_else(|| if quality == "HI_RES_LOSSLESS" { Some(24) } else { Some(16) });
                let sample_rate_hz = td
                    .get("sampleRate")
                    .and_then(|v| v.as_u64())
                    .map(|n| n as u32)
                    .or(Some(44_100));
                let loudness_db = td.get("trackReplayGain").and_then(|v| v.as_f64()).map(|g| g as f32);
                let actual_quality = td
                    .get("audioQuality")
                    .and_then(|v| v.as_str())
                    .unwrap_or(quality);
                let is_flac = mime_type.contains("flac")
                    || actual_quality.contains("LOSSLESS")
                    || is_dash;
                let source_client = if actual_quality.eq_ignore_ascii_case("HI_RES_LOSSLESS") {
                    "monochrome_hires"
                } else {
                    "monochrome_flac"
                };
                let approx_bps = match (bit_depth, sample_rate_hz) {
                    (Some(24), Some(sr)) if sr >= 96_000 => Some(2_800_000),
                    (Some(24), _) => Some(1_600_000),
                    _ => Some(950_000),
                };

                log::info!(
                    "Monochrome resolved {vkey} via {base} -> {actual_quality} ({bit_depth:?}-bit / {sample_rate_hz:?} Hz, dash={is_dash})"
                );

                return (
                    base,
                    true,
                    Some(StreamInfoDto {
                        video_id: vkey,
                        url: stream_url,
                        is_hls: false,
                        is_dash,
                        is_flac,
                        bit_depth,
                        sample_rate_hz,
                        user_agent: MONOCHROME_UA.to_owned(),
                        origin: Some("https://monochrome.st".to_owned()),
                        mime_type,
                        duration_ms: u64::from(duration_fallback_secs.unwrap_or(0)) * 1000,
                        content_length: 0,
                        loudness_db,
                        is_opus: false,
                        itag: 0,
                        bitrate_bps: approx_bps,
                        source_client: source_client.to_owned(),
                    }),
                );
            }
            (base, any_response, None)
        });
    }

    let deadline = tokio::time::Instant::now() + TOTAL_RESOLVE_BUDGET;
    while let Ok(Some(joined)) = tokio::time::timeout_at(deadline, set.join_next()).await {
        if let Ok((base, responded, maybe_stream)) = joined {
            if responded {
                mark_healthy(&base);
            } else {
                mark_failed(&base);
            }
            if let Some(stream) = maybe_stream {
                note_fastest(&LAST_FASTEST_STREAM, &base);
                set.abort_all();
                return Some(stream);
            }
        }
    }
    set.abort_all();
    None
}

/// Match a YouTube Music song by `(title, artist, duration_secs)` on Monochrome and resolve FLAC.
pub(crate) async fn resolve_flac_for_song(
    http: &reqwest::Client,
    video_id: &str,
    title: &str,
    artist: &str,
    duration_secs: Option<u32>,
    hi_res_flac: bool,
    custom_instance: Option<&str>,
    data_dir: &Path,
) -> Option<StreamInfoDto> {
    let clean_title = clean_youtube_title(title);
    let primary_artist = artist
        .split([',', '&', '•'])
        .next()
        .unwrap_or(artist)
        .trim();
    let query = format!("{} {}", clean_title.trim(), primary_artist).trim().to_owned();
    if query.is_empty() {
        return None;
    }

    let candidates = search_tracks_raw(http, &query, custom_instance).await;
    let best = pick_best_candidate(&candidates, title, artist, duration_secs).or_else(|| {
        // Secondary pass with bare title if combined artist had label/channel noise (e.g. "Sony Music India")
        pick_best_candidate(&candidates, &clean_title, "", duration_secs)
    })?;
    resolve_monochrome_track_id(
        http,
        &best.id,
        video_id,
        best.duration_secs.or(duration_secs),
        hi_res_flac,
        custom_instance,
        data_dir,
    )
    .await
}

/// Probe Monochrome HiFi instances concurrently and return live health status for Settings UI.
pub(crate) async fn test_monochrome_source(custom_instance: Option<&str>) -> MonochromeStatusDto {
    let http = crate::proxy::http();
    let (discovered_api, _) = discover_instances(&http).await;
    let mirrors = build_mirror_list(
        custom_instance,
        get_fastest(&LAST_FASTEST_API),
        discovered_api,
        true,
    );
    let to_check: Vec<String> = mirrors.into_iter().take(5).collect();
    let total = to_check.len() as u32;

    let mut set = tokio::task::JoinSet::new();
    for base in to_check {
        let client = http.clone();
        set.spawn(async move {
            let t0 = Instant::now();
            let url = format!("{base}/search/?s=Clair+de+Lune");
            let ok = fetch_json_checked(&client, &url, Duration::from_millis(2_500))
                .await
                .is_some_and(|json| !parse_search_candidates(&json).is_empty());
            (base, ok, t0.elapsed().as_millis() as u64)
        });
    }

    let mut reachable = 0u32;
    let mut fastest_host: Option<String> = None;
    let mut fastest_ms: Option<u64> = None;

    while let Some(Ok((base, ok, elapsed))) = set.join_next().await {
        if ok {
            reachable += 1;
            mark_healthy(&base);
            if fastest_ms.is_none_or(|m| elapsed < m) {
                fastest_ms = Some(elapsed);
                fastest_host = Some(base.clone());
                note_fastest(&LAST_FASTEST_API, &base);
            }
        }
    }

    let summary = if let (Some(host), Some(ms)) = (&fastest_host, fastest_ms) {
        format!("{reachable}/{total} Monochrome FLAC mirrors online · fastest {host} ({ms} ms)")
    } else {
        "No public Monochrome FLAC mirrors reachable on current network DNS — YouTube Music fallback stays active, or set a custom HiFi instance URL.".to_owned()
    };

    MonochromeStatusDto {
        reachable_count: reachable,
        total_checked: total,
        active_instance: fastest_host,
        latency_ms: fastest_ms,
        summary,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn sanitize_instance_url_allows_https_and_local_http_only() {
        assert_eq!(
            sanitize_instance_url(Some(" https://api.monochrome.tf/ ")),
            Some("https://api.monochrome.tf".to_owned())
        );
        assert_eq!(
            sanitize_instance_url(Some("http://192.168.1.50:8080/")),
            Some("http://192.168.1.50:8080".to_owned())
        );
        assert_eq!(sanitize_instance_url(Some("http://evil.example.com")), None);
        assert_eq!(sanitize_instance_url(Some("file:///etc/passwd")), None);
        assert_eq!(sanitize_instance_url(Some("")), None);
    }

    #[test]
    fn parse_search_candidates_handles_all_monochrome_shapes() {
        let payload = json!({
            "data": {
                "items": [
                    {
                        "id": 77654321,
                        "title": "Get Lucky",
                        "version": "Radio Edit",
                        "duration": 248,
                        "explicit": false,
                        "audioQuality": "HI_RES_LOSSLESS",
                        "artist": { "name": "Daft Punk" },
                        "artists": [{ "name": "Daft Punk" }, { "name": "Pharrell Williams" }],
                        "album": {
                            "title": "Random Access Memories",
                            "cover": "11223344-5566-7788-99aa-bbccddeeff00"
                        }
                    }
                ]
            }
        });
        let list = parse_search_candidates(&payload);
        assert_eq!(list.len(), 1);
        assert_eq!(list[0].id, "77654321");
        assert_eq!(list[0].title, "Get Lucky (Radio Edit)");
        assert_eq!(list[0].artist, "Daft Punk, Pharrell Williams");
        assert_eq!(
            list[0].thumbnail_url.as_deref(),
            Some("https://resources.tidal.com/images/11223344/5566/7788/99aa/bbccddeeff00/640x640.jpg")
        );
    }

    #[test]
    fn pick_best_candidate_prefers_exact_flac_and_rejects_karaoke() {
        let candidates = vec![
            MonochromeCandidate {
                id: "1".into(),
                title: "Get Lucky (Karaoke Version)".into(),
                artist: "Daft Punk".into(),
                artists: vec!["Daft Punk".into()],
                album: None,
                duration_secs: Some(248),
                thumbnail_url: None,
                audio_quality: Some("HI_RES_LOSSLESS".into()),
                explicit: false,
            },
            MonochromeCandidate {
                id: "2".into(),
                title: "Get Lucky".into(),
                artist: "Daft Punk".into(),
                artists: vec!["Daft Punk".into()],
                album: Some("Random Access Memories".into()),
                duration_secs: Some(249),
                thumbnail_url: None,
                audio_quality: Some("HI_RES_LOSSLESS".into()),
                explicit: false,
            },
        ];
        let picked = pick_best_candidate(&candidates, "Get Lucky (Official Audio)", "Daft Punk", Some(248))
            .expect("should match exact song");
        assert_eq!(picked.id, "2");
    }

    #[test]
    fn decode_monochrome_manifest_handles_bts_json_and_dash_xml() {
        let dir = std::env::temp_dir().join(format!("nekoplay-mono-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();

        let bts_json = r#"{"mimeType":"audio/flac","codecs":"flac","urls":["https://cdn.example/track.m4a","https://cdn.example/track_lossless.flac"]}"#;
        let bts_b64 = base64::engine::general_purpose::STANDARD.encode(bts_json);
        let decoded_bts = decode_monochrome_manifest(&bts_b64, "12345", &dir).expect("bts decode");
        assert!(!decoded_bts.is_dash);
        assert_eq!(decoded_bts.mime_type, "audio/flac");
        assert_eq!(decoded_bts.url, "https://cdn.example/track_lossless.flac");

        let mpd_xml = r#"<?xml version="1.0"?><MPD type="static"><Period><AdaptationSet mimeType="audio/mp4"/></Period></MPD>"#;
        let mpd_b64 = base64::engine::general_purpose::STANDARD.encode(mpd_xml);
        let decoded_dash = decode_monochrome_manifest(&mpd_b64, "99887", &dir).expect("dash decode");
        assert!(decoded_dash.is_dash);
        assert_eq!(decoded_dash.mime_type, "application/dash+xml");
        assert!(decoded_dash.url.starts_with("file://"));
        assert!(dir.join("monochrome_dash").join("99887.mpd").exists());

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn clean_youtube_title_strips_video_and_pipe_noise() {
        assert_eq!(
            clean_youtube_title("Chavanprash - Video Song | Amit Trivedi | Divya Kumar"),
            "Chavanprash"
        );
        assert_eq!(
            clean_youtube_title("Blinding Lights (Official Music Video) - HD"),
            "Blinding Lights"
        );
        assert_eq!(
            clean_youtube_title("Yoru ni Kakeru [Official Audio]"),
            "Yoru ni Kakeru"
        );
    }

    #[test]
    fn build_mirror_list_promotes_custom_then_fastest() {
        let list = build_mirror_list(
            Some("https://custom.hifi.local"),
            Some("https://fast.mirror.tf".to_owned()),
            vec![
                "https://slow.mirror.tf".to_owned(),
                "https://fast.mirror.tf".to_owned(),
            ],
            true,
        );
        assert_eq!(
            list,
            vec![
                "https://custom.hifi.local",
                "https://fast.mirror.tf",
                "https://slow.mirror.tf"
            ]
        );
    }
}
