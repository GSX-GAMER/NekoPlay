//! Android stream resolution & Rust audio DSP bridge for Nekoplay (v3.0).
//!
//! Multi-tier self-healing stream resolution:
//! - Tier 0 (fast path): Signed-in Premium `web_music` -> `visionOS` direct Opus/AAC
//!   -> `visionOS` HLS -> `iOS Producer` -> `TV` signed-in.
//! - Tier 1 (auto-recovery on HTTP 403 / 1 MiB progressive cutoff / Source Error):
//!   Skips progressive `visionOS` and resolves `visionOS` HLS (itag 234 AAC manifest,
//!   immune to progressive range cutoffs!) -> `iOS Producer` -> `TV` signed-in.
//! - Tier 2 (deep recovery): Forces fresh `visitor_data(true)` and tries `iOS Producer`
//!   -> `TV` signed-in -> `visionOS` HLS -> `visionOS` direct.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};

use crate::audio_dsp::eq::{self, Eq, EqParams, Gains};
use crate::audio_dsp::limiter::Limiter;
use crate::audio_dsp::reverb::{Reverb, ReverbParams, RoomSize};
use crate::audio_dsp::stereo::{Crossfeed, Settings as StereoSettings, Stereo, StereoParams};
use crate::innertube::{self, Want};
use crate::jsc::{Script, Solver};
use crate::proxy;
use crate::tv;
use crate::webmusic;
use crate::ytmapi::Api;

use super::bridge::NekoplayError;

/// Resolved playable audio stream passed to Android Media3 ExoPlayer.
#[derive(Clone, Debug, uniffi::Record)]
pub struct StreamInfoDto {
    pub video_id: String,
    pub url: String,
    pub is_hls: bool,
    pub is_dash: bool,
    pub is_flac: bool,
    pub bit_depth: Option<u32>,
    pub sample_rate_hz: Option<u32>,
    pub user_agent: String,
    pub origin: Option<String>,
    pub mime_type: String,
    pub duration_ms: u64,
    pub content_length: u64,
    pub loudness_db: Option<f32>,
    pub is_opus: bool,
    pub itag: u32,
    pub bitrate_bps: Option<u64>,
    pub source_client: String,
}

/// One of Aeri's built-in 10-band graphic EQ presets.
#[derive(Clone, Debug, uniffi::Record)]
pub struct EqPresetDto {
    pub name: String,
    pub gains_db: Vec<f32>,
}

async fn try_web_music_premium(
    api: &Api,
    http: &reqwest::Client,
    solver: &Solver,
    video_id: &str,
    want: Want,
) -> Option<StreamInfoDto> {
    let session = api.account()?;
    let is_premium = session.premium(http).await.ok().flatten().is_some();
    if !is_premium {
        return None;
    }
    match session.audio_stream(http, solver, video_id, want).await {
        Ok(webmusic::Audio::YouTube(stream)) => Some(StreamInfoDto {
            video_id: video_id.to_owned(),
            url: stream.url,
            is_hls: false,
            is_dash: false,
            is_flac: false,
            bit_depth: None,
            sample_rate_hz: None,
            user_agent: webmusic::UA.to_owned(),
            origin: Some("https://music.youtube.com".to_owned()),
            mime_type: if stream.opus { "audio/webm".to_owned() } else { "audio/mp4".to_owned() },
            duration_ms: stream.duration_ms,
            content_length: stream.size,
            loudness_db: stream.loudness_db,
            is_opus: stream.opus,
            itag: stream.itag,
            bitrate_bps: stream.bitrate,
            source_client: "web_music_premium".to_owned(),
        }),
        Ok(webmusic::Audio::Feed(feed)) => Some(StreamInfoDto {
            video_id: video_id.to_owned(),
            url: feed.url,
            is_hls: false,
            is_dash: false,
            is_flac: false,
            bit_depth: None,
            sample_rate_hz: None,
            user_agent: webmusic::UA.to_owned(),
            origin: None,
            mime_type: "audio/mpeg".to_owned(),
            duration_ms: feed.duration_ms,
            content_length: 0,
            loudness_db: None,
            is_opus: false,
            itag: 0,
            bitrate_bps: None,
            source_client: "rss_feed".to_owned(),
        }),
        Err(e) => {
            log::warn!("web_music premium resolve failed for {video_id}: {e:#}");
            None
        }
    }
}

