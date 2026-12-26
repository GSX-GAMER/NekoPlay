package com.nekoplay.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AeriAnimationsTest {

    @Test
    fun arriveStep_staggersSequentiallyAndCapsAtMaxSeq() {
        val (a0, r0) = AeriMotionMath.arriveStep(elapsedMs = 0L, seq = 0)
        assertEquals(0f, a0, 1e-4f)
        assertEquals(1f, r0, 1e-4f)

        val (a0AfterStep, _) = AeriMotionMath.arriveStep(elapsedMs = AeriMotionMath.ARRIVE_STEP_MS, seq = 0)
        val (a1AtStep, _) = AeriMotionMath.arriveStep(elapsedMs = AeriMotionMath.ARRIVE_STEP_MS, seq = 1)
        assertTrue("seq 0 should have started fading", a0AfterStep > 0f)
        assertEquals("seq 1 should just start at ARRIVE_STEP_MS", 0f, a1AtStep, 1e-4f)

        val (a0Done, r0Done) = AeriMotionMath.arriveStep(elapsedMs = AeriMotionMath.ARRIVE_FADE_MS.toLong(), seq = 0)
        assertEquals(1f, a0Done, 1e-4f)
        assertEquals(0f, r0Done, 1e-4f)

        // Seq 25 caps identically to ARRIVE_MAX_SEQ (14), matching `src/ui/arrive.rs`
        val capped = AeriMotionMath.arriveStep(elapsedMs = 800L, seq = AeriMotionMath.ARRIVE_MAX_SEQ)
        val beyond = AeriMotionMath.arriveStep(elapsedMs = 800L, seq = 25)
        assertEquals(capped.first, beyond.first, 1e-4f)
        assertEquals(capped.second, beyond.second, 1e-4f)
    }

    @Test
    fun easingCurves_matchBoundariesAndOvershoot() {
        assertEquals(0f, AeriMotionMath.easeOut(0f), 1e-4f)
        assertEquals(1f, AeriMotionMath.easeOut(1f), 1e-4f)
        assertEquals(0f, AeriMotionMath.easeInOut(0f), 1e-4f)
        assertEquals(0.5f, AeriMotionMath.easeInOut(0.5f), 1e-4f)
        assertEquals(1f, AeriMotionMath.easeInOut(1f), 1e-4f)
        assertEquals(0f, AeriMotionMath.easeOutQuint(0f), 1e-4f)
        assertEquals(1f, AeriMotionMath.easeOutQuint(1f), 1e-4f)
        assertTrue("easeOutBack overshoots past 1.0 mid-curve", AeriMotionMath.easeOutBack(0.7f) > 1.0f)
        assertEquals(1f, AeriMotionMath.easeOutBack(1f), 1e-4f)
    }

    @Test
    fun cubicBezierSolver_matchesCssEndpointsAndMonotonicity() {
        assertEquals(0f, AeriMotionMath.EASE.at(0f), 1e-4f)
        assertEquals(1f, AeriMotionMath.EASE.at(1f), 1e-4f)
        val mid = AeriMotionMath.EASE.at(0.5f)
        assertTrue("CSS ease(0.5) should exceed 0.5, got $mid", mid > 0.7f && mid < 0.9f)
        assertTrue(AeriMotionMath.SCROLL_EASE.at(0.3f) < AeriMotionMath.SCROLL_EASE.at(0.7f))
    }

    @Test
    fun equalizerBarAmplitudes_settleWhenPausedAndAnimateWhenPlaying() {
        val paused = AeriMotionMath.equalizerBarAmplitudes(timeSec = 3.5f, activeFactor = 0f)
        assertEquals(0.35f, paused[0], 1e-4f)
        assertEquals(0.60f, paused[1], 1e-4f)
        assertEquals(0.45f, paused[2], 1e-4f)

        val playingA = AeriMotionMath.equalizerBarAmplitudes(timeSec = 1.0f, activeFactor = 1f)
        val playingB = AeriMotionMath.equalizerBarAmplitudes(timeSec = 1.6f, activeFactor = 1f)
        assertTrue(playingA.all { it in 0.25f..1.05f })
        assertTrue("bars should oscillate over time when playing", playingA.indices.any { playingA[it] != playingB[it] })
    }

    @Test
    fun karaokeWordSweepAndGlow_followBetterLyricsFormula() {
        assertEquals(0f, AeriMotionMath.wordSweepProgress(elapsedMs = -10L, durationMs = 500L), 1e-4f)
        val startSweep = AeriMotionMath.wordSweepProgress(elapsedMs = 0L, durationMs = 500L)
        assertTrue("10% swipe lead starts > 0 at t=0", startSweep > 0f && startSweep < 0.2f)
        assertEquals(1f, AeriMotionMath.wordSweepProgress(elapsedMs = 1000L, durationMs = 500L), 1e-4f)

        val glowStart = AeriMotionMath.wordGlowFactor(elapsedMs = 0L, durationMs = 400L)
        val glowMid = AeriMotionMath.wordGlowFactor(elapsedMs = 600L, durationMs = 400L)
        val glowEnd = AeriMotionMath.wordGlowFactor(elapsedMs = 1500L, durationMs = 400L)
        assertEquals(1f, glowStart, 1e-4f)
        assertTrue(glowMid in 0.05f..0.95f)
        assertEquals(0f, glowEnd, 1e-4f)
    }

    @Test
    fun barVerticalSwipe_detectsSteepUpAndDownAndIgnoresSidewaysOrSlow() {
        assertEquals(-1, AeriMotionMath.detectBarVerticalSwipe(dxDp = 5f, dyDp = -80f, elapsedMs = 200L))
        assertEquals(1, AeriMotionMath.detectBarVerticalSwipe(dxDp = -5f, dyDp = 60f, elapsedMs = 200L))
        // Too sideways
        assertEquals(0, AeriMotionMath.detectBarVerticalSwipe(dxDp = 120f, dyDp = -50f, elapsedMs = 200L))
        // Too short
        assertEquals(0, AeriMotionMath.detectBarVerticalSwipe(dxDp = 0f, dyDp = -30f, elapsedMs = 200L))
        // Too slow (> 1s)
        assertEquals(0, AeriMotionMath.detectBarVerticalSwipe(dxDp = 0f, dyDp = -100f, elapsedMs = 1500L))
    }

    @Test
    fun neighborDepthStyle_sharpOnActiveAndSoftensWithDistance() {
        val (a0, b0) = AeriMotionMath.neighborDepthStyle(0)
        val (a1, b1) = AeriMotionMath.neighborDepthStyle(1)
        val (a3, b3) = AeriMotionMath.neighborDepthStyle(3)
        assertEquals(1.0f, a0, 1e-4f)
        assertEquals(0.0f, b0, 1e-4f)
        assertTrue(a0 > a1 && a1 > a3)
        assertTrue(b0 < b1 && b1 < b3)
    }

    @Test
    fun morphLoaderAndPanelMotion_stayBounded() {
        val r = AeriMotionMath.morphLoaderRadiusFactor(angleRad = 1.2f, timeSec = 2.4f)
        assertTrue("lobe radius factor stays within 0.65..1.0, got $r", r in 0.65f..1.0f)

        val (panelStart, artStart) = AeriMotionMath.panelMotionVisibility(0f, openingPanel = true)
        val (panelEnd, artEnd) = AeriMotionMath.panelMotionVisibility(1f, openingPanel = true)
        assertEquals(0f, panelStart, 1e-4f)
        assertEquals(1f, artStart, 1e-4f)
        assertEquals(1f, panelEnd, 1e-4f)
        assertEquals(0f, artEnd, 1e-4f)
    }
}
