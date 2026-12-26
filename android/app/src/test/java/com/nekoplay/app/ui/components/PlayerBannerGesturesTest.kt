package com.nekoplay.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBannerGesturesTest {

    @Test
    fun bannerSizeScalesResponsivelyAndStaysModestlyLargerThanOld284DpOnPhones() {
        val compact = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 360f, screenHeightDp = 640f)
        assertTrue("Compact banner should fit cleanly within bounds: $compact", compact in 232f..260f)

        val standardPhone = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 390f, screenHeightDp = 844f)
        assertTrue(
            "Standard phone banner ($standardPhone) should be modestly larger than 284dp and <= 344dp",
            standardPhone > 300f && standardPhone <= PlayerBannerMath.MAX_BANNER_DP
        )

        val tallPhone = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 411f, screenHeightDp = 914f)
        assertEquals(PlayerBannerMath.MAX_BANNER_DP, tallPhone, 0.01f)

        val tablet = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 840f, screenHeightDp = 1280f)
        assertEquals(PlayerBannerMath.MAX_BANNER_DP, tablet, 0.01f)

        val tiny = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 280f, screenHeightDp = 500f)
        assertEquals(PlayerBannerMath.MIN_BANNER_DP, tiny, 0.01f)

        val invalid = PlayerBannerMath.computeBannerSizeDp(screenWidthDp = 0f, screenHeightDp = -10f)
        assertEquals(316f, invalid, 0.01f)
    }

    @Test
    fun doubleTapZonesClassifyLeftCenterAndRightAccurately() {
        val width = 300f
        assertEquals(BannerTapZone.LEFT, PlayerBannerMath.classifyDoubleTapZone(0f, width))
        assertEquals(BannerTapZone.LEFT, PlayerBannerMath.classifyDoubleTapZone(98f, width))
        assertEquals(BannerTapZone.CENTER, PlayerBannerMath.classifyDoubleTapZone(100f, width))
        assertEquals(BannerTapZone.CENTER, PlayerBannerMath.classifyDoubleTapZone(150f, width))
        assertEquals(BannerTapZone.CENTER, PlayerBannerMath.classifyDoubleTapZone(200f, width))
        assertEquals(BannerTapZone.RIGHT, PlayerBannerMath.classifyDoubleTapZone(205f, width))
        assertEquals(BannerTapZone.RIGHT, PlayerBannerMath.classifyDoubleTapZone(300f, width))

        // Out-of-bounds and zero-width guards
        assertEquals(BannerTapZone.LEFT, PlayerBannerMath.classifyDoubleTapZone(-25f, width))
        assertEquals(BannerTapZone.RIGHT, PlayerBannerMath.classifyDoubleTapZone(450f, width))
        assertEquals(BannerTapZone.CENTER, PlayerBannerMath.classifyDoubleTapZone(50f, 0f))
    }

    @Test
    fun doubleTapActionsMapTo5SecondSeekAndPlayPauseToggle() {
        assertEquals(BannerDoubleTapAction.SEEK_BACK_5S, PlayerBannerMath.actionForZone(BannerTapZone.LEFT))
        assertEquals(-5_000L, BannerDoubleTapAction.SEEK_BACK_5S.seekDeltaMs)

        assertEquals(BannerDoubleTapAction.TOGGLE_PLAY_PAUSE, PlayerBannerMath.actionForZone(BannerTapZone.CENTER))
        assertEquals(0L, BannerDoubleTapAction.TOGGLE_PLAY_PAUSE.seekDeltaMs)

        assertEquals(BannerDoubleTapAction.SEEK_FORWARD_5S, PlayerBannerMath.actionForZone(BannerTapZone.RIGHT))
        assertEquals(5_000L, BannerDoubleTapAction.SEEK_FORWARD_5S.seekDeltaMs)
        assertEquals(5_000L, PlayerBannerMath.DOUBLE_TAP_SEEK_MS)
    }
}