async fn try_visionos_direct(
    http: &reqwest::Client,
    video_id: &str,
    visitor: &str,
    want: Want,
) -> Result<StreamInfoDto, anyhow::Error> {
    let stream = innertube::audio_stream(http, video_id, visitor, want).await?;
    Ok(StreamInfoDto {
        video_id: video_id.to_owned(),
        url: stream.url,
        is_hls: false,
        is_dash: false,
        is_flac: false,
        bit_depth: None,
        sample_rate_hz: None,
        user_agent: innertube::UA.to_owned(),
        origin: None,
        mime_type: if stream.opus { "audio/webm".to_owned() } else { "audio/mp4".to_owned() },
        duration_ms: stream.duration_ms,
        content_length: stream.size,
        loudness_db: stream.loudness_db,
        is_opus: stream.opus,
        itag: stream.itag,
        bitrate_bps: stream.bitrate,
        source_client: "visionos".to_owned(),
    })
}

async fn try_visionos_hls(
    http: &reqwest::Client,
    video_id: &str,
    visitor: &str,
) -> Option<StreamInfoDto> {
    let (hls_url, duration_ms, loudness_db) = innertube::hls_audio_manifest(http, video_id, visitor).await.ok()?;
    Some(StreamInfoDto {
        video_id: video_id.to_owned(),
        url: hls_url,
        is_hls: true,
        is_dash: false,
        is_flac: false,
        bit_depth: None,
        sample_rate_hz: None,
        user_agent: innertube::UA.to_owned(),
        origin: None,
        mime_type: "application/x-mpegURL".to_owned(),
        duration_ms,
        content_length: 0,
        loudness_db,
        is_opus: false,
        itag: 234,
        bitrate_bps: Some(128_000),
        source_client: "visionos_hls".to_owned(),
    })
}

async fn try_ios_producer(
    http: &reqwest::Client,
    video_id: &str,
    visitor: &str,
) -> Option<StreamInfoDto> {
    let stream = innertube::ios_producer_audio_stream(http, video_id, visitor).await.ok()?;
    Some(StreamInfoDto {
        video_id: video_id.to_owned(),
        url: stream.url,
        is_hls: false,
        is_dash: false,
        is_flac: false,
        bit_depth: None,
        sample_rate_hz: None,
        user_agent: innertube::IOS_PRODUCER_UA.to_owned(),
        origin: None,
        mime_type: "audio/mp4".to_owned(),
        duration_ms: stream.duration_ms,
        content_length: stream.size,
        loudness_db: stream.loudness_db,
        is_opus: false,
        itag: stream.itag,
        bitrate_bps: stream.bitrate,
        source_client: "ios_producer".to_owned(),
    })
}

async fn try_tv_signed_in(
    api: &Api,
    http: &reqwest::Client,
    solver: &Solver,
    video_id: &str,
    visitor: &str,
    want: Want,
) -> Option<StreamInfoDto> {
    let session = api.account()?;
    let player = solver.player(http, Script::Tv).await.ok()?;
    let found = tv::audio_stream(http, &session, visitor, solver, &player, video_id, want).await.ok()?;
    Some(StreamInfoDto {
        video_id: video_id.to_owned(),
        url: found.stream.url,
        is_hls: false,
        is_dash: false,
        is_flac: false,
        bit_depth: None,
        sample_rate_hz: None,
        user_agent: webmusic::UA.to_owned(),
        origin: Some("https://www.youtube.com".to_owned()),
        mime_type: if found.stream.opus { "audio/webm".to_owned() } else { "audio/mp4".to_owned() },
        duration_ms: found.stream.duration_ms,
        content_length: found.stream.size,
        loudness_db: found.stream.loudness_db,
        is_opus: found.stream.opus,
        itag: found.stream.itag,
        bitrate_bps: found.stream.bitrate,
        source_client: "tv_signed_in".to_owned(),
    })
}

