package com.nekoplay.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.imageLoader
import coil.request.ImageRequest
import com.nekoplay.app.domain.AbLoop
import com.nekoplay.app.domain.AudioFormatChoice
import com.nekoplay.app.domain.PlaybackState
import com.nekoplay.app.domain.RepeatMode
import com.nekoplay.app.domain.StreamSource
import com.nekoplay.app.domain.Track
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.service.MusicPlaybackService
import com.nekoplay.app.settings.SettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

/**
 * Pure, unit-testable helpers for Nekoplay v3.2 smooth volume transitions,
 * mid-song audio format switching, and graceful FLAC fallback messaging.
 */
object PlaybackTransitionMath {
    data class FormatResolveFlags(
        val preferFlac: Boolean,
        val hiResFlac: Boolean,
        val preferOpus: Boolean
    )

    fun flagsForChoice(choice: AudioFormatChoice): FormatResolveFlags = when (choice) {
        AudioFormatChoice.HI_RES_FLAC -> FormatResolveFlags(preferFlac = true, hiResFlac = true, preferOpus = true)
        AudioFormatChoice.LOSSLESS_FLAC -> FormatResolveFlags(preferFlac = true, hiResFlac = false, preferOpus = true)
        AudioFormatChoice.OPUS -> FormatResolveFlags(preferFlac = false, hiResFlac = false, preferOpus = true)
        AudioFormatChoice.AAC -> FormatResolveFlags(preferFlac = false, hiResFlac = false, preferOpus = false)
    }

    /** Compute clamped exact mid-song resume position so switching formats never restarts at 0:00. */
    fun computeMidSongResumeMs(
        livePlayerPositionMs: Long,
        fallbackStatePositionMs: Long,
        targetDurationMs: Long
    ): Long {
        val raw = if (livePlayerPositionMs > 0L) livePlayerPositionMs else fallbackStatePositionMs.coerceAtLeast(0L)
        return if (targetDurationMs > 2_000L) {
            raw.coerceIn(0L, targetDurationMs - 1_000L)
        } else {
            raw.coerceAtLeast(0L)
        }
    }

    /** Ease-out volume ramp step (0..1 -> 0..targetVolume) for click-free transitions. */
    fun volumeRampStep(fraction: Float, targetVolume: Float, fadeIn: Boolean): Float {
        val t = fraction.coerceIn(0f, 1f)
        val curved = if (fadeIn) {
            1f - (1f - t) * (1f - t)
        } else {
            (1f - t) * (1f - t)
        }
        return (curved * targetVolume).coerceIn(0f, 1f)
    }

    /** Build a clear user-facing notice after switching formats or falling back gracefully. */
    fun buildFormatSwitchNotice(
        requested: AudioFormatChoice,
        resolved: StreamSource
    ): String {
        val wantedFlac = requested == AudioFormatChoice.HI_RES_FLAC || requested == AudioFormatChoice.LOSSLESS_FLAC
        val gotFlac = resolved.isFlac || resolved.sourceClient.startsWith("monochrome")
        return when {
            wantedFlac && !gotFlac ->
                "FLAC unavailable on Monochrome — playing ${resolved.qualityLabel}"
            requested == AudioFormatChoice.HI_RES_FLAC && gotFlac && (resolved.bitDepth ?: 16) < 24 ->
                "24-bit unavailable — playing ${resolved.qualityLabel}"
            else ->
                "Switched to ${resolved.qualityLabel}"
        }
    }
}

