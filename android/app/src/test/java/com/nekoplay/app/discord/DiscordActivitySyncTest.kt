package com.nekoplay.app.discord

import com.nekoplay.app.domain.StreamSource
import com.nekoplay.app.domain.Track
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordActivitySyncTest {

    private val sampleTrack = Track(
        id = "ApXoWvfEYVU",
        title = "Sunflower",
        artistLine = "Post Malone, Swae Lee",
        albumName = "Spider-Man: Into the Spider-Verse",
        durationSecs = 158,
        thumbnailUrl = "https://lh3.googleusercontent.com/sample"
    )

    private val flacStream = StreamSource(
        videoId = "ApXoWvfEYVU",
        url = "https://example.com/sunflower.flac",
        isHls = false,
        isDash = false,
        isFlac = true,
        bitDepth = 24,
        sampleRateHz = 96_000,
        userAgent = "Nekoplay",
        origin = null,
        mimeType = "audio/flac",
        durationMs = 158_000L,
        contentLength = 42_000_000L,
        loudnessDb = -8.5f,
        isOpus = false,
        itag = 0,
        bitrateBps = 2_800_000L,
        sourceClient = "monochrome_flac"
    )

    @Test
    fun buildsRichPlayingActivityWithFormatProgressAndPartyContext() {
        val settings = DiscordSettings(
            enabled = true,
            showSongTitle = true,
            showArtist = true,
            showAlbum = true,
            showPlaybackProgress = true,
            showAudioFormat = true,
            showPartyStatus = true
        )
        val nowMs = 1_700_000_000_000L
        val presence = DiscordActivityFormatter.buildPresence(
            track = sampleTrack,
            positionMs = 30_000L,
            durationMs = 158_000L,
            isPlaying = true,
            settings = settings,
            stream = flacStream,
            party = DiscordPartyContext(roomCode = "NEKO88", memberCount = 3, maxMembers = 8),
            nowMs = nowMs
        )

        assertEquals("LISTENING", presence.activityType)
        assertEquals("Sunflower", presence.details)
        assertEquals("Post Malone, Swae Lee · HI-RES FLAC · Party 3/8", presence.state)
        assertTrue(presence.largeImageText!!.contains("Spider-Man"))
        assertTrue(presence.largeImageText!!.contains("24-bit / 96 kHz"))
        assertEquals("HI-RES FLAC", presence.audioFormat)
        assertEquals("https://music.youtube.com/watch?v=ApXoWvfEYVU", presence.listenUrl)
        assertEquals(nowMs - 30_000L, presence.startTimestampMs)
        assertEquals(nowMs + 128_000L, presence.endTimestampMs)
        assertEquals("NEKO88", presence.partyCode)
        assertEquals(3, presence.partySize)
        assertEquals(8, presence.partyMax)
    }

    @Test
    fun respectsPrivacyTogglesAndPausedFormatting() {
        val privateSettings = DiscordSettings(
            enabled = true,
            showSongTitle = false,
            showArtist = false,
            showAlbum = false,
            showPlaybackProgress = false,
            showWhenPaused = true,
            showAudioFormat = false,
            showPartyStatus = false
        )
        val syntheticTrack = sampleTrack.copy(id = "mono:123456")
        val presence = DiscordActivityFormatter.buildPresence(
            track = syntheticTrack,
            positionMs = 12_000L,
            durationMs = 158_000L,
            isPlaying = false,
            settings = privateSettings,
            stream = flacStream,
            party = DiscordPartyContext("NEKO88", 4, 8)
        )

        assertEquals("Listening to music (Paused)", presence.details)
        assertNull(presence.state)
        assertNull(presence.songTitle)
        assertNull(presence.artistName)
        assertNull(presence.audioFormat)
        assertNull(presence.startTimestampMs)
        assertNull(presence.endTimestampMs)
        assertNull(presence.listenUrl)
        assertNull(presence.partyCode)
    }

    @Test
    fun validatesBridgeUrlsAndHandlesDisabledOrMissingConnectionGracefully() = runBlocking {
        assertEquals("http://192.168.1.5:8942/presence", DiscordActivityFormatter.validateBridgeUrl("  http://192.168.1.5:8942/presence  "))
        assertEquals("https://bridge.local/rpc", DiscordActivityFormatter.validateBridgeUrl("https://bridge.local/rpc"))
        assertNull(DiscordActivityFormatter.validateBridgeUrl(""))
        assertNull(DiscordActivityFormatter.validateBridgeUrl("ftp://invalid.host/rpc"))

        val manager = AndroidDiscordManager(OkHttpClient())

        // Opt-in default disabled
        manager.connect(DiscordSettings(enabled = false))
        assertEquals(DiscordConnectionStatus.Disabled, manager.connectionStatus.value)
        assertNull(manager.lastSyncedPresence.value)

        // Enabled without bridge URL reports UnsupportedNativeOnAndroid gracefully
        val noBridgeSettings = DiscordSettings(enabled = true, companionBridgeUrl = "")
        manager.connect(noBridgeSettings)
        assertEquals(DiscordConnectionStatus.UnsupportedNativeOnAndroid, manager.connectionStatus.value)

        // Updating presence keeps lastSyncedPresence preview without crashing
        manager.updatePresence(
            track = sampleTrack,
            positionMs = 5_000L,
            isPlaying = true,
            settings = noBridgeSettings,
            stream = flacStream,
            party = DiscordPartyContext("NEKO88", 2, 8),
            forceImmediate = true
        )
        assertNotNull(manager.lastSyncedPresence.value)
        assertEquals("Sunflower", manager.lastSyncedPresence.value?.details)

        // Pausing with showWhenPaused = false clears active presence cleanly
        val clearOnPauseSettings = noBridgeSettings.copy(showWhenPaused = false)
        manager.updatePresence(
            track = sampleTrack,
            positionMs = 5_000L,
            isPlaying = false,
            settings = clearOnPauseSettings,
            forceImmediate = true
        )
        assertNull(manager.lastSyncedPresence.value)

        // Invalid bridge scheme reports Error gracefully
        val badBridge = DiscordSettings(enabled = true, companionBridgeUrl = "ws://not-http")
        val testRes = manager.testConnection(badBridge)
        assertTrue(testRes.isFailure)
        assertTrue(manager.connectionStatus.value is DiscordConnectionStatus.Error)

        // Disconnect resets cleanly
        manager.disconnect()
        assertEquals(DiscordConnectionStatus.Disabled, manager.connectionStatus.value)
        assertNull(manager.lastSyncedPresence.value)
    }
}
