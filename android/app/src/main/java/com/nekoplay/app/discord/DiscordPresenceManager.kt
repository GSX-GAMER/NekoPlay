package com.nekoplay.app.discord

import com.nekoplay.app.domain.StreamSource
import com.nekoplay.app.domain.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform-independent Discord Activity Sync contract, decoupled from playback and UI.
 */
interface DiscordPresenceManager {
    val connectionStatus: StateFlow<DiscordConnectionStatus>
    val lastSyncedPresence: StateFlow<DiscordPresence?>

    suspend fun connect(settings: DiscordSettings)
    suspend fun disconnect()
    suspend fun testConnection(settings: DiscordSettings): Result<String>
    suspend fun updatePresence(
        track: Track,
        positionMs: Long,
        isPlaying: Boolean,
        settings: DiscordSettings,
        durationMs: Long = track.durationMs,
        stream: StreamSource? = null,
        party: DiscordPartyContext? = null,
        forceImmediate: Boolean = false
    )
    suspend fun updatePlaybackState(isPlaying: Boolean)
    suspend fun clearPresence()
}
