package com.nekoplay.app.discord

import androidx.compose.runtime.Immutable
import com.nekoplay.app.domain.StreamSource
import com.nekoplay.app.domain.Track
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class DiscordPresence(
    val applicationName: String = "Nekoplay",
    val activityType: String = "LISTENING",
    val details: String? = null,
    val state: String? = null,
    val largeImageText: String? = null,
    val songTitle: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val audioFormat: String? = null,
    val artworkUrl: String? = null,
    val listenUrl: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val startTimestampMs: Long? = null,
    val endTimestampMs: Long? = null,
    val partyCode: String? = null,
    val partySize: Int? = null,
    val partyMax: Int? = null
)

data class DiscordPartyContext(
    val roomCode: String,
    val memberCount: Int,
    val maxMembers: Int
)

sealed interface DiscordConnectionStatus {
    data object Disabled : DiscordConnectionStatus
    data object UnsupportedNativeOnAndroid : DiscordConnectionStatus
    data object Connecting : DiscordConnectionStatus
    data class Connected(val endpoint: String) : DiscordConnectionStatus
    data class Error(val reason: String) : DiscordConnectionStatus
}

/**
 * Pure, unit-testable builder producing structured Discord Activity Sync payloads
 * aligned with upstream `src/discord.rs` privacy and formatting rules.
 */
object DiscordActivityFormatter {

    fun validateBridgeUrl(rawUrl: String): String? {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return null
        return if (clean.startsWith("http://") || clean.startsWith("https://")) clean else null
    }

    fun buildPresence(
        track: Track,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        settings: DiscordSettings,
        stream: StreamSource? = null,
        party: DiscordPartyContext? = null,
        nowMs: Long = System.currentTimeMillis()
    ): DiscordPresence {
        val effectiveDuration = durationMs.takeIf { it > 0L } ?: track.durationMs
        val clampedPos = positionMs.coerceAtLeast(0L)
        val startTs = if (isPlaying && settings.showPlaybackProgress) nowMs - clampedPos else null
        val endTs = if (startTs != null && effectiveDuration > 0L) startTs + effectiveDuration else null

        val title = if (settings.showSongTitle) track.title.trim().takeIf { it.isNotEmpty() } else null
        val artist = if (settings.showArtist) track.artistLine.trim().takeIf { it.isNotEmpty() } else null
        val album = if (settings.showAlbum) track.albumName?.trim()?.takeIf { it.isNotEmpty() } else null
        val formatTag = if (settings.showAudioFormat) stream?.shortFormatTag else null

        val activeParty = if (settings.showPartyStatus) party else null

        val details = buildList {
            if (title != null) add(title) else add("Listening to music")
            if (!isPlaying) add("(Paused)")
        }.joinToString(" ")

        val stateParts = buildList {
            if (artist != null) add(artist)
            if (formatTag != null) add(formatTag)
            if (activeParty != null) {
                add("Party ${activeParty.memberCount}/${activeParty.maxMembers}")
            }
        }
        val stateLine = stateParts.joinToString(" · ").takeIf { it.isNotBlank() }

        val largeText = buildList {
            if (album != null) add(album)
            else add("Nekoplay")
            if (stream != null && settings.showAudioFormat) {
                add(stream.qualityLabel)
            }
        }.distinct().joinToString(" · ")

        val listenUrl = if (!track.id.startsWith("mono:") && !track.id.startsWith("arch:") && track.id.length == 11) {
            "https://music.youtube.com/watch?v=${track.id}"
        } else {
            null
        }

        return DiscordPresence(
            applicationName = "Nekoplay",
            activityType = "LISTENING",
            details = details,
            state = stateLine,
            largeImageText = largeText,
            songTitle = title,
            artistName = artist,
            albumName = album,
            audioFormat = formatTag,
            artworkUrl = track.thumbnailUrl,
            listenUrl = listenUrl,
            isPlaying = isPlaying,
            positionMs = clampedPos,
            durationMs = effectiveDuration,
            startTimestampMs = startTs,
            endTimestampMs = endTs,
            partyCode = activeParty?.roomCode,
            partySize = activeParty?.memberCount,
            partyMax = activeParty?.maxMembers
        )
    }
}
