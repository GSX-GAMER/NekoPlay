package com.nekoplay.app.discord

import com.nekoplay.app.domain.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform-independent Discord Rich Presence contract, decoupled from playback and UI.
 */
interface DiscordPresenceManager {
    val connectionStatus: StateFlow<DiscordConnectionStatus>

    suspend fun connect(settings: DiscordSettings)
    suspend fun disconnect()
    suspend fun updatePresence(track: Track, positionMs: Long, isPlaying: Boolean, settings: DiscordSettings)
    suspend fun updatePlaybackState(isPlaying: Boolean)
    suspend fun clearPresence()
}
