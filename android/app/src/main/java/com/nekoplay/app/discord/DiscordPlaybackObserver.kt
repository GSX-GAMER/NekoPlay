package com.nekoplay.app.discord

import android.util.Log
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.settings.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Observes [PlaybackController.state] and [SettingsDataStore.settingsFlow] independently
 * of Compose screens, forwarding significant playback transitions (track start/change,
 * pause/resume, seek, stop, integration toggle) to [DiscordPresenceManager].
 *
 * All errors are caught so Discord integration can never interrupt music playback.
 */
@Singleton
class DiscordPlaybackObserver @Inject constructor(
    private val playbackController: PlaybackController,
    private val settingsDataStore: SettingsDataStore,
    private val discordManager: DiscordPresenceManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observerJob: Job? = null

    private var lastTrackId: String? = null
    private var lastIsPlaying: Boolean? = null
    private var lastPositionMs: Long = 0L
    private var lastObservedAtMs: Long = 0L
    private var wasEnabled: Boolean = false

    fun start() {
        if (observerJob?.isActive == true) return
        observerJob = scope.launch {
            combine(
                playbackController.state,
                settingsDataStore.settingsFlow
            ) { playback, appSettings ->
                playback to appSettings.discord
            }.collectLatest { (playback, discordSettings) ->
                runCatching {
                    handleState(playback, discordSettings)
                }.onFailure { err ->
                    Log.w(TAG, "Isolated Discord observer error: ${err.message}")
                }
            }
        }
    }

    private suspend fun handleState(
        playback: com.nekoplay.app.domain.PlaybackState,
        settings: DiscordSettings
    ) {
        if (!settings.enabled) {
            if (wasEnabled) {
                wasEnabled = false
                discordManager.disconnect()
            }
            return
        }

        if (!wasEnabled) {
            wasEnabled = true
            discordManager.connect(settings)
        }

        val track = playback.currentTrack
        if (track == null) {
            if (lastTrackId != null) {
                lastTrackId = null
                lastIsPlaying = null
                discordManager.clearPresence()
            }
            return
        }

        val now = System.currentTimeMillis()
        val elapsedWall = if (lastObservedAtMs > 0L) now - lastObservedAtMs else 0L
        val expectedPos = if (lastIsPlaying == true) lastPositionMs + elapsedWall else lastPositionMs
        val seekDetected = abs(playback.positionMs - expectedPos) > SEEK_THRESHOLD_MS

        val trackChanged = track.id != lastTrackId
        val playStateChanged = playback.isPlaying != lastIsPlaying

        if (trackChanged || playStateChanged || seekDetected) {
            lastTrackId = track.id
            lastIsPlaying = playback.isPlaying
            lastPositionMs = playback.positionMs
            lastObservedAtMs = now

            discordManager.updatePresence(
                track = track,
                positionMs = playback.positionMs,
                isPlaying = playback.isPlaying,
                settings = settings
            )
        } else {
            lastPositionMs = playback.positionMs
            lastObservedAtMs = now
        }
    }

    companion object {
        private const val TAG = "DiscordPlaybackObserver"
        private const val SEEK_THRESHOLD_MS = 2_500L
    }
}