/**
 * Self-Healing, Resource-Optimized PlaybackController (v3.0):
 * - Automatic Source-Error recovery: on HTTP 403, 1 MiB progressive cutoff, or network source error,
 *   automatically evicts the stale URL, rotates to fallback Rust clients (HLS -> iOS Producer -> fresh visitor),
 *   and seamlessly resumes at the exact playback position.
 * - Synchronizes exact `User-Agent` and `Origin` per stream into [PlaybackTransportBridge] so
 *   ExoPlayer never sends mismatched headers.
 * - Background pre-fetcher silently resolves the next queue track 3.5s into playback for near-instant skips.
 * - Zero-idle-wakeup progress ticker: suspends cleanly when paused/stopped instead of polling CPU.
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NekoplayRepository,
    private val settingsDataStore: SettingsDataStore,
    private val transportBridge: PlaybackTransportBridge
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var mediaController: MediaController? = null
    private var resolveJob: Job? = null
    private var formatSwitchJob: Job? = null
    private var formatNoticeClearJob: Job? = null
    private var volumeFadeJob: Job? = null
    private var progressJob: Job? = null
    private var radioJob: Job? = null
    private var prefetchJob: Job? = null

    @Volatile
    private var pendingFadeInTargetVolume: Float? = null

    private val playedHistory = ArrayDeque<Track>()

    @Volatile
    private var seekGuardUntilMs: Long = 0L

    @Volatile
    private var lastSkippedSegmentEndSec: Double = -1.0

    @Volatile
    private var scrobbledTrackId: String? = null

    // Self-healing source-error retry tracker per track
    @Volatile
    private var recoveryTrackId: String? = null

    @Volatile
    private var recoveryAttempt: Int = 0

    init {
        transportBridge.onSkipNext = { scope.launch { skipNext() } }
        transportBridge.onSkipPrevious = { scope.launch { skipPrevious() } }
        transportBridge.onSeekBack = { scope.launch { seekBack() } }
        transportBridge.onSeekForward = { scope.launch { seekForward() } }

        scope.launch { ensureController() }
        startProgressTicker()
    }

    private suspend fun ensureController(): MediaController? {
        mediaController?.let { if (it.isConnected) return it }
        return runCatching {
            val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
            val controller = MediaController.Builder(context, token).buildAsync().await()
            attachPlayerListener(controller)
            mediaController = controller
            controller
        }.onFailure { err ->
            Log.e(TAG, "Failed to connect MediaController: ${err.message}")
        }.getOrNull()
    }

    private fun attachPlayerListener(player: Player) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    scheduleNextTrackPrefetch()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                    Player.STATE_READY -> {
                        val dur = player.duration.takeIf { it > 0 } ?: _state.value.durationMs
                        _state.update { it.copy(isBuffering = false, durationMs = dur, errorMessage = null) }
                        val targetVol = pendingFadeInTargetVolume
                        if (targetVol != null) {
                            pendingFadeInTargetVolume = null
                            rampVolumeIn(player, targetVol)
                        }
                    }
                    Player.STATE_ENDED -> {
                        _state.update { it.copy(isPlaying = false, isBuffering = false) }
                        handleTrackEnded()
                    }
                    Player.STATE_IDLE -> {
                        _state.update { it.copy(isBuffering = false) }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.currentTrack
                Log.w(TAG, "ExoPlayer error (${error.errorCodeName}) on ${track?.id}: ${error.message}")

                // Seamless multi-tier self-healing recovery on Source / IO / HTTP errors!
                if (track != null && recoveryAttempt < MAX_RECOVERY_ATTEMPTS) {
                    val nextAttempt = if (recoveryTrackId == track.id) recoveryAttempt + 1 else 1
                    recoveryTrackId = track.id
                    recoveryAttempt = nextAttempt
                    val resumePos = player.currentPosition.takeIf { it > 1_500L } ?: _state.value.positionMs
                    Log.i(TAG, "Auto-recovering ${track.id} (tier $nextAttempt, resumeAt=${resumePos}ms)")
                    repository.invalidateStreamCache(track.id)
                    _state.update { it.copy(isBuffering = true, errorMessage = null) }
                    loadAndPlay(track, fallbackTier = nextAttempt, resumePositionMs = resumePos)
                    return
                }

                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
                    )
                }
            }
        })
    }

    /**
     * Zero-idle-wakeup progress ticker: suspends cleanly when paused and no sleep timer is active,
     * waking immediately via StateFlow when playback resumes.
     */
    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val cur = _state.value
                if (!cur.isPlaying && cur.sleepTimerEndMs == null) {
                    _state.first { it.isPlaying || it.sleepTimerEndMs != null }
                    continue
                }

                val controller = mediaController
                val now = System.currentTimeMillis()
                val live = _state.value

                if (live.sleepTimerEndMs != null && now >= live.sleepTimerEndMs) {
                    pause()
                    _state.update { it.copy(sleepTimerEndMs = null, sleepAtTrackEnd = false) }
                }

                if (controller != null && controller.isConnected) {
                    val dur = controller.duration.takeIf { it > 0L } ?: live.durationMs
                    if (now >= seekGuardUntilMs) {
                        val pos = controller.currentPosition.coerceAtLeast(0L)
                        if (live.positionMs != pos || live.durationMs != dur) {
                            _state.update { it.copy(positionMs = pos, durationMs = dur) }
                        }

                        // A-B Loop enforcement
                        val loop = live.abLoop
                        if (loop.isActive && controller.isPlaying && pos >= loop.endMs!!) {
                            seekTo(loop.startMs!!)
                        }

                        // SponsorBlock automatic non-music segment skip
                        if (controller.isPlaying && live.sponsorSegments.isNotEmpty()) {
                            val posSec = pos / 1000.0
                            val durSec = dur / 1000.0
                            val seg = live.sponsorSegments.firstOrNull { s ->
                                (s.videoDurationSecs <= 0.0 || kotlin.math.abs(s.videoDurationSecs - durSec) < 4.0) &&
                                    posSec >= s.startSecs &&
                                    posSec < s.endSecs - 0.4 &&
                                    s.endSecs != lastSkippedSegmentEndSec
                            }
                            if (seg != null) {
                                lastSkippedSegmentEndSec = seg.endSecs
                                seekTo((seg.endSecs * 1000.0).toLong())
                            }
                        }

                        // ListenBrainz completed-listen scrobble
                        val track = live.currentTrack
                        if (track != null && controller.isPlaying && scrobbledTrackId != track.id && dur >= 30_000L) {
                            val threshold = (dur / 2L).coerceAtMost(240_000L)
                            if (pos >= threshold) {
                                scrobbledTrackId = track.id
                                launch {
                                    val settings = settingsDataStore.settingsFlow.first()
                                    if (settings.listenBrainzEnabled) {
                                        repository.submitListenBrainz(track, settings.listenBrainzServerUrl, nowPlaying = false)
                                    }
                                }
                            }
                        }
                    }
                }
                delay(400L)
            }
        }
    }

    private fun scheduleNextTrackPrefetch() {
        prefetchJob?.cancel()
        val cur = _state.value
        val nextTrack = cur.queue.getOrNull(cur.currentIndex + 1)
        val nextPlusTwo = cur.queue.getOrNull(cur.currentIndex + 2)
        val prevTrack = cur.queue.getOrNull(cur.currentIndex - 1)
        if (nextTrack == null && prevTrack == null) return

        prefetchJob = scope.launch {
            // Fast 900ms warm-up for the immediate next track (+ artwork cache) so Skip Next is instant!
            delay(900L)
            val s = settingsDataStore.settingsFlow.first()
            if (nextTrack != null) {
                warmArtwork(nextTrack.thumbnailUrl)
                repository.prefetchStream(
                    track = nextTrack,
                    preferOpus = s.preferOpus,
                    preferFlac = s.preferFlac,
                    hiResFlac = s.hiResFlac,
                    monochromeInstanceUrl = s.monochromeInstanceUrl
                )
            }
            // Secondary warm-up at +2.2s for previous track and next+2 concurrently
            delay(2_200L)
            val extras = listOfNotNull(prevTrack, nextPlusTwo).distinctBy { it.id }
            extras.map { t ->
                async {
                    warmArtwork(t.thumbnailUrl)
                    repository.prefetchStream(
                        track = t,
                        preferOpus = s.preferOpus,
                        preferFlac = s.preferFlac,
                        hiResFlac = s.hiResFlac,
                        monochromeInstanceUrl = s.monochromeInstanceUrl
                    )
                }
            }.awaitAll()
        }
    }

    private fun warmArtwork(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            val req = ImageRequest.Builder(context)
                .data(url)
                .build()
            context.imageLoader.enqueue(req)
        }
    }

    /** Click-free short volume fade-out right before swapping tracks or audio quality mid-song. */
    private suspend fun fadeOutForTransition(controller: MediaController, durationMs: Long = 85L) {
        volumeFadeJob?.cancel()
        if (!controller.isPlaying || controller.volume <= 0.05f) return
        val startVol = controller.volume.coerceIn(0f, 1f)
        val steps = 5
        val stepDelay = (durationMs / steps).coerceAtLeast(10L)
        for (i in 1..steps) {
            controller.volume = PlaybackTransitionMath.volumeRampStep(i.toFloat() / steps, startVol, fadeIn = false)
            delay(stepDelay)
        }
    }

    /** Smooth ease-out volume rise when a newly loaded or switched stream enters STATE_READY. */
    private fun rampVolumeIn(player: Player, targetVolume: Float, durationMs: Long = 160L) {
        volumeFadeJob?.cancel()
        volumeFadeJob = scope.launch {
            val steps = 8
            val stepDelay = (durationMs / steps).coerceAtLeast(12L)
            for (i in 1..steps) {
                player.volume = PlaybackTransitionMath.volumeRampStep(i.toFloat() / steps, targetVolume, fadeIn = true)
                delay(stepDelay)
            }
            player.volume = targetVolume
        }
    }

    private fun showFormatNotice(message: String, autoClearMs: Long = 4_500L) {
        formatNoticeClearJob?.cancel()
        _state.update { it.copy(formatNotice = message) }
        if (autoClearMs > 0L) {
            formatNoticeClearJob = scope.launch {
                delay(autoClearMs)
                _state.update { if (it.formatNotice == message) it.copy(formatNotice = null) else it }
            }
        }
    }

    fun dismissFormatNotice() {
        formatNoticeClearJob?.cancel()
        _state.update { it.copy(formatNotice = null) }
    }

    /**
     * Switch the currently playing song's audio format/source mid-song (`Hi-Res FLAC`, `16-bit FLAC`,
     * `Opus`, or `AAC`):
     * - Keeps current audio playing smoothly while resolving the requested format in the background.
     * - If FLAC is requested, searches Monochrome API/database for the playing song; if unavailable,
     *   gracefully keeps/plays the best available source (Opus/AAC/etc.) and informs the user.
     * - Always resumes from the EXACT millisecond position where the user switched (never restarts at 0:00).
     */
    fun switchAudioFormat(choice: AudioFormatChoice) {
        val track = _state.value.currentTrack ?: return
        formatSwitchJob?.cancel()
        formatSwitchJob = scope.launch {
            val controller = ensureController() ?: return@launch
            val settings = settingsDataStore.settingsFlow.first()
            val flags = PlaybackTransitionMath.flagsForChoice(choice)
            val wantedFlac = flags.preferFlac

            _state.update { it.copy(isSwitchingFormat = true) }
            showFormatNotice(
                if (wantedFlac) "Searching Monochrome for ${choice.badge}…" else "Switching to ${choice.label}…",
                autoClearMs = 0L
            )

            val resolved = repository.resolveStream(
                track = track,
                preferOpus = flags.preferOpus,
                preferFlac = flags.preferFlac,
                hiResFlac = flags.hiResFlac,
                monochromeInstanceUrl = settings.monochromeInstanceUrl,
                fallbackTier = 0,
                forceRefresh = true
            )

            // Guard: if the user skipped to a different track while we were searching Monochrome, abort cleanly
            if (_state.value.currentTrack?.id != track.id) {
                _state.update { it.copy(isSwitchingFormat = false) }
                return@launch
            }

            resolved.onSuccess { stream ->
                val currentStream = _state.value.currentStream
                val gotFlac = stream.isFlac || stream.sourceClient.startsWith("monochrome")

                // Graceful fallback: user asked for FLAC, Monochrome didn't have it, and we're already
                // playing a working stream -> keep playing seamlessly without interruption!
                if (wantedFlac && !gotFlac && currentStream != null && !currentStream.isFlac &&
                    controller.playbackState != Player.STATE_IDLE
                ) {
                    _state.update { it.copy(isSwitchingFormat = false) }
                    showFormatNotice("FLAC not found on Monochrome — keeping ${currentStream.qualityLabel}")
                    return@onSuccess
                }

                // Capture EXACT live playback timestamp & playing state RIGHT before swapping!
                val wasPlaying = controller.playWhenReady || controller.isPlaying
                val resolvedDurationMs = if (stream.durationMs > 0L) stream.durationMs else track.durationMs
                val exactResumeMs = PlaybackTransitionMath.computeMidSongResumeMs(
                    livePlayerPositionMs = controller.currentPosition,
                    fallbackStatePositionMs = _state.value.positionMs,
                    targetDurationMs = resolvedDurationMs
                )

                val normalizedVolume = if (settings.volumeNormalization && stream.loudnessDb != null && stream.loudnessDb > 0f) {
                    10.0.pow((-stream.loudnessDb / 20.0)).toFloat().coerceIn(0.25f, 1.0f)
                } else {
                    1.0f
                }

                if (wasPlaying) {
                    fadeOutForTransition(controller, durationMs = 80L)
                }

                // Re-sample position right after the tiny 80ms fade so sync is exact!
                val finalResumeMs = PlaybackTransitionMath.computeMidSongResumeMs(
                    livePlayerPositionMs = controller.currentPosition,
                    fallbackStatePositionMs = exactResumeMs,
                    targetDurationMs = resolvedDurationMs
                )

                transportBridge.activeStreamUserAgent = stream.userAgent
                transportBridge.activeStreamOrigin = stream.origin

                val mediaItem = buildMediaItem(track, stream, resolvedDurationMs)

                _state.update {
                    it.copy(
                        currentStream = stream,
                        isSwitchingFormat = false,
                        isBuffering = true,
                        positionMs = finalResumeMs,
                        durationMs = resolvedDurationMs,
                        errorMessage = null
                    )
                }

                pendingFadeInTargetVolume = if (wasPlaying) normalizedVolume else null
                controller.volume = if (wasPlaying) 0.04f else normalizedVolume
                controller.playbackParameters = PlaybackParameters(_state.value.playbackSpeed, _state.value.playbackPitch)
                seekGuardUntilMs = System.currentTimeMillis() + SEEK_GUARD_MS
                controller.setMediaItem(mediaItem, finalResumeMs)
                controller.prepare()
                controller.playWhenReady = wasPlaying

                showFormatNotice(PlaybackTransitionMath.buildFormatSwitchNotice(choice, stream))
            }.onFailure { err ->
                Log.w(TAG, "Audio format switch to $choice failed for ${track.id}: ${err.message}")
                val activeLabel = _state.value.currentStream?.qualityLabel ?: "current source"
                _state.update { it.copy(isSwitchingFormat = false) }
                showFormatNotice("Couldn't switch to ${choice.badge} — staying on $activeLabel")
            }
        }
    }

    private fun buildMediaItem(track: Track, stream: StreamSource, resolvedDurationMs: Long): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artistLine)
            .setAlbumTitle(track.albumName)
            .apply {
                if (resolvedDurationMs > 0L) {
                    setDurationMs(resolvedDurationMs)
                }
                track.thumbnailUrl?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()

        val itemBuilder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(stream.url)
            .setMediaMetadata(metadata)

        when {
            stream.isDash -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            stream.isHls -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            stream.isFlac && stream.mimeType.contains("flac", ignoreCase = true) ->
                itemBuilder.setMimeType(MimeTypes.AUDIO_FLAC)
        }
        return itemBuilder.build()
    }

    /**
     * Immediately loads and plays a live, zero-auth verified `audio/flac` track from Open Archive
     * so users can test bit-perfect native FLAC decoding inside NekoPlay in one tap.
     */
    fun playLiveFlacTestTrack() {
        val sampleFlac = Track(
            id = "arch:gmu-48of-1|GMu48\u2022f1.flac",
            title = "Beethoven Pathétique & Clair de Lune (Live FLAC)",
            artistLine = "Open Archive Studio Master",
            artists = listOf(com.nekoplay.app.domain.ArtistLink("Open Archive Studio Master", null)),
            albumName = "Open Lossless FLAC · Free FLAC",
            albumId = null,
            durationSecs = 1155,
            thumbnailUrl = "https://archive.org/services/img/gmu-48of-1"
        )
        playTrack(sampleFlac, listOf(sampleFlac), 0)
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track), startIndex: Int = 0) {
        _state.value.currentTrack?.let { prev ->
            if (prev.id != track.id) {
                playedHistory.addLast(prev)
                if (playedHistory.size > 40) playedHistory.removeFirst()
            }
        }
        val normalizedQueue = if (queue.isEmpty()) listOf(track) else queue
        val idx = startIndex.coerceIn(0, normalizedQueue.lastIndex)
        val chosen = normalizedQueue[idx]
        recoveryTrackId = chosen.id
        recoveryAttempt = 0

        _state.update {
            it.copy(
                currentTrack = chosen,
                queue = normalizedQueue,
                currentIndex = idx,
                isBuffering = true,
                positionMs = 0L,
                durationMs = chosen.durationMs,
                abLoop = AbLoop(),
                sponsorSegments = emptyList(),
                errorMessage = null
            )
        }
        loadAndPlay(chosen, fallbackTier = 0, resumePositionMs = 0L)

        if (normalizedQueue.size == 1) {
            fetchRadioForQueue(chosen)
        }
    }

    private fun fetchRadioForQueue(seed: Track, autoAdvanceAfter: Boolean = false) {
        radioJob?.cancel()
        radioJob = scope.launch {
            repository.getRadio(seed.id, limit = 25).onSuccess { radioTracks ->
                val extra = radioTracks.filter { r -> _state.value.queue.none { q -> q.id == r.id } }
                if (extra.isNotEmpty()) {
                    val startOfExtra = _state.value.queue.size
                    _state.update { it.copy(queue = it.queue + extra) }
                    if (autoAdvanceAfter) {
                        playQueueIndex(startOfExtra)
                    } else if (_state.value.isPlaying) {
                        scheduleNextTrackPrefetch()
                    }
                }
            }
        }
    }

    fun playQueueIndex(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        current.currentTrack?.let { prev ->
            if (prev.id != current.queue[index].id) {
                playedHistory.addLast(prev)
                if (playedHistory.size > 40) playedHistory.removeFirst()
            }
        }
        val track = current.queue[index]
        recoveryTrackId = track.id
        recoveryAttempt = 0
        _state.update {
            it.copy(
                currentTrack = track,
                currentIndex = index,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                abLoop = AbLoop(),
                sponsorSegments = emptyList(),
                errorMessage = null
            )
        }
        loadAndPlay(track, fallbackTier = 0, resumePositionMs = 0L)
    }

    fun addToQueue(track: Track) {
        if (_state.value.currentTrack == null) {
            playTrack(track)
            return
        }
        _state.update { current -> current.copy(queue = current.queue + track) }
    }

    fun playNextInQueue(track: Track) {
        val current = _state.value
        if (current.currentTrack == null) {
            playTrack(track)
            return
        }
        val insertAt = (current.currentIndex + 1).coerceAtMost(current.queue.size)
        val updated = current.queue.toMutableList().apply { add(insertAt, track) }
        _state.update { it.copy(queue = updated) }
        if (current.isPlaying) scheduleNextTrackPrefetch()
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices || index == current.currentIndex) return
        val updated = current.queue.toMutableList().apply { removeAt(index) }
        val newIndex = if (index < current.currentIndex) current.currentIndex - 1 else current.currentIndex
        _state.update { it.copy(queue = updated, currentIndex = newIndex) }
    }

    private fun loadAndPlay(track: Track, fallbackTier: Int, resumePositionMs: Long) {
        if (fallbackTier == 0) {
            lastSkippedSegmentEndSec = -1.0
            scrobbledTrackId = null
            formatSwitchJob?.cancel()
            _state.update { it.copy(isSwitchingFormat = false) }
        }
        resolveJob?.cancel()
        resolveJob = scope.launch {
            val controller = ensureController()
            if (controller == null) {
                _state.update { it.copy(isBuffering = false, errorMessage = "Playback service unavailable") }
                return@launch
            }

            val settings = settingsDataStore.settingsFlow.first()
            // Tracks explicitly selected from the FLAC tab (`mono:` / `arch:`) ALWAYS try lossless FLAC first,
            // even when global "Prefer Lossless FLAC" is toggled off in Settings!
            val effectivePreferFlac = settings.preferFlac ||
                track.id.startsWith("mono:") ||
                track.id.startsWith("arch:")
            val resolved = repository.resolveStream(
                track = track,
                preferOpus = settings.preferOpus,
                preferFlac = effectivePreferFlac,
                hiResFlac = settings.hiResFlac,
                monochromeInstanceUrl = settings.monochromeInstanceUrl,
                fallbackTier = fallbackTier,
                forceRefresh = fallbackTier > 0
            )

            resolved.onSuccess { stream ->
                val resolvedDurationMs = if (stream.durationMs > 0L) stream.durationMs else track.durationMs
                val normalizedVolume = if (settings.volumeNormalization && stream.loudnessDb != null && stream.loudnessDb > 0f) {
                    10.0.pow((-stream.loudnessDb / 20.0)).toFloat().coerceIn(0.25f, 1.0f)
                } else {
                    1.0f
                }

                // Smooth click-free dip before swapping tracks
                if (controller.isPlaying) {
                    fadeOutForTransition(controller, durationMs = 85L)
                }

                // Sync exact User-Agent & Origin into MusicPlaybackService BEFORE ExoPlayer opens the stream!
                transportBridge.activeStreamUserAgent = stream.userAgent
                transportBridge.activeStreamOrigin = stream.origin

                val mediaItem = buildMediaItem(track, stream, resolvedDurationMs)

                _state.update {
                    it.copy(
                        currentStream = stream,
                        durationMs = resolvedDurationMs,
                        errorMessage = null
                    )
                }

                pendingFadeInTargetVolume = normalizedVolume
                controller.volume = 0.04f
                controller.playbackParameters = PlaybackParameters(_state.value.playbackSpeed, _state.value.playbackPitch)
                if (resumePositionMs > 0L) {
                    seekGuardUntilMs = System.currentTimeMillis() + SEEK_GUARD_MS
                    controller.setMediaItem(mediaItem, resumePositionMs)
                } else {
                    controller.setMediaItem(mediaItem)
                }
                controller.prepare()
                controller.play()

                if (fallbackTier == 0) {
                    if (!track.id.startsWith("mono:") && !track.id.startsWith("arch:")) {
                        launch { repository.reportPlay(track.id) }
                        if (settings.sponsorBlockEnabled) {
                            launch {
                                repository.getSponsorBlockSegments(track.id).onSuccess { segs ->
                                    if (_state.value.currentTrack?.id == track.id) {
                                        _state.update { it.copy(sponsorSegments = segs) }
                                    }
                                }
                            }
                        }
                    }
                    if (settings.listenBrainzEnabled) {
                        launch {
                            repository.submitListenBrainz(track, settings.listenBrainzServerUrl, nowPlaying = true)
                        }
                    }
                }
            }.onFailure { err ->
                if (fallbackTier < MAX_RECOVERY_ATTEMPTS) {
                    Log.w(TAG, "Stream resolve tier $fallbackTier failed for ${track.id}, retrying tier ${fallbackTier + 1}")
                    recoveryTrackId = track.id
                    recoveryAttempt = fallbackTier + 1
                    loadAndPlay(track, fallbackTier = fallbackTier + 1, resumePositionMs = resumePositionMs)
                    return@onFailure
                }
                Log.e(TAG, "All stream tiers failed for ${track.id}: ${err.message}")
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = err.message ?: "Could not load audio stream"
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                seekTo(0L)
            }
            controller.play()
        }
    }

    fun pause() {
        mediaController?.pause()
    }

    fun resume() {
        mediaController?.play()
    }

    fun stop() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        mediaController?.stop()
        mediaController?.clearMediaItems()
        _state.update {
            PlaybackState(
                shuffleEnabled = it.shuffleEnabled,
                repeatMode = it.repeatMode
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val maxDur = (controller.duration.takeIf { it > 0L } ?: _state.value.durationMs).coerceAtLeast(0L)
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        seekGuardUntilMs = System.currentTimeMillis() + SEEK_GUARD_MS
        _state.update { it.copy(positionMs = clamped) }
        controller.seekTo(clamped)
    }

    fun seekBack(deltaMs: Long = MusicPlaybackService.SEEK_INCREMENT_MS) {
        val currentPos = mediaController?.currentPosition?.takeIf { it >= 0L } ?: _state.value.positionMs
        seekTo((currentPos - deltaMs).coerceAtLeast(0L))
    }

    fun seekForward(deltaMs: Long = MusicPlaybackService.SEEK_INCREMENT_MS) {
        val currentPos = mediaController?.currentPosition?.takeIf { it >= 0L } ?: _state.value.positionMs
        val maxDur = (mediaController?.duration?.takeIf { it > 0L } ?: _state.value.durationMs)
        val target = if (maxDur > 0L) (currentPos + deltaMs).coerceAtMost(maxDur) else currentPos + deltaMs
        seekTo(target)
    }

    fun skipNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val nextIndex = if (current.shuffleEnabled && current.queue.size > 1) {
            (current.queue.indices - current.currentIndex).random()
        } else {
            current.currentIndex + 1
        }
        when {
            nextIndex in current.queue.indices -> playQueueIndex(nextIndex)
            current.repeatMode == RepeatMode.ALL -> playQueueIndex(0)
            else -> {
                val seed = current.currentTrack ?: return
                scope.launch {
                    val autoplay = settingsDataStore.settingsFlow.first().autoplayEnabled
                    if (autoplay) {
                        fetchRadioForQueue(seed, autoAdvanceAfter = true)
                    }
                }
            }
        }
    }

    fun skipPrevious() {
        val current = _state.value
        val livePos = mediaController?.currentPosition?.takeIf { it >= 0L } ?: current.positionMs
        if (livePos > 3_500L) {
            seekTo(0L)
            return
        }
        val prevIndex = current.currentIndex - 1
        when {
            prevIndex in current.queue.indices -> playQueueIndex(prevIndex)
            playedHistory.isNotEmpty() -> {
                val previous = playedHistory.removeLast()
                val updatedQueue = listOf(previous) + current.queue
                recoveryTrackId = previous.id
                recoveryAttempt = 0
                _state.update {
                    it.copy(
                        currentTrack = previous,
                        queue = updatedQueue,
                        currentIndex = 0,
                        isBuffering = true,
                        positionMs = 0L,
                        durationMs = previous.durationMs,
                        errorMessage = null
                    )
                }
                loadAndPlay(previous, fallbackTier = 0, resumePositionMs = 0L)
            }
            current.repeatMode == RepeatMode.ALL && current.queue.isNotEmpty() ->
                playQueueIndex(current.queue.lastIndex)
            else -> seekTo(0L)
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update { current ->
            val next = when (current.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            current.copy(repeatMode = next)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _state.update { it.copy(playbackSpeed = clamped) }
        mediaController?.playbackParameters = PlaybackParameters(clamped, _state.value.playbackPitch)
    }

    fun setPlaybackPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        _state.update { it.copy(playbackPitch = clamped) }
        mediaController?.playbackParameters = PlaybackParameters(_state.value.playbackSpeed, clamped)
    }

    fun setLoopPointA() {
        val pos = _state.value.positionMs
        _state.update { it.copy(abLoop = AbLoop(startMs = pos, endMs = null)) }
    }

    fun setLoopPointB() {
        val pos = _state.value.positionMs
        val a = _state.value.abLoop.startMs ?: 0L
        if (pos > a + 500L) {
            _state.update { it.copy(abLoop = AbLoop(startMs = a, endMs = pos)) }
            seekTo(a)
        }
    }

    fun clearAbLoop() {
        _state.update { it.copy(abLoop = AbLoop()) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val endMs = System.currentTimeMillis() + minutes * 60_000L
        _state.update { it.copy(sleepTimerEndMs = endMs, sleepAtTrackEnd = false) }
    }

    fun setSleepAtEndOfTrack() {
        _state.update { it.copy(sleepTimerEndMs = null, sleepAtTrackEnd = true) }
    }

    fun cancelSleepTimer() {
        _state.update { it.copy(sleepTimerEndMs = null, sleepAtTrackEnd = false) }
    }

    private fun handleTrackEnded() {
        val current = _state.value
        if (current.sleepAtTrackEnd) {
            _state.update { it.copy(sleepAtTrackEnd = false, isPlaying = false) }
            return
        }
        when (current.repeatMode) {
            RepeatMode.ONE -> {
                seekTo(0L)
                mediaController?.play()
            }
            RepeatMode.ALL, RepeatMode.OFF -> skipNext()
        }
    }

    companion object {
        private const val TAG = "PlaybackController"
        private const val SEEK_GUARD_MS = 900L
        private const val MAX_RECOVERY_ATTEMPTS = 2
    }
}