/// Resolve the best playable stream URL for `video_id` using tiered self-healing fallbacks.
pub(crate) async fn resolve_audio_stream(
    api: &Api,
    solver: &Solver,
    video_id: &str,
    prefer_opus: bool,
    fallback_tier: u32,
) -> Result<StreamInfoDto, NekoplayError> {
    let http = proxy::http();
    let want = if prefer_opus { Want::Play } else { Want::Aac };
    let fresh_visitor = fallback_tier >= 2;
    let visitor = api.visitor_data(fresh_visitor).await.unwrap_or_default();

    // Tier 1: Source-error recovery — bypass progressive visionOS (which can hit 1 MiB / 403 cutoff)
    // and jump directly to HLS manifest (itag 234) -> iOS Producer -> signed-in TV -> fresh visionOS.
    if fallback_tier == 1 {
        log::info!("Stream recovery tier 1 for {video_id}: prioritizing HLS / iOS Producer");
        if let Some(s) = try_visionos_hls(&http, video_id, &visitor).await {
            return Ok(s);
        }
        if let Some(s) = try_ios_producer(&http, video_id, &visitor).await {
            return Ok(s);
        }
        if let Some(s) = try_tv_signed_in(api, &http, solver, video_id, &visitor, want).await {
            return Ok(s);
        }
        let fresh = api.visitor_data(true).await.unwrap_or(visitor);
        if let Ok(s) = try_visionos_direct(&http, video_id, &fresh, Want::Aac).await {
            return Ok(s);
        }
        return Err(NekoplayError::PlaybackError {
            detail: format!("Fallback stream resolution failed for {video_id}"),
        });
    }

    // Tier 2+: Deep recovery with fresh visitorData, trying iOS Producer -> TV -> HLS -> direct AAC.
    if fallback_tier >= 2 {
        log::info!("Stream recovery tier {fallback_tier} for {video_id}: fresh visitor + alternate clients");
        if let Some(s) = try_ios_producer(&http, video_id, &visitor).await {
            return Ok(s);
        }
        if let Some(s) = try_tv_signed_in(api, &http, solver, video_id, &visitor, want).await {
            return Ok(s);
        }
        if let Some(s) = try_visionos_hls(&http, video_id, &visitor).await {
            return Ok(s);
        }
        return try_visionos_direct(&http, video_id, &visitor, Want::Aac).await.map_err(|e| {
            NekoplayError::PlaybackError {
                detail: format!("All stream clients failed for {video_id}: {e:#}"),
            }
        });
    }

    // Tier 0 (primary fast path):
    if let Some(s) = try_web_music_premium(api, &http, solver, video_id, want).await {
        return Ok(s);
    }

    match try_visionos_direct(&http, video_id, &visitor, want).await {
        Ok(s) => Ok(s),
        Err(vision_err) => {
            log::info!("visionOS direct failed for {video_id}: {vision_err:#}; trying fallbacks");
            if let Some(s) = try_visionos_hls(&http, video_id, &visitor).await {
                return Ok(s);
            }
            if let Some(s) = try_ios_producer(&http, video_id, &visitor).await {
                return Ok(s);
            }
            if let Some(s) = try_tv_signed_in(api, &http, solver, video_id, &visitor, want).await {
                return Ok(s);
            }
            Err(NekoplayError::PlaybackError {
                detail: format!("Unable to resolve audio stream for {video_id}: {vision_err:#}"),
            })
        }
    }
}

/// Real-time Rust audio DSP pipeline exposed to Android Media3 ExoPlayer's `AudioProcessor`.
struct DspState {
    channels: usize,
    eq: Eq,
    stereo: Stereo,
    reverb: Reverb,
    limiter: Limiter,
}

