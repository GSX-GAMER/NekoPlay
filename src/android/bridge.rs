//! UniFFI Kotlin-Rust bridge for Nekoplay (`NekoplayCore` v2.0).
//!
//! Exposes full upstream Aeri backend capabilities to Android Kotlin:
//! - Home, Explore (New Releases, Charts, Moods & Genres), Listen Again
//! - Resilient Search (pre-warmed visitorData, retries, pagination, suggestions, link parsing)
//! - Albums, Playlists (CRUD), Artists, Library, Liked Songs, History, Uploads
//! - Song ratings, Credits, Related shelves, Radio/Up Next
//! - Multi-provider synced karaoke lyrics + manual lyrics search
//! - SponsorBlock non-music skip segments
//! - ListenBrainz scrobbling
//! - Stream resolution (visionOS, HLS, web_music/TV + embedded QuickJS) & Rust DSP

use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;

use serde_json::json;
use tokio::runtime::Runtime;

use crate::jsc::Solver;
use crate::link::{self, Link as ParsedLink};
use crate::locale::Locale;
use crate::lyrics::{self, LyricsSet, Provider, SyncKind};
use crate::model::{self, Card, Chip, Shelf, ShelfKind, Target, Track};
use crate::proxy;
use crate::sponsorblock;
use crate::types::{ArtistPage, Collection};
use crate::ytm::{self, Filter, SongRating};
use crate::ytmapi::Api;

use super::auth;
use super::external::{
    self, ExternalAccountDto, ExternalPlaylistDetailDto, ExternalTrackDto,
};
use super::monochrome::{self, MonochromeStatusDto};
use super::playback::{self, StreamInfoDto};

/// Typed errors surfaced to Kotlin as exceptions.
/// Note: Field is named `detail` (not `message`) to avoid clashing with Kotlin `Throwable.message`.
#[derive(Debug, uniffi::Error)]
pub enum NekoplayError {
    NetworkError { detail: String },
    AuthError { detail: String },
    PlaybackError { detail: String },
    NotFound { detail: String },
    InternalError { detail: String },
}

impl std::fmt::Display for NekoplayError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::NetworkError { detail } => write!(f, "Network error: {detail}"),
            Self::AuthError { detail } => write!(f, "Authentication error: {detail}"),
            Self::PlaybackError { detail } => write!(f, "Playback error: {detail}"),
            Self::NotFound { detail } => write!(f, "Not found: {detail}"),
            Self::InternalError { detail } => write!(f, "Internal error: {detail}"),
        }
    }
}

