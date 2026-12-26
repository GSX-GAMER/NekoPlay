package com.nekoplay.app.service

import android.util.Log
import androidx.compose.runtime.Immutable
import com.nekoplay.app.domain.LyricSource
import com.nekoplay.app.domain.LyricsBundle
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.player.PlaybackTransportBridge
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriMotionMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class LiveLyricSnapshot(
    val trackId: String,
    val currentLine: String?,
    val nextLine: String? = null,
    val lineIndex: Int = -1,
    val isSynced: Boolean = false,
    val isPlaying: Boolean = false,
    val sequence: Long = 0L
)

/**
 * Pure, unit-testable synchronized lyrics selection & formatting logic for notification
 * and Origin Island surfaces.
 */
object LyricsSyncEngine {

    private val SYNC_PRIORITY = listOf("syllable", "word", "line")

    /**
     * Picks the highest-precision timed lyric source from [bundle]. Returns null if only
     * unsynced or empty lyrics exist (so surfaces never fabricate timing).
     */
    fun pickBestSyncedSource(bundle: LyricsBundle?): LyricSource? {
        if (bundle == null || bundle.sources.isEmpty()) return null
        val synced = bundle.sources.filter { src ->
            src.isSynced && src.lines.any { it.text.isNotBlank() && it.startMs >= 0 }
        }
        if (synced.isEmpty()) return null
        return synced.minByOrNull { src ->
            val rank = SYNC_PRIORITY.indexOf(src.syncKind.lowercase())
            if (rank >= 0) rank else SYNC_PRIORITY.size
        }
    }

    /**
     * Resolves the currently active lyric line (and preview of the next line) for [positionMs].
     * Handles missing lyrics, unsynced lyrics, intro instrumental gaps, and out-of-range positions gracefully.
     */
    fun resolveActiveLyric(
        trackId: String,
        bundle: LyricsBundle?,
        positionMs: Long,
        isPlaying: Boolean,
        previous: LiveLyricSnapshot? = null
    ): LiveLyricSnapshot {
        val source = pickBestSyncedSource(bundle)
        if (source == null) {
            return LiveLyricSnapshot(
                trackId = trackId,
                currentLine = null,
                nextLine = null,
                lineIndex = -1,
                isSynced = false,
                isPlaying = isPlaying,
                sequence = previous?.sequence ?: 0L
            )
        }

        val lines = source.lines.filter { it.text.isNotBlank() }
        if (lines.isEmpty()) {
            return LiveLyricSnapshot(
                trackId = trackId,
                currentLine = null,
                nextLine = null,
                lineIndex = -1,
                isSynced = false,
                isPlaying = isPlaying,
                sequence = previous?.sequence ?: 0L
            )
        }

        val leadMs = if (lines.any { it.words.isNotEmpty() }) {
            AeriMotionMath.KARAOKE_RICHSYNC_OFFSET_MS
        } else {
            AeriMotionMath.KARAOKE_LINE_OFFSET_MS
        }
        val effectivePos = positionMs.coerceAtLeast(0L) + leadMs
        val activeIdx = lines.indexOfLast { it.startMs.toLong() <= effectivePos }
        val currentText = lines.getOrNull(activeIdx)?.text?.trim()?.takeIf { it.isNotEmpty() }
        val nextText = lines.getOrNull(activeIdx + 1)?.text?.trim()?.takeIf { it.isNotEmpty() }

        val changed = previous == null ||
            previous.trackId != trackId ||
            previous.lineIndex != activeIdx ||
            previous.currentLine != currentText
        val nextSeq = if (changed) (previous?.sequence ?: 0L) + 1L else (previous?.sequence ?: 0L)

        return LiveLyricSnapshot(
            trackId = trackId,
            currentLine = currentText,
            nextLine = nextText,
            lineIndex = activeIdx,
            isSynced = true,
            isPlaying = isPlaying,
            sequence = nextSeq
        )
    }

    /**
     * Formats a compact status-bar / Origin Island capsule line (with musical note glyph)
     * falling back cleanly to the track title when lyrics are missing or playback is paused.
     */
    fun formatCapsuleText(
        lyricLine: String?,
        fallbackTitle: String,
        isPlaying: Boolean,
        maxChars: Int = 28
    ): String {
        val cleanLyric = lyricLine?.trim()?.takeIf { it.isNotEmpty() }
        val raw = if (isPlaying && cleanLyric != null) {
            "♪ $cleanLyric"
        } else {
            fallbackTitle.ifBlank { "Playing" }
        }
        if (raw.length <= maxChars) return raw
        return raw.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
    }

    /**
     * Formats notification subtext for the Android media notification area.
     */
    fun formatNotificationLyricSubText(lyricLine: String?, maxChars: Int = 72): String? {
        val clean = lyricLine?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val labeled = "♪ $clean"
        return if (labeled.length <= maxChars) labeled else labeled.take(maxChars - 1).trimEnd() + "…"
    }
}

