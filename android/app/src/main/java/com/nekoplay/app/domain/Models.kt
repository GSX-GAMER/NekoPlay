package com.nekoplay.app.domain

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class NekoThemePreset(val displayName: String, val tagline: String, val isDark: Boolean) {
    SAKURA_NEKO("Sakura Neko", "Cozy night velvet & sakura pink", true),
    CALICO_CREAM("Calico Cream", "Warm milk-tea light mode", false),
    MIDNIGHT_CAT("Midnight Cat", "True AMOLED black & crimson", true),
    MATCHA_MOCHI("Matcha Mochi", "Soft matcha dark aesthetic", true)
}

enum class RefreshRateMode(val displayName: String) {
    AUTO_MAX("Auto Maximum (90–165Hz+)"),
    STANDARD_60("Battery Saver (60Hz)")
}

@Immutable
enum class AudioFormatChoice(
    val label: String,
    val subtitle: String,
    val badge: String
) {
    HI_RES_FLAC("Hi-Res FLAC (24-bit)", "Searches Monochrome lossless 24-bit FLAC", "HI-RES FLAC"),
    LOSSLESS_FLAC("Lossless FLAC (16-bit)", "Searches Monochrome CD-quality 16-bit FLAC", "FLAC"),
    OPUS("YouTube Opus", "High-efficiency low-latency Opus stream", "OPUS"),
    AAC("YouTube AAC / M4A", "Universal AAC / HLS audio stream", "AAC")
}

@Immutable
@Serializable
data class ArtistLink(
    val name: String,
    val id: String? = null
)

@Immutable
@Serializable
data class Track(
    val id: String,
    val title: String,
    val artistLine: String,
    val artists: List<ArtistLink> = emptyList(),
    val albumName: String? = null,
    val albumId: String? = null,
    val durationSecs: Int? = null,
    val thumbnailUrl: String? = null,
    val trackNr: Int? = null,
    val explicit: Boolean = false,
    val isVideo: Boolean = false,
    val setVideoId: String? = null,
    val localFilePath: String? = null
) {
    val durationMs: Long get() = (durationSecs ?: 0) * 1000L
}

sealed interface CardTarget {
    data class Song(val track: Track) : CardTarget
    data class Album(val id: String) : CardTarget
    data class Playlist(val id: String) : CardTarget
    data class Artist(val id: String) : CardTarget
}

@Immutable
data class CardItem(
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val target: CardTarget,
    val round: Boolean
)

sealed interface ShelfContent {
    data class Cards(val cards: List<CardItem>) : ShelfContent
    data class Songs(val tracks: List<Track>, val episodes: Boolean) : ShelfContent
}

@Immutable
data class Shelf(
    val title: String,
    val strapline: String?,
    val moreBrowseId: String?,
    val moreParams: String?,
    val content: ShelfContent
)

@Immutable
data class MoodChip(
    val title: String,
    val params: String?,
    val selected: Boolean
)

data class HomePage(
    val chips: List<MoodChip>,
    val shelves: List<Shelf>,
    val continuation: String?
)

data class MoodItem(
    val title: String,
    val params: String,
    val colorArgb: Long
)

data class MoodGroup(
    val title: String,
    val moods: List<MoodItem>
)

data class CountryOption(
    val code: String,
    val selected: Boolean
)

data class ExplorePage(
    val newAlbums: List<CardItem>,
    val chartPlaylists: List<CardItem>,
    val topSongs: List<Track>,
    val countries: List<CountryOption>,
    val moodGroups: List<MoodGroup>
)

data class MoodCategoryPage(
    val title: String,
    val params: String,
    val shelves: List<Shelf>
)

data class ListenAgainPage(
    val cards: List<CardItem>,
    val continuation: String?
)

data class SearchResults(
    val query: String,
    val topResult: CardItem?,
    val songs: List<Track>,
    val videos: List<Track>,
    val albums: List<CardItem>,
    val artists: List<CardItem>,
    val playlists: List<CardItem>,
    val songsContinuation: String?
)

data class SearchMoreResult(
    val tracks: List<Track>,
    val continuation: String?
)

data class SearchSuggestions(
    val queries: List<String>,
    val cards: List<CardItem>
)

sealed interface ResolvedLink {
    data class Song(val track: Track) : ResolvedLink
    data class Album(val id: String) : ResolvedLink
    data class Playlist(val id: String) : ResolvedLink
    data class Artist(val id: String) : ResolvedLink
}

data class CollectionDetail(
    val id: String,
    val isAlbum: Boolean,
    val saveId: String?,
    val mixId: String?,
    val title: String,
    val subtitle: String,
    val artists: List<ArtistLink>,
    val description: String?,
    val thumbnailUrl: String?,
    val tracks: List<Track>,
    val owned: Boolean,
    val count: Long?
)

data class ArtistReleaseShelf(
    val title: String,
    val cards: List<CardItem>
)

data class ArtistDetail(
    val id: String,
    val name: String,
    val bannerUrl: String?,
    val subscribers: Long?,
    val monthlyAudience: Long?,
    val subscribed: Boolean,
    val channelId: String?,
    val mixId: String?,
    val description: String?,
    val topTracks: List<Track>,
    val topPlaylistId: String?,
    val releases: List<ArtistReleaseShelf>,
    val playlists: List<CardItem>,
    val similarArtists: List<CardItem>
)

