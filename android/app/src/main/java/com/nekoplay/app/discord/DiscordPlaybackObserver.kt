package com.nekoplay.app.discord

import android.util.Log
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.settings.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Observes [PlaybackController.state], [SettingsDataStore.settingsFlow], and
 * [ListeningPartyManager.discordPartyContext] independently of Compose screens, forwarding
 * significant playback, format, settings, and party transitions to [DiscordPresenceManager].
 *
 * All errors are caught so Discord Activity Sync can never interrupt music playback.
 */
@Singleton
class DiscordPlaybackObserver @Inject constructor(
    private val playbackController: PlaybackController,
    private val settingsDataStore: SettingsDataStore,
    private val listeningPartyManager: ListeningPartyManager,
    private val discordManager: DiscordPresenceManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observerJob: Job? = null

    private var lastTrackId: String? = null
    private var lastIsPlaying: Boolean? = null
    private var lastFormatTag: String? = null
    private var lastPartySignature: String? = null
    private var lastSettings: DiscordSettings? = null
    private var lastPositionMs: Long = 0L
    private var lastObservedAtMs: Long = 0L
    private var wasEnabled: Boolean = false

    fun start() {
        if (observerJob?.isActive == true) return
        observerJob = scope.launch {
            combine(
                playbackController.state,
                settingsDataStore.settingsFlow,
                listeningPartyManager.discordPartyContext
            ) { playback, appSettings, partyContext ->
                Triple(playback, appSettings.discord, partyContext)
            }.collectLatest { (playback, discordSettings, partyContext) ->
                runCatching {
                    handleState(playback, discordSettings, partyContext)
                }.onFailure { err ->
                    Log.w(TAG, "Isolated Discord observer error: ${err.message}")
                }
            }
        }
    }

    private suspend fun handleState(
        playback: com.nekoplay.app.domain.PlaybackState,
        settings: DiscordSettings,
        party: DiscordPartyContext?
    ) {
        if (!settings.enabled) {
            if (wasEnabled) {
                wasEnabled = false
                lastTrackId = null
                lastIsPlaying = null
                lastSettings = settings
                discordManager.disconnect()
            }
            return
        }

        if (!wasEnabled || lastSettings?.companionBridgeUrl != settings.companionBridgeUrl) {
            wasEnabled = true
            discordManager.connect(settings)
        }

        val track = playback.currentTrack
        if (track == null) {
            if (lastTrackId != null) {
                lastTrackId = null
                lastIsPlaying = null
                lastFormatTag = null
                discordManager.clearPresence()
            }
            lastSettings = settings
            return
        }

        val now = System.currentTimeMillis()
        val elapsedWall = if (lastObservedAtMs > 0L) now - lastObservedAtMs else 0L
        val expectedPos = if (lastIsPlaying == true) lastPositionMs + elapsedWall else lastPositionMs
        val seekDetected = abs(playback.positionMs - expectedPos) > SEEK_THRESHOLD_MS

        val formatTag = playback.currentStream?.shortFormatTag
        val partySig = party?.let { "${it.roomCode}:${it.memberCount}/${it.maxMembers}" }

        val trackChanged = track.id != lastTrackId
        val playStateChanged = playback.isPlaying != lastIsPlaying
        val formatChanged = formatTag != lastFormatTag
        val partyChanged = partySig != lastPartySignature
        val settingsChanged = settings != lastSettings

        if (trackChanged || playStateChanged || seekDetected || formatChanged || partyChanged || settingsChanged) {
            lastTrackId = track.id
            lastIsPlaying = playback.isPlaying
            lastFormatTag = formatTag
            lastPartySignature = partySig
            lastSettings = settings
            lastPositionMs = playback.positionMs
            lastObservedAtMs = now

            discordManager.updatePresence(
                track = track,
                positionMs = playback.positionMs,
                isPlaying = playback.isPlaying,
                settings = settings,
                durationMs = playback.durationMs,
                stream = playback.currentStream,
                party = party,
                forceImmediate = trackChanged || playStateChanged || settingsChanged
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
