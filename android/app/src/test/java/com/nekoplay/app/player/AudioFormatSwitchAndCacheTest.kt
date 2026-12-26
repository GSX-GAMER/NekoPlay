package com.nekoplay.app.player

import com.nekoplay.app.domain.AudioFormatChoice
import com.nekoplay.app.domain.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatSwitchAndCacheTest {

    private fun fakeStream(
        isFlac: Boolean = false,
        bitDepth: Int? = null,
        sampleRateHz: Int? = null,
        isOpus: Boolean = true,
        isHls: Boolean = false,
        sourceClient: String = "visionos"
    ) = StreamSource(
        videoId = "vid123",
        url = "https://example.com/audio",
        isHls = isHls,
        isDash = false,
        isFlac = isFlac,
        bitDepth = bitDepth,
        sampleRateHz = sampleRateHz,
        userAgent = "Nekoplay/Test",
        origin = null,
        mimeType = if (isFlac) "audio/flac" else "audio/webm",
        durationMs = 210_000L,
        contentLength = 0L,
        loudnessDb = null,
        isOpus = isOpus,
        itag = if (isOpus) 251 else 140,
        bitrateBps = if (isFlac) 1_411_000L else 128_000L,
        sourceClient = sourceClient
    )

    @Test
    fun formatChoiceFlags_mapEveryFormatAccurately() {
        val hiRes = PlaybackTransitionMath.flagsForChoice(AudioFormatChoice.HI_RES_FLAC)
        assertTrue(hiRes.preferFlac && hiRes.hiResFlac)

        val lossless = PlaybackTransitionMath.flagsForChoice(AudioFormatChoice.LOSSLESS_FLAC)
        assertTrue(lossless.preferFlac && !lossless.hiResFlac)

        val opus = PlaybackTransitionMath.flagsForChoice(AudioFormatChoice.OPUS)
        assertFalse(opus.preferFlac)
        assertTrue(opus.preferOpus)

        val aac = PlaybackTransitionMath.flagsForChoice(AudioFormatChoice.AAC)
        assertFalse(aac.preferFlac)
        assertFalse(aac.preferOpus)
    }

    @Test
    fun midSongResumePosition_preservesExactTimestampAndClampsNearEnd() {
        // Switching at 1:23.450 resumes at exact 83_450ms (never 0)
        assertEquals(
            83_450L,
            PlaybackTransitionMath.computeMidSongResumeMs(
                livePlayerPositionMs = 83_450L,
                fallbackStatePositionMs = 80_000L,
                targetDurationMs = 210_000L
            )
        )
        // Falls back to state position if live player reports 0 during transient buffer
        assertEquals(
            64_200L,
            PlaybackTransitionMath.computeMidSongResumeMs(
                livePlayerPositionMs = 0L,
                fallbackStatePositionMs = 64_200L,
                targetDurationMs = 210_000L
            )
        )
        // Clamps safely 1 second before track end to avoid instant STATE_ENDED skip
        assertEquals(
            209_000L,
            PlaybackTransitionMath.computeMidSongResumeMs(
                livePlayerPositionMs = 209_900L,
                fallbackStatePositionMs = 209_500L,
                targetDurationMs = 210_000L
            )
        )
    }

    @Test
    fun volumeRampSteps_fadeSmoothlyWithoutNegativeOrOvershoot() {
        val outStart = PlaybackTransitionMath.volumeRampStep(0f, 0.8f, fadeIn = false)
        val outMid = PlaybackTransitionMath.volumeRampStep(0.5f, 0.8f, fadeIn = false)
        val outEnd = PlaybackTransitionMath.volumeRampStep(1f, 0.8f, fadeIn = false)
        assertEquals(0.8f, outStart, 1e-4f)
        assertTrue(outMid in 0.05f..0.75f)
        assertEquals(0f, outEnd, 1e-4f)

        val inStart = PlaybackTransitionMath.volumeRampStep(0f, 0.9f, fadeIn = true)
        val inMid = PlaybackTransitionMath.volumeRampStep(0.5f, 0.9f, fadeIn = true)
        val inEnd = PlaybackTransitionMath.volumeRampStep(1f, 0.9f, fadeIn = true)
        assertEquals(0f, inStart, 1e-4f)
        assertTrue("ease-out fade-in rises quickly", inMid > 0.55f && inMid < 0.9f)
        assertEquals(0.9f, inEnd, 1e-4f)
    }

    @Test
    fun formatSwitchNotice_distinguishesSuccessGracefulFallbackAndDownscale() {
        val opusStream = fakeStream(isFlac = false, isOpus = true, sourceClient = "visionos")
        val flac16 = fakeStream(isFlac = true, bitDepth = 16, sampleRateHz = 44_100, isOpus = false, sourceClient = "monochrome_flac")
        val flac24 = fakeStream(isFlac = true, bitDepth = 24, sampleRateHz = 96_000, isOpus = false, sourceClient = "monochrome_hires")

        val fallbackMsg = PlaybackTransitionMath.buildFormatSwitchNotice(AudioFormatChoice.HI_RES_FLAC, opusStream)
        assertTrue(fallbackMsg.contains("FLAC unavailable", ignoreCase = true))
        assertTrue(fallbackMsg.contains("Opus", ignoreCase = true))

        val downscaleMsg = PlaybackTransitionMath.buildFormatSwitchNotice(AudioFormatChoice.HI_RES_FLAC, flac16)
        assertTrue(downscaleMsg.contains("24-bit unavailable", ignoreCase = true))
        assertTrue(downscaleMsg.contains("FLAC", ignoreCase = true))

        val hiresOk = PlaybackTransitionMath.buildFormatSwitchNotice(AudioFormatChoice.HI_RES_FLAC, flac24)
        assertTrue(hiresOk.startsWith("Switched to HI-RES FLAC"))

        val opusOk = PlaybackTransitionMath.buildFormatSwitchNotice(AudioFormatChoice.OPUS, opusStream)
        assertTrue(opusOk.startsWith("Switched to Opus"))
    }

    @Test
    fun shortFormatTag_labelsEveryAudioTypeForSearchAndPlayerBadges() {
        assertEquals("HI-RES FLAC", fakeStream(isFlac = true, bitDepth = 24, isOpus = false, sourceClient = "monochrome_hires").shortFormatTag)
        assertEquals("FLAC", fakeStream(isFlac = true, bitDepth = 16, isOpus = false, sourceClient = "monochrome_flac").shortFormatTag)
        assertEquals("OPUS", fakeStream(isFlac = false, isOpus = true).shortFormatTag)
        assertEquals("HLS AAC", fakeStream(isFlac = false, isOpus = false, isHls = true).shortFormatTag)
        assertEquals("AAC", fakeStream(isFlac = false, isOpus = false, isHls = false).shortFormatTag)
        assertEquals("OFFLINE", fakeStream(isFlac = false, isOpus = true, sourceClient = "offline_download").shortFormatTag)
    }
}