data class LibraryContent(
    val playlists: List<CardItem>,
    val albums: List<CardItem>,
    val artists: List<CardItem>,
    val likedSongsPlaylistId: String
)

data class AccountInfo(
    val signedIn: Boolean,
    val name: String? = null,
    val avatarUrl: String? = null,
    val channelId: String? = null
)

data class ChannelItem(
    val pageId: String?,
    val name: String,
    val handle: String?,
    val selected: Boolean
)

data class SongCredit(
    val role: String,
    val names: List<String>
)

data class SkipSegment(
    val startSecs: Double,
    val endSecs: Double,
    val videoDurationSecs: Double
)

enum class SongRatingState {
    LIKE,
    DISLIKE,
    NONE
}

@Immutable
data class LyricWord(
    val startMs: Int,
    val durationMs: Int,
    val text: String
)

@Immutable
data class LyricLine(
    val startMs: Int,
    val durationMs: Int,
    val text: String,
    val words: List<LyricWord>
)

@Immutable
data class LyricSource(
    val provider: String,
    val syncKind: String,
    val language: String?,
    val lines: List<LyricLine>
) {
    val isSynced: Boolean get() = syncKind != "unsynced"
}

@Immutable
data class LyricsBundle(
    val videoId: String,
    val sources: List<LyricSource>
)

@Immutable
data class StreamSource(
    val videoId: String,
    val url: String,
    val isHls: Boolean,
    val isDash: Boolean = false,
    val isFlac: Boolean = false,
    val bitDepth: Int? = null,
    val sampleRateHz: Int? = null,
    val userAgent: String,
    val origin: String? = null,
    val mimeType: String,
    val durationMs: Long,
    val contentLength: Long,
    val loudnessDb: Float?,
    val isOpus: Boolean,
    val itag: Int,
    val bitrateBps: Long?,
    val sourceClient: String
) {
    val qualityLabel: String
        get() {
            if (isFlac || sourceClient.startsWith("monochrome")) {
                val bits = bitDepth?.let { "${it}-bit" }
                val khz = sampleRateHz?.let { sr ->
                    if (sr % 1000 == 0) "${sr / 1000} kHz"
                    else String.format(java.util.Locale.US, "%.1f kHz", sr / 1000.0)
                }
                val tag = if ((bitDepth ?: 16) >= 24) "HI-RES FLAC" else "FLAC"
                return listOfNotNull(tag, listOfNotNull(bits, khz).joinToString(" / ").ifBlank { null })
                    .joinToString(" · ")
            }
            val codec = when {
                sourceClient == "offline_download" -> "Offline"
                isHls -> "HLS AAC"
                isOpus -> "Opus"
                else -> "AAC"
            }
            val kbps = bitrateBps?.let { "${it / 1000} kbps" }
            return listOfNotNull(codec, kbps).joinToString(" · ")
        }

    val shortFormatTag: String
        get() = when {
            isFlac || sourceClient.startsWith("monochrome") ->
                if ((bitDepth ?: 16) >= 24) "HI-RES FLAC" else "FLAC"
            sourceClient == "offline_download" -> "OFFLINE"
            isHls -> "HLS AAC"
            isOpus -> "OPUS"
            else -> "AAC"
        }
}

@Immutable
data class MonochromeStatus(
    val reachableCount: Int,
    val totalChecked: Int,
    val activeInstance: String?,
    val latencyMs: Long?,
    val summary: String
)

data class EqPreset(
    val name: String,
    val gainsDb: List<Float>
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class AbLoop(
    val startMs: Long? = null,
    val endMs: Long? = null
) {
    val isActive: Boolean get() = startMs != null && endMs != null && endMs > startMs
}

@Immutable
data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isSwitchingFormat: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val abLoop: AbLoop = AbLoop(),
    val sleepTimerEndMs: Long? = null,
    val sleepAtTrackEnd: Boolean = false,
    val currentStream: StreamSource? = null,
    val formatNotice: String? = null,
    val sponsorSegments: List<SkipSegment> = emptyList(),
    val errorMessage: String? = null
)

@Immutable
data class DspSettings(
    val eqEnabled: Boolean = false,
    val eqPresetName: String = "Flat",
    val eqGainsDb: List<Float> = List(10) { 0f },
    val eqNoClip: Boolean = true,
    val reverbAmount: Int = 0,
    val reverbRoom: String = "room",
    val crossfeed: String = "off",
    val mono: Boolean = false,
    val balance: Int = 0,
    val limiterEnabled: Boolean = true
)

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

@Serializable
data class DownloadEntry(
    val track: Track,
    val filePath: String,
    val sizeBytes: Long,
    val downloadedAtMs: Long
)

data class ExternalTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSecs: Int? = null,
    val thumbnailUrl: String? = null
)

data class ExternalPlaylistSummary(
    val service: String,
    val id: String,
    val name: String,
    val owner: String,
    val trackCount: Int? = null,
    val thumbnailUrl: String? = null,
    val isLiked: Boolean = false
)

data class ExternalAccount(
    val service: String,
    val displayName: String,
    val playlists: List<ExternalPlaylistSummary>
)

data class ExternalPlaylistDetail(
    val service: String,
    val id: String,
    val name: String,
    val owner: String,
    val thumbnailUrl: String? = null,
    val tracks: List<ExternalTrack>
)