/**
 * Lightweight background coordinator that synchronizes the active song's timed lyrics
 * into the Android media notification area, Vivo/iQOO Origin Island extras, and the
 * in-app Origin Island live lyric surface.
 *
 * Efficiency guarantees:
 * - Zero polling loops: piggybacks on [PlaybackController.state], which suspends while paused.
 * - Fetches lyrics at most once per track ID (backed by Rust's local lyrics cache).
 * - Deduplicates updates so notification/Origin Island refreshes ONLY when the active lyric
 *   line, track, or play state genuinely changes.
 * - Clears immediately when tracks change or playback stops.
 */
@Singleton
class LyricsSurfaceCoordinator @Inject constructor(
    private val playbackController: PlaybackController,
    private val repository: NekoplayRepository,
    private val transportBridge: PlaybackTransportBridge
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observerJob: Job? = null
    private var fetchJob: Job? = null

    private val _liveLyric = MutableStateFlow<LiveLyricSnapshot?>(null)
    val liveLyric: StateFlow<LiveLyricSnapshot?> = _liveLyric.asStateFlow()

    @Volatile
    private var cachedTrackId: String? = null

    @Volatile
    private var cachedBundle: LyricsBundle? = null

    @Volatile
    private var lastPublishedKey: String? = null

    fun start() {
        if (observerJob?.isActive == true) return
        observerJob = scope.launch {
            playbackController.state.collectLatest { state ->
                runCatching {
                    onPlaybackState(state)
                }.onFailure { err ->
                    Log.d(TAG, "Lyrics surface sync skipped: ${err.message}")
                }
            }
        }
    }

    private fun onPlaybackState(state: com.nekoplay.app.domain.PlaybackState) {
        val track = state.currentTrack
        if (track == null) {
            clearActiveLyrics()
            return
        }

        if (track.id != cachedTrackId) {
            cachedTrackId = track.id
            cachedBundle = null
            // Clear stale lyric immediately on track switch so old lyrics never linger!
            publishSnapshot(
                LiveLyricSnapshot(
                    trackId = track.id,
                    currentLine = null,
                    nextLine = null,
                    lineIndex = -1,
                    isSynced = false,
                    isPlaying = state.isPlaying,
                    sequence = (_liveLyric.value?.sequence ?: 0L) + 1L
                )
            )
            fetchLyricsForTrack(track)
            return
        }

        val bundle = cachedBundle
        if (bundle == null) {
            val prev = _liveLyric.value
            if (prev != null && prev.isPlaying != state.isPlaying) {
                publishSnapshot(prev.copy(isPlaying = state.isPlaying))
            }
            return
        }

        val resolved = LyricsSyncEngine.resolveActiveLyric(
            trackId = track.id,
            bundle = bundle,
            positionMs = state.positionMs,
            isPlaying = state.isPlaying,
            previous = _liveLyric.value
        )
        publishSnapshot(resolved)
    }

    private fun fetchLyricsForTrack(track: Track) {
        fetchJob?.cancel()
        fetchJob = scope.launch {
            val bundle = repository.getLyrics(track).getOrNull()
            if (cachedTrackId != track.id) return@launch
            cachedBundle = bundle
            val liveState = playbackController.state.value
            if (liveState.currentTrack?.id == track.id) {
                val resolved = LyricsSyncEngine.resolveActiveLyric(
                    trackId = track.id,
                    bundle = bundle,
                    positionMs = liveState.positionMs,
                    isPlaying = liveState.isPlaying,
                    previous = _liveLyric.value
                )
                publishSnapshot(resolved)
            }
        }
    }

    private fun clearActiveLyrics() {
        fetchJob?.cancel()
        fetchJob = null
        cachedTrackId = null
        cachedBundle = null
        val hadData = _liveLyric.value != null || transportBridge.activeLyricLine != null
        _liveLyric.value = null
        transportBridge.activeLyricLine = null
        transportBridge.activeLyricNextLine = null
        lastPublishedKey = null
        if (hadData) {
            transportBridge.onLiveLyricChanged?.invoke()
        }
    }

    private fun publishSnapshot(snapshot: LiveLyricSnapshot) {
        val key = "${snapshot.trackId}|${snapshot.lineIndex}|${snapshot.currentLine.orEmpty()}|${snapshot.isPlaying}"
        if (key == lastPublishedKey) return
        lastPublishedKey = key

        _liveLyric.value = snapshot
        transportBridge.activeLyricLine = if (snapshot.isPlaying) snapshot.currentLine else null
        transportBridge.activeLyricNextLine = if (snapshot.isPlaying) snapshot.nextLine else null
        transportBridge.activeLyricSeq = snapshot.sequence
        transportBridge.onLiveLyricChanged?.invoke()
    }

    companion object {
        private const val TAG = "LyricsSurfaceCoordinator"
    }
}