#[derive(uniffi::Object)]
pub struct NekoplayDsp {
    eq_params: Arc<EqParams>,
    stereo_params: Arc<StereoParams>,
    reverb_params: Arc<ReverbParams>,
    limiter_on: Arc<AtomicBool>,
    state: Mutex<DspState>,
}

#[uniffi::export]
impl NekoplayDsp {
    #[uniffi::constructor]
    pub fn new(sample_rate: u32, channels: u16) -> Arc<Self> {
        let rate = sample_rate.max(8_000);
        let ch = channels.max(1);
        let eq_params = Arc::new(EqParams::default());
        let stereo_params = Arc::new(StereoParams::default());
        let reverb_params = Arc::new(ReverbParams::default());
        let limiter_on = Arc::new(AtomicBool::new(true));

        let state = DspState {
            channels: ch as usize,
            eq: Eq::new(eq_params.clone(), rate, ch),
            stereo: Stereo::new(stereo_params.clone(), rate),
            reverb: Reverb::new(reverb_params.clone(), rate),
            limiter: Limiter::new(limiter_on.clone(), rate, ch),
        };

        Arc::new(Self {
            eq_params,
            stereo_params,
            reverb_params,
            limiter_on,
            state: Mutex::new(state),
        })
    }

    pub fn configure_eq(&self, enabled: bool, gains_db: Vec<f32>, no_clip: bool) {
        let mut gains: Gains = [0.0; 10];
        for (i, v) in gains_db.into_iter().take(10).enumerate() {
            gains[i] = v.clamp(-eq::MAX_DB, eq::MAX_DB);
        }
        self.eq_params.set_over(enabled, &gains, no_clip, 0);
    }

    pub fn configure_reverb(&self, amount: u8, room_size: String) {
        self.reverb_params.set_over(amount.min(100), RoomSize::from_key(&room_size), 0, false);
    }

    pub fn configure_stereo(&self, crossfeed: String, mono: bool, balance: i8) {
        self.stereo_params.set(StereoSettings {
            crossfeed: Crossfeed::from_key(&crossfeed),
            mono,
            balance: balance.clamp(-100, 100),
        });
    }

    pub fn configure_limiter(&self, enabled: bool) {
        self.limiter_on.store(enabled, Ordering::Relaxed);
    }

    pub fn process_pcm_f32_le(&self, mut pcm_bytes: Vec<u8>) -> Vec<u8> {
        let sample_count = pcm_bytes.len() / 4;
        if sample_count == 0 {
            return pcm_bytes;
        }
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let channels = guard.channels;
        if channels == 0 || sample_count < channels {
            return pcm_bytes;
        }

        let frames = sample_count / channels;
        let mut frame_buf = vec![0.0f32; channels];

        for f in 0..frames {
            let base = f * channels;
            for ch in 0..channels {
                let offset = (base + ch) * 4;
                let sample = f32::from_le_bytes([
                    pcm_bytes[offset],
                    pcm_bytes[offset + 1],
                    pcm_bytes[offset + 2],
                    pcm_bytes[offset + 3],
                ]);
                frame_buf[ch] = guard.eq.process(sample, ch);
            }

            guard.stereo.process(&mut frame_buf);
            if guard.stereo.boosts() {
                guard.limiter.boost();
            }

            let _ = guard.reverb.process(&mut frame_buf);

            for ch in 0..channels {
                let out = guard.limiter.process(frame_buf[ch], ch);
                let bytes = out.to_le_bytes();
                let offset = (base + ch) * 4;
                pcm_bytes[offset..offset + 4].copy_from_slice(&bytes);
            }
        }

        pcm_bytes
    }
}

#[uniffi::export]
pub fn get_eq_presets() -> Vec<EqPresetDto> {
    eq::PRESETS
        .iter()
        .map(|(name, gains)| EqPresetDto {
            name: (*name).to_owned(),
            gains_db: gains.to_vec(),
        })
        .collect()
}

#[uniffi::export]
pub fn get_eq_bands_hz() -> Vec<f32> {
    eq::BANDS.to_vec()
}