impl std::error::Error for NekoplayError {}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LinkDto {
    pub name: String,
    pub id: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct TrackDto {
    pub id: String,
    pub title: String,
    pub artist_line: String,
    pub artists: Vec<LinkDto>,
    pub album_name: Option<String>,
    pub album_id: Option<String>,
    pub duration_secs: Option<u32>,
    pub thumbnail_url: Option<String>,
    pub track_nr: Option<u16>,
    pub explicit: bool,
    pub is_video: bool,
    pub set_video_id: Option<String>,
}

#[derive(Clone, Debug, uniffi::Enum)]
pub enum CardTargetDto {
    Song { track: TrackDto },
    Album { id: String },
    Playlist { id: String },
    Artist { id: String },
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CardDto {
    pub title: String,
    pub subtitle: String,
    pub thumbnail_url: Option<String>,
    pub target: CardTargetDto,
    pub round: bool,
}

#[derive(Clone, Debug, uniffi::Enum)]
pub enum ShelfContentDto {
    Cards { cards: Vec<CardDto> },
    Songs { tracks: Vec<TrackDto>, episodes: bool },
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ShelfDto {
    pub title: String,
    pub strapline: Option<String>,
    pub more_browse_id: Option<String>,
    pub more_params: Option<String>,
    pub content: ShelfContentDto,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ChipDto {
    pub title: String,
    pub params: Option<String>,
    pub selected: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct HomePageDto {
    pub chips: Vec<ChipDto>,
    pub shelves: Vec<ShelfDto>,
    pub continuation: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MoodDto {
    pub title: String,
    pub params: String,
    pub color_argb: u32,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MoodGroupDto {
    pub title: String,
    pub moods: Vec<MoodDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CountryOptionDto {
    pub code: String,
    pub selected: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ExplorePageDto {
    pub new_albums: Vec<CardDto>,
    pub chart_playlists: Vec<CardDto>,
    pub top_songs: Vec<TrackDto>,
    pub countries: Vec<CountryOptionDto>,
    pub mood_groups: Vec<MoodGroupDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MoodPageDto {
    pub title: String,
    pub params: String,
    pub shelves: Vec<ShelfDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ListenAgainPageDto {
    pub cards: Vec<CardDto>,
    pub continuation: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct SearchResultsDto {
    pub query: String,
    pub top_result: Option<CardDto>,
    pub songs: Vec<TrackDto>,
    pub videos: Vec<TrackDto>,
    pub albums: Vec<CardDto>,
    pub artists: Vec<CardDto>,
    pub playlists: Vec<CardDto>,
    pub songs_continuation: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct SearchMoreDto {
    pub tracks: Vec<TrackDto>,
    pub continuation: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct SearchSuggestionsDto {
    pub queries: Vec<String>,
    pub cards: Vec<CardDto>,
}

#[derive(Clone, Debug, uniffi::Enum)]
pub enum ResolvedLinkDto {
    Song { track: TrackDto },
    Album { id: String },
    Playlist { id: String },
    Artist { id: String },
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CollectionDto {
    pub id: String,
    pub is_album: bool,
    pub save_id: Option<String>,
    pub mix_id: Option<String>,
    pub title: String,
    pub subtitle: String,
    pub artists: Vec<LinkDto>,
    pub description: Option<String>,
    pub thumbnail_url: Option<String>,
    pub tracks: Vec<TrackDto>,
    pub owned: bool,
    pub count: Option<u64>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ArtistReleaseShelfDto {
    pub title: String,
    pub cards: Vec<CardDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ArtistPageDto {
    pub id: String,
    pub name: String,
    pub banner_url: Option<String>,
    pub subscribers: Option<u64>,
    pub monthly_audience: Option<u64>,
    pub subscribed: bool,
    pub channel_id: Option<String>,
    pub mix_id: Option<String>,
    pub description: Option<String>,
    pub top_tracks: Vec<TrackDto>,
    pub top_playlist_id: Option<String>,
    pub releases: Vec<ArtistReleaseShelfDto>,
    pub playlists: Vec<CardDto>,
    pub similar_artists: Vec<CardDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LibraryDto {
    pub playlists: Vec<CardDto>,
    pub albums: Vec<CardDto>,
    pub artists: Vec<CardDto>,
    pub liked_songs_playlist_id: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct AccountInfoDto {
    pub signed_in: bool,
    pub name: Option<String>,
    pub avatar_url: Option<String>,
    pub channel_id: Option<String>,
    pub session_json: Option<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ChannelDto {
    pub page_id: Option<String>,
    pub name: String,
    pub handle: Option<String>,
    pub avatar_url: Option<String>,
    pub selected: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CreditDto {
    pub role: String,
    pub names: Vec<String>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct SkipSegmentDto {
    pub start_secs: f64,
    pub end_secs: f64,
    pub video_duration_secs: f64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LyricWordDto {
    pub start_ms: i32,
    pub duration_ms: i32,
    pub text: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LyricLineDto {
    pub start_ms: i32,
    pub duration_ms: i32,
    pub text: String,
    pub words: Vec<LyricWordDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LyricsDto {
    pub provider: String,
    pub sync_kind: String,
    pub language: Option<String>,
    pub lines: Vec<LyricLineDto>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct LyricsSetDto {
    pub video_id: String,
    pub sources: Vec<LyricsDto>,
}

// --------------------------------------------------------------- conversions

fn thumb_url(thumbs: &[model::Thumb], px: u32) -> Option<String> {
    model::pick(thumbs, px).map(|u| model::sized(u, px))
}

pub(crate) fn track_to_dto(t: &Track, set_video_id: Option<String>) -> TrackDto {
    TrackDto {
        id: t.id.clone(),
        title: t.title.clone(),
        artist_line: t.artist_line(),
        artists: t
            .artists
            .iter()
            .map(|a| LinkDto {
                name: a.name.clone(),
                id: a.id.clone(),
            })
            .collect(),
        album_name: t.album.as_ref().map(|a| a.name.clone()),
        album_id: t.album.as_ref().and_then(|a| a.id.clone()),
        duration_secs: t.duration,
        thumbnail_url: thumb_url(&t.thumbs, 544),
        track_nr: t.track_nr,
        explicit: t.explicit,
        is_video: t.has_video(),
        set_video_id,
    }
}

fn card_to_dto(c: &Card) -> CardDto {
    let target = match &c.target {
        Target::Song(t) => CardTargetDto::Song {
            track: track_to_dto(t, None),
        },
        Target::Album(id) => CardTargetDto::Album { id: id.clone() },
        Target::Playlist(id) => CardTargetDto::Playlist { id: id.clone() },
        Target::Artist(id) => CardTargetDto::Artist { id: id.clone() },
    };
    CardDto {
        title: c.title.clone(),
        subtitle: c.subtitle.clone(),
        thumbnail_url: thumb_url(&c.thumbs, 544),
        target,
        round: c.round,
    }
}

fn shelf_to_dto(s: Shelf) -> ShelfDto {
    let content = match s.kind {
        ShelfKind::Cards(cards) => ShelfContentDto::Cards {
            cards: cards.iter().map(card_to_dto).collect(),
        },
        ShelfKind::Songs { tracks, episodes, .. } => ShelfContentDto::Songs {
            tracks: tracks.iter().map(|t| track_to_dto(t, None)).collect(),
            episodes,
        },
    };
    ShelfDto {
        title: s.title,
        strapline: s.strapline,
        more_browse_id: s.more.as_ref().map(|m| m.id.clone()),
        more_params: s.more.and_then(|m| m.params),
        content,
    }
}

fn chip_to_dto(c: Chip) -> ChipDto {
    ChipDto {
        title: c.title,
        params: c.params,
        selected: c.selected,
    }
}

fn collection_to_dto(c: Collection) -> CollectionDto {
    let tracks = c
        .tracks
        .iter()
        .enumerate()
        .map(|(i, t)| {
            let set_id = c.set_ids.get(i).and_then(|s| s.clone());
            track_to_dto(t, set_id)
        })
        .collect();
    CollectionDto {
        id: c.id,
        is_album: c.is_album,
        save_id: c.save_id,
        mix_id: c.mix,
        title: c.title,
        subtitle: c.subtitle,
        artists: c
            .artists
            .into_iter()
            .map(|a| LinkDto { name: a.name, id: a.id })
            .collect(),
        description: c.description,
        thumbnail_url: thumb_url(&c.thumbs, 800),
        tracks,
        owned: c.owned,
        count: c.count,
    }
}

fn artist_to_dto(a: ArtistPage) -> ArtistPageDto {
    ArtistPageDto {
        id: a.id,
        name: a.name,
        banner_url: thumb_url(&a.banner, 1080),
        subscribers: a.subscribers,
        monthly_audience: a.monthly_audience,
        subscribed: a.subscribed,
        channel_id: a.channel_id,
        mix_id: a.mix,
        description: a.description,
        top_tracks: a.top.iter().map(|t| track_to_dto(t, None)).collect(),
        top_playlist_id: a.top_playlist,
        releases: a
            .releases
            .into_iter()
            .map(|r| ArtistReleaseShelfDto {
                title: r.title,
                cards: r.cards.iter().map(card_to_dto).collect(),
            })
            .collect(),
        playlists: a.playlists.iter().map(card_to_dto).collect(),
        similar_artists: a.similar.iter().map(card_to_dto).collect(),
    }
}

fn lyrics_set_to_dto(video_id: String, set: LyricsSet) -> LyricsSetDto {
    let mut sources = Vec::new();
    for p in Provider::ALL {
        if let Some(l) = set.get(p).filter(|l| lyrics::usable(l)) {
            let sync_kind = match p.sync() {
                SyncKind::Syllable => "syllable",
                SyncKind::Word => "word",
                SyncKind::Line => "line",
                SyncKind::Unsynced => "unsynced",
            };
            sources.push(LyricsDto {
                provider: p.name().to_owned(),
                sync_kind: sync_kind.to_owned(),
                language: l.language.clone(),
                lines: l
                    .lines
                    .iter()
                    .map(|line| LyricLineDto {
                        start_ms: line.start,
                        duration_ms: line.dur,
                        text: line.text.clone(),
                        words: line
                            .parts
                            .iter()
                            .map(|part| LyricWordDto {
                                start_ms: part.start,
                                duration_ms: part.dur,
                                text: part.text.clone(),
                            })
                            .collect(),
                    })
                    .collect(),
            });
        }
    }
    LyricsSetDto { video_id, sources }
}

// --------------------------------------------------------------- NekoplayCore

/// Thread-safe Rust backend instance exposed to Android Kotlin via UniFFI.
#[derive(uniffi::Object)]
pub struct NekoplayCore {
    data_dir: PathBuf,
    rt: Runtime,
    api: Arc<Api>,
    solver: Arc<Solver>,
    lyrics: Arc<lyrics::Client>,
}

#[uniffi::export]
impl NekoplayCore {
    /// Initialize `NekoplayCore` with the Android app's private data directory (`context.filesDir`).
    #[uniffi::constructor]
    pub fn new(data_dir: String) -> Result<Arc<Self>, NekoplayError> {
        super::init_android_logging();
        crate::i18n::init(None);

        let dir = PathBuf::from(&data_dir);
        let _ = std::fs::create_dir_all(&dir);
        proxy::init(&dir);

        // Compact Tokio thread pool tuned for Android: minimal RAM & thread overhead
        // while retaining full async concurrency for parallel network requests.
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .max_blocking_threads(4)
            .thread_stack_size(1024 * 1024)
            .enable_all()
            .thread_name("nekoplay-rt")
            .build()
            .map_err(|e| NekoplayError::InternalError {
                detail: format!("Failed to create Tokio runtime: {e}"),
            })?;

        let api = Arc::new(Api::new(&dir));
        let solver = Arc::new(Solver::new(&dir));
        let lyrics_client = Arc::new(lyrics::Client::new(proxy::http(), &dir));

        // Pre-warm InnerTube visitorData and client version in the background so
        // concurrent search/home/explore calls don't contend on cold start.
        let warm_api = api.clone();
        rt.spawn(async move {
            let _ = warm_api.visitor_data(false).await;
        });

        log::info!("NekoplayCore v2 initialized (data_dir configured)");
        Ok(Arc::new(Self {
            data_dir: dir,
            rt,
            api,
            solver,
            lyrics: lyrics_client,
        }))
    }

    // ---- Music Discovery & Explore ----

    pub fn get_home(&self, params: Option<String>, include_videos: bool) -> Result<HomePageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let api = self.api.clone();
        let page = self
            .rt
            .block_on(async move {
                let _ = api.visitor_data(false).await;
                match ytm::home(&api, params.as_deref(), auth, include_videos).await {
                    Ok(p) => Ok(p),
                    Err(_) => {
                        tokio::time::sleep(Duration::from_millis(350)).await;
                        ytm::home(&api, params.as_deref(), auth, include_videos).await
                    }
                }
            })
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(HomePageDto {
            chips: page.chips.into_iter().map(chip_to_dto).collect(),
            shelves: page.shelves.into_iter().map(shelf_to_dto).collect(),
            continuation: page.continuation,
        })
    }

    pub fn get_home_more(&self, continuation: String, include_videos: bool) -> Result<HomePageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let page = self
            .rt
            .block_on(ytm::home_more(&self.api, &continuation, auth, include_videos))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(HomePageDto {
            chips: Vec::new(),
            shelves: page.shelves.into_iter().map(shelf_to_dto).collect(),
            continuation: page.continuation,
        })
    }

    pub fn get_explore(&self, country: Option<String>) -> Result<ExplorePageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let api = self.api.clone();
        self.rt.block_on(async move {
            let _ = api.visitor_data(false).await;
            let (new_albums, charts, moods) = tokio::join!(
                ytm::new_albums(&api, auth),
                ytm::charts(&api, country.as_deref()),
                ytm::moods(&api, auth),
            );
            if new_albums.is_err() && charts.is_err() && moods.is_err() {
                let err = charts
                    .err()
                    .or_else(|| new_albums.err())
                    .map(|e| format!("{e:#}"))
                    .unwrap_or_else(|| "Failed to load Explore".to_owned());
                return Err(NekoplayError::NetworkError { detail: err });
            }
            let (chart_playlists, top_songs, countries) = match charts {
                Ok(c) => (
                    c.playlists.iter().map(card_to_dto).collect(),
                    c.top.iter().map(|t| track_to_dto(t, None)).collect(),
                    c.countries
                        .into_iter()
                        .map(|(code, selected)| CountryOptionDto { code, selected })
                        .collect(),
                ),
                Err(_) => (Vec::new(), Vec::new(), Vec::new()),
            };
            let mood_groups = moods
                .unwrap_or_default()
                .into_iter()
                .map(|g| MoodGroupDto {
                    title: g.title,
                    moods: g
                        .moods
                        .into_iter()
                        .map(|m| MoodDto {
                            title: m.title,
                            params: m.params,
                            color_argb: m.color,
                        })
                        .collect(),
                })
                .collect();

            Ok(ExplorePageDto {
                new_albums: new_albums.unwrap_or_default().iter().map(card_to_dto).collect(),
                chart_playlists,
                top_songs,
                countries,
                mood_groups,
            })
        })
    }

    pub fn get_mood_category(&self, params: String) -> Result<MoodPageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let page = self
            .rt
            .block_on(ytm::mood(&self.api, &params, auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(MoodPageDto {
            title: page.title,
            params: page.params,
            shelves: page.shelves.into_iter().map(shelf_to_dto).collect(),
        })
    }

    pub fn get_listen_again(&self, params: Option<String>) -> Result<ListenAgainPageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let page = self
            .rt
            .block_on(ytm::listen_again(&self.api, params.as_deref(), auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(ListenAgainPageDto {
            cards: page.cards.iter().map(card_to_dto).collect(),
            continuation: page.continuation,
        })
    }

    // ---- Resilient Search & Link Resolution ----

    pub fn search(&self, query: String) -> Result<SearchResultsDto, NekoplayError> {
        let q = query.trim().to_owned();
        if q.is_empty() {
            return Ok(SearchResultsDto {
                query: q,
                top_result: None,
                songs: Vec::new(),
                videos: Vec::new(),
                albums: Vec::new(),
                artists: Vec::new(),
                playlists: Vec::new(),
                songs_continuation: None,
            });
        }
        let auth = self.api.account().is_some();
        let api = self.api.clone();

        self.rt.block_on(async move {
            // Ensure visitorData & client version are ready BEFORE spawning parallel calls
            // so cold-start searches don't stampede or stall.
            let _ = api.visitor_data(false).await;

            // Phase 1: primary results (lead + songs) with automatic retry, spelling correction,
            // and anonymous fallback so normal search NEVER drops songs on typos or auth hiccups.
            let (mut lead, mut songs_page) = tokio::join!(
                ytm::search_lead(&api, &q, auth),
                ytm::search_songs_page(&api, &q, auth),
            );
            if lead.is_err() {
                lead = ytm::search_lead(&api, &q, false).await;
            }
            if songs_page.is_err() || songs_page.as_ref().is_ok_and(|p| p.tracks.is_empty()) {
                tokio::time::sleep(Duration::from_millis(200)).await;
                let retry_auth = if auth { false } else { auth };
                let retry = ytm::search_songs_page(&api, &q, retry_auth).await;
                if retry.as_ref().is_ok_and(|p| !p.tracks.is_empty()) || songs_page.is_err() {
                    songs_page = retry;
                }
            }

            // If YouTube Music detected a spelling correction ("sunflowe by postmalone" -> "sunflower by post malone"),
            // ALWAYS re-query with YouTube's corrected phrasing so typos never return wrong/irrelevant songs!
            let spelling_corrected: Option<String> = lead
                .as_ref()
                .ok()
                .and_then(|l| match &l.spelling {
                    Some(ytm::Spelling::ShowingFor(s)) | Some(ytm::Spelling::DidYouMean(s)) => {
                        let t = s.trim();
                        if !t.is_empty() && !t.eq_ignore_ascii_case(&q) {
                            Some(t.to_owned())
                        } else {
                            None
                        }
                    }
                    None => None,
                });

            let stripped_by: Option<String> = if spelling_corrected.is_none() && q.to_ascii_lowercase().contains(" by ") {
                let s = q
                    .split_whitespace()
                    .filter(|w| !w.eq_ignore_ascii_case("by"))
                    .collect::<Vec<_>>()
                    .join(" ");
                if s.len() >= 3 && !s.eq_ignore_ascii_case(&q) { Some(s) } else { None }
            } else {
                None
            };

            let effective_q = if let Some(ref cq) = spelling_corrected {
                let (corr_lead, corr_songs) = tokio::join!(
                    ytm::search_lead(&api, cq, auth),
                    ytm::search_songs_page(&api, cq, auth),
                );
                if let Ok(cp) = corr_songs {
                    if !cp.tracks.is_empty() {
                        songs_page = Ok(cp);
                    }
                }
                if let Ok(cl) = corr_lead {
                    if cl.top.is_some() {
                        lead = Ok(cl);
                    }
                }
                cq.clone()
            } else if let Some(ref sq) = stripped_by {
                let (corr_lead, corr_songs) = tokio::join!(
                    ytm::search_lead(&api, sq, auth),
                    ytm::search_songs_page(&api, sq, auth),
                );
                if let Ok(cp) = corr_songs {
                    if !cp.tracks.is_empty() {
                        songs_page = Ok(cp);
                    }
                }
                if let Ok(cl) = corr_lead {
                    if cl.top.is_some() {
                        lead = Ok(cl);
                    }
                }
                sq.clone()
            } else {
                q.clone()
            };

            // Phase 2: secondary shelves (videos, albums, artists, playlists).
            let (videos_page, albums, artists, playlists) = tokio::join!(
                ytm::search_videos_page(&api, &effective_q, auth),
                ytm::search_cards(&api, &effective_q, Filter::Albums, auth),
                ytm::search_cards(&api, &effective_q, Filter::Artists, auth),
                ytm::search_cards(&api, &effective_q, Filter::Playlists, auth),
            );

            if lead.is_err() && songs_page.is_err() && albums.is_err() && artists.is_err() && playlists.is_err() {
                let err = songs_page
                    .err()
                    .or_else(|| lead.err())
                    .map(|e| format!("{e:#}"))
                    .unwrap_or_else(|| "Search failed — check your internet connection".to_owned());
                return Err(NekoplayError::NetworkError { detail: err });
            }

            let lead = lead.ok();
            let (mut songs, songs_continuation): (Vec<TrackDto>, Option<String>) = match songs_page {
                Ok(p) => (p.tracks.iter().map(|t| track_to_dto(t, None)).collect(), p.continuation),
                Err(_) => (Vec::new(), None),
            };
            // Ensure a song Top Result is never lost if filtered songs shelf came back empty.
            if songs.is_empty() {
                if let Some(Target::Song(t)) = lead.as_ref().and_then(|l| l.top.as_ref()).map(|c| &c.target) {
                    songs.push(track_to_dto(t, None));
                }
            }
            let videos = match videos_page {
                Ok(p) => p.tracks.iter().map(|t| track_to_dto(t, None)).collect(),
                Err(_) => Vec::new(),
            };

            let albums_out: Vec<CardDto> = {
                let direct: Vec<CardDto> = albums.unwrap_or_default().iter().map(card_to_dto).collect();
                if direct.is_empty() {
                    lead.as_ref().map(|l| l.albums.iter().map(card_to_dto).collect()).unwrap_or_default()
                } else {
                    direct
                }
            };
            let artists_out: Vec<CardDto> = {
                let direct: Vec<CardDto> = artists.unwrap_or_default().iter().map(card_to_dto).collect();
                if direct.is_empty() {
                    lead.as_ref().map(|l| l.artists.iter().map(card_to_dto).collect()).unwrap_or_default()
                } else {
                    direct
                }
            };
            let playlists_out: Vec<CardDto> = {
                let direct: Vec<CardDto> = playlists.unwrap_or_default().iter().map(card_to_dto).collect();
                if direct.is_empty() {
                    lead.as_ref().map(|l| l.playlists.iter().map(card_to_dto).collect()).unwrap_or_default()
                } else {
                    direct
                }
            };

            Ok(SearchResultsDto {
                query: q,
                top_result: lead.and_then(|l| l.top).as_ref().map(card_to_dto),
                songs,
                videos,
                albums: albums_out,
                artists: artists_out,
                playlists: playlists_out,
                songs_continuation,
            })
        })
    }

    pub fn search_more(&self, continuation: String) -> Result<SearchMoreDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let page = self
            .rt
            .block_on(ytm::search_more(&self.api, &continuation, auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(SearchMoreDto {
            tracks: page.tracks.iter().map(|t| track_to_dto(t, None)).collect(),
            continuation: page.continuation,
        })
    }

    pub fn get_search_suggestions(&self, input: String) -> Result<SearchSuggestionsDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let (suggestions, cards) = self
            .rt
            .block_on(ytm::suggestions(&self.api, &input, auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(SearchSuggestionsDto {
            queries: suggestions.into_iter().map(|s| s.text).collect(),
            cards: cards.iter().map(card_to_dto).collect(),
        })
    }

    /// Resolve a pasted YouTube / YouTube Music link into a direct song/album/artist/playlist target.
    pub fn resolve_link(&self, text: String) -> Result<Option<ResolvedLinkDto>, NekoplayError> {
        let Some(parsed) = link::parse(&text) else {
            return Ok(None);
        };
        let auth = self.api.account().is_some();
        let api = self.api.clone();
        self.rt.block_on(async move {
            match parsed {
                ParsedLink::Song { id, .. } => {
                    let track = ytm::song(&api, &id, auth)
                        .await
                        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
                    Ok(track.map(|t| ResolvedLinkDto::Song { track: track_to_dto(&t, None) }))
                }
                ParsedLink::Page(Target::Album(id)) => Ok(Some(ResolvedLinkDto::Album { id })),
                ParsedLink::Page(Target::Playlist(id)) => Ok(Some(ResolvedLinkDto::Playlist { id })),
                ParsedLink::Page(Target::Artist(id)) => Ok(Some(ResolvedLinkDto::Artist { id })),
                ParsedLink::Page(Target::Song(t)) => Ok(Some(ResolvedLinkDto::Song { track: track_to_dto(&t, None) })),
                ParsedLink::Resolve(url) => {
                    let resolved = ytm::resolve(&api, &url)
                        .await
                        .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
                    Ok(resolved.map(|target| match target {
                        Target::Album(id) => ResolvedLinkDto::Album { id },
                        Target::Playlist(id) => ResolvedLinkDto::Playlist { id },
                        Target::Artist(id) => ResolvedLinkDto::Artist { id },
                        Target::Song(t) => ResolvedLinkDto::Song { track: track_to_dto(&t, None) },
                    }))
                }
                _ => Ok(None),
            }
        })
    }

    pub fn get_album(&self, album_id: String) -> Result<CollectionDto, NekoplayError> {
        let col = self
            .rt
            .block_on(ytm::album(&self.api, &album_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(collection_to_dto(col))
    }

    pub fn get_playlist(&self, playlist_id: String, limit: Option<u32>) -> Result<CollectionDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let col = self
            .rt
            .block_on(ytm::playlist(&self.api, &playlist_id, auth, limit.map(|l| l as usize)))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(collection_to_dto(col))
    }

    pub fn get_artist(&self, artist_id: String) -> Result<ArtistPageDto, NekoplayError> {
        let auth = self.api.account().is_some();
        let page = self
            .rt
            .block_on(ytm::artist(&self.api, &artist_id, auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(artist_to_dto(page))
    }

    pub fn get_radio(&self, video_id: String, mix_id: Option<String>, limit: u32) -> Result<Vec<TrackDto>, NekoplayError> {
        let auth = self.api.account().is_some();
        let tracks = self
            .rt
            .block_on(ytm::radio(&self.api, &video_id, mix_id.as_deref(), auth, limit.clamp(5, 100) as usize))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(tracks.iter().map(|t| track_to_dto(t, None)).collect())
    }

    pub fn get_related(&self, video_id: String) -> Result<Vec<ShelfDto>, NekoplayError> {
        let auth = self.api.account().is_some();
        let shelves = self
            .rt
            .block_on(ytm::related(&self.api, &video_id, auth))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(shelves.into_iter().map(shelf_to_dto).collect())
    }

    pub fn get_song_credits(&self, video_id: String) -> Result<Vec<CreditDto>, NekoplayError> {
        let credits = self
            .rt
            .block_on(ytm::credits(&self.api, &video_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(credits
            .into_iter()
            .map(|c| CreditDto {
                role: c.role,
                names: c.names,
            })
            .collect())
    }

    pub fn get_sponsorblock_segments(&self, video_id: String) -> Result<Vec<SkipSegmentDto>, NekoplayError> {
        let http = proxy::http();
        let segs = self
            .rt
            .block_on(sponsorblock::segments(&http, &video_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(segs
            .into_iter()
            .map(|s| SkipSegmentDto {
                start_secs: s.start,
                end_secs: s.end,
                video_duration_secs: s.video_duration,
            })
            .collect())
    }

    pub fn get_lyrics(
        &self,
        video_id: String,
        title: String,
        artist: String,
        album: Option<String>,
        duration_secs: Option<u32>,
    ) -> Result<LyricsSetDto, NekoplayError> {
        let api = self.api.clone();
        let lyrics_client = self.lyrics.clone();
        let vid = video_id.clone();

        let set = self
            .rt
            .block_on(async move {
                let query = lyrics::Query {
                    video_id: &vid,
                    song: &title,
                    artist: &artist,
                    album: album.as_deref(),
                    duration: duration_secs,
                    bare_song: &title,
                    main_artist: &artist,
                };
                lyrics_client.fetch(&query, ytm::lyrics(&api, &vid)).await
            })
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;

        Ok(lyrics_set_to_dto(video_id, set))
    }

    pub fn search_lyrics_manual(
        &self,
        video_id: String,
        title: String,
        artist: String,
        album: Option<String>,
        duration_secs: Option<u32>,
    ) -> Result<LyricsSetDto, NekoplayError> {
        let lyrics_client = self.lyrics.clone();
        let vid = video_id.clone();
        let set = self
            .rt
            .block_on(async move {
                lyrics_client
                    .search_manual(&vid, &title, &artist, album.as_deref(), duration_secs)
                    .await
            })
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(lyrics_set_to_dto(video_id, set))
    }

    // ---- Stream Resolution & Playback Reporting ----

    pub fn resolve_stream(
        &self,
        video_id: String,
        prefer_opus: bool,
        fallback_tier: u32,
    ) -> Result<StreamInfoDto, NekoplayError> {
        self.rt.block_on(playback::resolve_audio_stream(
            &self.api,
            &self.solver,
            &video_id,
            prefer_opus,
            fallback_tier,
        ))
    }

    /// Resolve a playable stream with optional Monochrome secondary lossless FLAC source
    /// (`LOSSLESS` 16-bit / `HI_RES_LOSSLESS` 24-bit DASH or direct FLAC) and seamless
    /// YouTube Music fallback whenever a track isn't available on Monochrome.
    #[allow(clippy::too_many_arguments)]
    pub fn resolve_stream_with_flac(
        &self,
        video_id: String,
        title: String,
        artist: String,
        duration_secs: Option<u32>,
        prefer_opus: bool,
        prefer_flac: bool,
        hi_res_flac: bool,
        monochrome_instance_url: Option<String>,
        fallback_tier: u32,
    ) -> Result<StreamInfoDto, NekoplayError> {
        let api = self.api.clone();
        let solver = self.solver.clone();
        let data_dir = self.data_dir.clone();
        self.rt.block_on(async move {
            let http = proxy::http();

            // Direct Monochrome track selected from Search -> FLAC tab (`mono:<id>`)
            // Direct zero-auth Open Archive Lossless FLAC track (`arch:<identifier>|<filename>`)
            if let Some(arch_id) = video_id.strip_prefix("arch:") {
                if prefer_flac && fallback_tier == 0 {
                    if let Some(stream) = monochrome::resolve_archive_flac_id(
                        &http,
                        arch_id,
                        &video_id,
                        duration_secs,
                    )
                    .await
                    {
                        return Ok(stream);
                    }
                }
                let q = format!("{} {}", monochrome::clean_youtube_title(&title), artist).trim().to_owned();
                let auth = api.account().is_some();
                if let Ok(page) = ytm::search_songs_page(&api, &q, auth).await {
                    if let Some(first_yt) = page.tracks.first() {
                        return playback::resolve_audio_stream(
                            &api,
                            &solver,
                            &first_yt.id,
                            prefer_opus,
                            fallback_tier.saturating_sub(1),
                        )
                        .await;
                    }
                }
                if let Some(stream) = monochrome::resolve_archive_flac_id(
                    &http,
                    arch_id,
                    &video_id,
                    duration_secs,
                )
                .await
                {
                    return Ok(stream);
                }
                return Err(NekoplayError::PlaybackError {
                    detail: format!("Could not resolve Open FLAC stream for {title}"),
                });
            }

            // Respects `prefer_flac` so the user can freely switch a Monochrome track to Opus/AAC mid-song!
            if let Some(mono_id) = video_id.strip_prefix("mono:") {
                if prefer_flac && fallback_tier == 0 {
                    if let Some(stream) = monochrome::resolve_monochrome_track_id(
                        &http,
                        mono_id,
                        &video_id,
                        duration_secs,
                        hi_res_flac,
                        monochrome_instance_url.as_deref(),
                        &data_dir,
                    )
                    .await
                    {
                        return Ok(stream);
                    }
                    // Zero-auth real FLAC fallback before dropping to lossy YouTube Music
                    if let Some(stream) = monochrome::resolve_archive_flac_for_song(
                        &http,
                        &video_id,
                        &title,
                        &artist,
                        duration_secs,
                    )
                    .await
                    {
                        return Ok(stream);
                    }
                }
                // Fallback (or explicit user switch to Opus/AAC): resolve matching YouTube Music stream
                let q = format!("{} {}", monochrome::clean_youtube_title(&title), artist).trim().to_owned();
                let auth = api.account().is_some();
                if let Ok(page) = ytm::search_songs_page(&api, &q, auth).await {
                    if let Some(first_yt) = page.tracks.first() {
                        return playback::resolve_audio_stream(
                            &api,
                            &solver,
                            &first_yt.id,
                            prefer_opus,
                            fallback_tier.saturating_sub(1),
                        )
                        .await;
                    }
                }
                // If user asked for Opus/AAC on a track YouTube didn't match, still play available FLAC
                if !prefer_flac {
                    if let Some(stream) = monochrome::resolve_monochrome_track_id(
                        &http,
                        mono_id,
                        &video_id,
                        duration_secs,
                        hi_res_flac,
                        monochrome_instance_url.as_deref(),
                        &data_dir,
                    )
                    .await
                    {
                        return Ok(stream);
                    }
                }
                return Err(NekoplayError::PlaybackError {
                    detail: format!("Could not resolve FLAC or fallback stream for {title}"),
                });
            }

            // Standard YouTube Music track with Lossless FLAC enabled (Tier 0 fast try: Monochrome -> Open Archive FLAC)
            if prefer_flac && fallback_tier == 0 && !title.trim().is_empty() {
                if let Some(stream) = monochrome::resolve_flac_for_song(
                    &http,
                    &video_id,
                    &title,
                    &artist,
                    duration_secs,
                    hi_res_flac,
                    monochrome_instance_url.as_deref(),
                    &data_dir,
                )
                .await
                {
                    return Ok(stream);
                }
                if let Some(stream) = monochrome::resolve_archive_flac_for_song(
                    &http,
                    &video_id,
                    &title,
                    &artist,
                    duration_secs,
                )
                .await
                {
                    return Ok(stream);
                }
            }

            playback::resolve_audio_stream(&api, &solver, &video_id, prefer_opus, fallback_tier).await
        })
    }

    /// Search Monochrome (`monochrome.st`) lossless FLAC mirrors directly.
    pub fn search_monochrome_tracks(
        &self,
        query: String,
        custom_instance_url: Option<String>,
    ) -> Result<Vec<TrackDto>, NekoplayError> {
        self.rt
            .block_on(monochrome::search_monochrome_tracks(&query, custom_instance_url.as_deref()))
    }

    /// Test connectivity and latency against Monochrome HiFi FLAC instances.
    pub fn test_monochrome_source(&self, custom_instance_url: Option<String>) -> MonochromeStatusDto {
        self.rt
            .block_on(monochrome::test_monochrome_source(custom_instance_url.as_deref()))
    }

    // ---- Multi-Service Accounts & Playlist Import (Spotify, Deezer, Apple Music, Amazon Music) ----

    pub fn spotify_get_account(&self, sp_dc: String) -> Result<ExternalAccountDto, NekoplayError> {
        self.rt
            .block_on(external::spotify_get_account(&sp_dc, &self.data_dir))
    }

    pub fn spotify_get_playlist(
        &self,
        sp_dc: Option<String>,
        playlist_id_or_url: String,
        is_liked: bool,
    ) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
        self.rt.block_on(external::spotify_get_playlist(
            sp_dc.as_deref(),
            &playlist_id_or_url,
            is_liked,
            &self.data_dir,
        ))
    }

    pub fn deezer_get_user_playlists(&self, user_id_or_url: String) -> Result<ExternalAccountDto, NekoplayError> {
        self.rt
            .block_on(external::deezer_get_user_playlists(&user_id_or_url))
    }

    pub fn deezer_get_playlist(&self, playlist_id_or_url: String) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
        self.rt
            .block_on(external::deezer_get_playlist(&playlist_id_or_url))
    }

    pub fn fetch_public_playlist_url(
        &self,
        url: String,
        sp_dc: Option<String>,
    ) -> Result<ExternalPlaylistDetailDto, NekoplayError> {
        self.rt.block_on(external::fetch_public_playlist_url(
            &url,
            sp_dc.as_deref(),
            &self.data_dir,
        ))
    }

    pub fn match_external_tracks(&self, tracks: Vec<ExternalTrackDto>) -> Result<Vec<TrackDto>, NekoplayError> {
        let api = self.api.clone();
        self.rt
            .block_on(async move { external::match_external_tracks(&api, tracks).await })
    }

    pub fn report_play(&self, video_id: String) -> Result<(), NekoplayError> {
        if self.api.account().is_none() {
            return Ok(());
        }
        self.rt
            .block_on(ytm::report_play(&self.api, &video_id, None))
            .map(|_| ())
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    /// Submit a Now Playing or completed Listen scrobble to ListenBrainz (or compatible server).
    pub fn submit_listenbrainz(
        &self,
        token: String,
        server_url: Option<String>,
        artist: String,
        track: String,
        album: Option<String>,
        duration_secs: Option<u32>,
        now_playing: bool,
    ) -> Result<(), NekoplayError> {
        let token = token.trim().to_owned();
        if token.is_empty() {
            return Err(NekoplayError::AuthError {
                detail: "ListenBrainz token is empty".to_owned(),
            });
        }
        let base = server_url
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("https://api.listenbrainz.org/1")
            .trim_end_matches('/');
        let url = format!("{base}/submit-listens");

        let mut additional = serde_json::Map::new();
        additional.insert("media_player".to_owned(), json!("Nekoplay"));
        additional.insert("submission_client".to_owned(), json!("Nekoplay Android"));
        if let Some(d) = duration_secs.filter(|&d| d > 0) {
            additional.insert("duration_ms".to_owned(), json!(u64::from(d) * 1000));
        }
        let mut meta = serde_json::Map::new();
        meta.insert("artist_name".to_owned(), json!(artist));
        meta.insert("track_name".to_owned(), json!(track));
        if let Some(alb) = album.filter(|a| !a.trim().is_empty()) {
            meta.insert("release_name".to_owned(), json!(alb));
        }
        meta.insert("additional_info".to_owned(), serde_json::Value::Object(additional));

        let payload = if now_playing {
            json!({
                "listen_type": "playing_now",
                "payload": [{ "track_metadata": meta }]
            })
        } else {
            json!({
                "listen_type": "single",
                "payload": [{
                    "listened_at": crate::unix_secs() as i64,
                    "track_metadata": meta
                }]
            })
        };

        let http = proxy::http();
        self.rt
            .block_on(async move {
                http.post(url)
                    .header("Authorization", format!("Token {token}"))
                    .timeout(Duration::from_secs(12))
                    .json(&payload)
                    .send()
                    .await?
                    .error_for_status()?;
                anyhow::Ok(())
            })
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    // ---- Library & Mutations ----

    pub fn get_library(&self) -> Result<LibraryDto, NekoplayError> {
        if self.api.account().is_none() {
            return Err(NekoplayError::AuthError {
                detail: "Sign in to YouTube Music to access your library".to_owned(),
            });
        }
        let api = self.api.clone();
        self.rt.block_on(async move {
            let (playlists, albums, artists) = tokio::join!(
                ytm::saved_playlists(&api),
                ytm::saved_albums(&api),
                ytm::subscribed_artists(&api),
            );
            Ok(LibraryDto {
                playlists: playlists.unwrap_or_default().iter().map(card_to_dto).collect(),
                albums: albums.unwrap_or_default().iter().map(card_to_dto).collect(),
                artists: artists.unwrap_or_default().iter().map(card_to_dto).collect(),
                liked_songs_playlist_id: "LM".to_owned(),
            })
        })
    }

    pub fn get_liked_songs(&self, limit: Option<u32>) -> Result<CollectionDto, NekoplayError> {
        if self.api.account().is_none() {
            return Err(NekoplayError::AuthError {
                detail: "Sign in to YouTube Music to access Liked Songs".to_owned(),
            });
        }
        self.get_playlist("LM".to_owned(), limit)
    }

    pub fn get_history(&self) -> Result<Vec<TrackDto>, NekoplayError> {
        if self.api.account().is_none() {
            return Err(NekoplayError::AuthError {
                detail: "Sign in to YouTube Music to access listening history".to_owned(),
            });
        }
        let tracks = self
            .rt
            .block_on(ytm::history(&self.api))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(tracks.iter().map(|t| track_to_dto(t, None)).collect())
    }

    pub fn get_uploads(&self) -> Result<Vec<TrackDto>, NekoplayError> {
        if self.api.account().is_none() {
            return Err(NekoplayError::AuthError {
                detail: "Sign in to YouTube Music to access Uploads".to_owned(),
            });
        }
        let tracks = self
            .rt
            .block_on(ytm::uploads(&self.api))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(tracks.iter().map(|t| track_to_dto(t, None)).collect())
    }

    pub fn get_song_rating(&self, video_id: String) -> Result<String, NekoplayError> {
        if self.api.account().is_none() {
            return Ok("none".to_owned());
        }
        let rating = self
            .rt
            .block_on(ytm::song_rating(&self.api, &video_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })?;
        Ok(match rating {
            Some(SongRating::Like) => "like",
            Some(SongRating::Dislike) => "dislike",
            _ => "none",
        }
        .to_owned())
    }

    pub fn set_like(&self, video_id: String, like: bool) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::set_like(&self.api, &video_id, like))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn dislike(&self, video_id: String) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::dislike(&self.api, &video_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn set_subscribed(&self, channel_id: String, subscribed: bool) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::set_subscribed(&self.api, &channel_id, subscribed))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn save_collection(&self, playlist_id: String, save: bool) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::save_collection(&self.api, &playlist_id, save))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn create_playlist(&self, title: String, video_ids: Vec<String>) -> Result<String, NekoplayError> {
        self.rt
            .block_on(ytm::create_playlist_with(&self.api, &title, &video_ids))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn add_to_playlist(&self, playlist_id: String, video_ids: Vec<String>) -> Result<bool, NekoplayError> {
        self.rt
            .block_on(ytm::add_videos(&self.api, &playlist_id, &video_ids, ytm::Duplicates::Skip))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn remove_from_playlist(
        &self,
        playlist_id: String,
        video_id: String,
        set_video_id: String,
    ) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::remove_videos(&self.api, &playlist_id, &[(video_id, set_video_id)]))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    pub fn delete_playlist(&self, playlist_id: String) -> Result<(), NekoplayError> {
        self.rt
            .block_on(ytm::delete_playlist(&self.api, &playlist_id))
            .map_err(|e| NekoplayError::NetworkError { detail: format!("{e:#}") })
    }

    // ---- Account & Settings ----

    pub fn is_signed_in(&self) -> bool {
        self.api.account().is_some()
    }

    pub fn sign_in_with_cookie(&self, cookie: String) -> Result<AccountInfoDto, NekoplayError> {
        self.rt.block_on(auth::sign_in_with_cookie(&self.api, &cookie))
    }

    pub fn restore_session_json(&self, session_json: String) -> Result<AccountInfoDto, NekoplayError> {
        self.rt.block_on(auth::restore_session_json(&self.api, &session_json))
    }

    pub fn export_session_json(&self) -> Option<String> {
        auth::export_session_json(&self.api)
    }

    pub fn get_account_info(&self) -> Result<AccountInfoDto, NekoplayError> {
        self.rt.block_on(auth::fetch_account_info(&self.api))
    }

    pub fn get_channels(&self) -> Result<Vec<ChannelDto>, NekoplayError> {
        self.rt.block_on(auth::list_channels(&self.api))
    }

    pub fn switch_channel(&self, page_id: Option<String>) -> Result<Option<String>, NekoplayError> {
        auth::switch_channel(&self.api, page_id)
    }

    pub fn sign_out(&self) {
        self.api.sign_out();
    }

    pub fn set_locale(&self, hl: String, gl: String) {
        self.api.set_locale(Locale::from_codes(Some(&hl), Some(&gl)));
    }

    pub fn set_restricted_mode(&self, enabled: bool) {
        self.api.set_restricted(enabled);
    }

    pub fn set_show_podcasts(&self, enabled: bool) {
        ytm::set_podcasts(enabled);
    }

    pub fn clear_cache(&self) -> u64 {
        crate::cache::clear(&self.data_dir, true)
    }
}

#[cfg(test)]
mod tests {
    use crate::android::playback::{NekoplayDsp, get_eq_bands_hz, get_eq_presets};

    #[test]
    fn dsp_chain_processes_stereo_pcm_without_nan_or_clipping() {
        let dsp = NekoplayDsp::new(48_000, 2);
        dsp.configure_eq(true, vec![4.0, 3.0, 2.0, 0.0, 0.0, 0.0, 1.0, 2.0, 3.0, 4.0], true);
        dsp.configure_stereo("medium".to_owned(), false, 0);
        dsp.configure_reverb(25, "room".to_owned());
        dsp.configure_limiter(true);

        let mut input = Vec::with_capacity(512 * 2 * 4);
        for i in 0..512 {
            let s = (2.0 * std::f32::consts::PI * 440.0 * i as f32 / 48_000.0).sin() * 0.8;
            input.extend_from_slice(&s.to_le_bytes());
            input.extend_from_slice(&s.to_le_bytes());
        }

        let output = dsp.process_pcm_f32_le(input.clone());
        assert_eq!(output.len(), input.len());
        let mut max_abs = 0.0f32;
        for chunk in output.chunks_exact(4) {
            let v = f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
            assert!(v.is_finite(), "DSP produced non-finite sample");
            assert!(v.abs() <= 1.0, "DSP exceeded full scale: {v}");
            max_abs = max_abs.max(v.abs());
        }
        assert!(max_abs > 0.01, "DSP unexpectedly silenced output");
    }

    #[test]
    fn eq_presets_and_bands_match_upstream() {
        assert_eq!(get_eq_bands_hz().len(), 10);
        let presets = get_eq_presets();
        assert_eq!(presets.len(), 10);
        assert_eq!(presets[0].name, "Flat");
        assert_eq!(presets[0].gains_db, vec![0.0; 10]);
    }
}
