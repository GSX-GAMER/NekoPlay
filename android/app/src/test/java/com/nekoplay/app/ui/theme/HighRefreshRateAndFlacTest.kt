package com.nekoplay.app.ui.theme

import com.nekoplay.app.domain.RefreshRateMode
import com.nekoplay.app.domain.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HighRefreshRateAndFlacTest {

    @Test
    fun autoMaxSelectsHighestNativeRefreshRateUpTo165HzPlus() {
        val modes = listOf(
            DisplayModeSpec(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 60f),
            DisplayModeSpec(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 90f),
            DisplayModeSpec(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 120f),
            DisplayModeSpec(modeId = 4, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 144f),
            DisplayModeSpec(modeId = 5, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 165f),
            // Non-native lower resolution mode at 240Hz must NOT override native resolution
            DisplayModeSpec(modeId = 6, physicalWidth = 720, physicalHeight = 1600, refreshRateHz = 240f)
        )
        val chosen = selectBestDisplayMode(modes, 1080, 2400, RefreshRateMode.AUTO_MAX)
        assertEquals(5, chosen?.modeId)
        assertEquals(165f, chosen?.refreshRateHz)
    }

    @Test
    fun batterySaverModeSelects60HzAtNativeResolution() {
        val modes = listOf(
            DisplayModeSpec(modeId = 1, physicalWidth = 1440, physicalHeight = 3120, refreshRateHz = 120f),
            DisplayModeSpec(modeId = 2, physicalWidth = 1440, physicalHeight = 3120, refreshRateHz = 60f),
            DisplayModeSpec(modeId = 3, physicalWidth = 1440, physicalHeight = 3120, refreshRateHz = 144f)
        )
        val chosen = selectBestDisplayMode(modes, 1440, 3120, RefreshRateMode.STANDARD_60)
        assertEquals(2, chosen?.modeId)
        assertEquals(60f, chosen?.refreshRateHz)
    }

    @Test
    fun emptyModesReturnsNullSafely() {
        assertNull(selectBestDisplayMode(emptyList(), 1080, 2400, RefreshRateMode.AUTO_MAX))
    }

    @Test
    fun streamSourceFormatsLosslessFlacAndHiResBadgesAccurately() {
        val hiRes = StreamSource(
            videoId = "mono:123",
            url = "file:///cache/123.mpd",
            isHls = false,
            isDash = true,
            isFlac = true,
            bitDepth = 24,
            sampleRateHz = 96_000,
            userAgent = "UA",
            mimeType = "application/dash+xml",
            durationMs = 200_000,
            contentLength = 0,
            loudnessDb = -6.2f,
            isOpus = false,
            itag = 0,
            bitrateBps = 2_800_000,
            sourceClient = "monochrome_hires"
        )
        assertEquals("HI-RES FLAC · 24-bit / 96 kHz", hiRes.qualityLabel)

        val cdFlac = hiRes.copy(
            isDash = false,
            bitDepth = 16,
            sampleRateHz = 44_100,
            mimeType = "audio/flac",
            sourceClient = "monochrome_flac"
        )
        assertEquals("FLAC · 16-bit / 44.1 kHz", cdFlac.qualityLabel)

        val opus = StreamSource(
            videoId = "yt1",
            url = "https://example.com/audio",
            isHls = false,
            userAgent = "UA",
            mimeType = "audio/webm",
            durationMs = 180_000,
            contentLength = 1000,
            loudnessDb = null,
            isOpus = true,
            itag = 251,
            bitrateBps = 134_000,
            sourceClient = "visionos"
        )
        assertEquals("Opus · 134 kbps", opus.qualityLabel)
    }
}
