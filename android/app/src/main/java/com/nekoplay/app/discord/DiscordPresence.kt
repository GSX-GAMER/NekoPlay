package com.nekoplay.app.discord

import kotlinx.serialization.Serializable

@Serializable
data class DiscordPresence(
    val applicationName: String = "Nekoplay",
    val songTitle: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val startTimestampMs: Long? = null,
    val endTimestampMs: Long? = null
)

sealed interface DiscordConnectionStatus {
    data object Disabled : DiscordConnectionStatus
    data object UnsupportedNativeOnAndroid : DiscordConnectionStatus
    data object Connecting : DiscordConnectionStatus
    data class Connected(val endpoint: String) : DiscordConnectionStatus
    data class Error(val reason: String) : DiscordConnectionStatus
}
