package com.nekoplay.app.discord

import androidx.compose.runtime.Immutable

@Immutable
data class DiscordSettings(
    val enabled: Boolean = false,
    val showSongTitle: Boolean = true,
    val showArtist: Boolean = true,
    val showAlbum: Boolean = true,
    val showPlaybackProgress: Boolean = true,
    val showWhenPaused: Boolean = true,
    val showAudioFormat: Boolean = true,
    val showPartyStatus: Boolean = true,
    val clearOnExit: Boolean = true,
    /**
     * Optional user-configured local companion RPC bridge endpoint (e.g. http://192.168.1.10:8942/presence).
     * Android's Discord client does not expose a local discord-ipc socket to third-party apps;
     * when blank, Nekoplay reports this limitation honestly instead of using unsafe private APIs.
     */
    val companionBridgeUrl: String = ""
)
