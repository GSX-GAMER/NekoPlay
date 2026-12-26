package com.nekoplay.app.service

import com.nekoplay.app.auth.MonochromeSessionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OriginIslandHelperTest {

    @Before
    fun setUp() {
        OriginIslandHelper.resetLifecycle()
    }

    @Test
    fun detectsVivoAndIqooCaseInsensitively() {
        assertEquals(OemCapsulePlatform.VIVO_ORIGIN_ISLAND, OriginIslandHelper.detectPlatform("vivo", "vivo"))
        assertEquals(OemCapsulePlatform.VIVO_ORIGIN_ISLAND, OriginIslandHelper.detectPlatform("VIVO", "iQOO"))
        assertEquals(OemCapsulePlatform.VIVO_ORIGIN_ISLAND, OriginIslandHelper.detectPlatform("iQOO", "iqoo"))
        assertTrue(OriginIslandHelper.isVivoOrIqoo("Vivo", "V2324A"))
        assertFalse(OriginIslandHelper.isOplusFamily("Vivo", "iQOO"))
    }

    @Test
    fun detectsOppoRealmeAndOnePlusCleanly() {
        assertEquals(OemCapsulePlatform.OPPO_FLUID_CLOUD, OriginIslandHelper.detectPlatform("OPPO", "OPPO"))
        assertEquals(OemCapsulePlatform.REALME_LIVE_ALERTS, OriginIslandHelper.detectPlatform("realme", "realme"))
        assertEquals(OemCapsulePlatform.REALME_LIVE_ALERTS, OriginIslandHelper.detectPlatform("OPPO", "realme"))
        assertEquals(OemCapsulePlatform.ONEPLUS_LIVE_ALERTS, OriginIslandHelper.detectPlatform("OnePlus", "OnePlus"))
        assertTrue(OriginIslandHelper.isOplusFamily("OPPO", "OPPO"))
        assertTrue(OriginIslandHelper.isOplusFamily("realme", "realme"))
        assertTrue(OriginIslandHelper.isOplusFamily("OnePlus", "OnePlus"))
        assertFalse(OriginIslandHelper.isVivoOrIqoo("OnePlus", "OnePlus"))
    }

    @Test
    fun fallsBackToStandardAndroidOnOtherOems() {
        assertEquals(OemCapsulePlatform.STANDARD_ANDROID, OriginIslandHelper.detectPlatform("Google", "google"))
        assertEquals(OemCapsulePlatform.STANDARD_ANDROID, OriginIslandHelper.detectPlatform("samsung", "samsung"))
        assertEquals(OemCapsulePlatform.STANDARD_ANDROID, OriginIslandHelper.detectPlatform("Xiaomi", "Redmi"))
        assertFalse(OriginIslandHelper.isVivoOrIqoo("Google", "Pixel"))
        assertFalse(OriginIslandHelper.isOplusFamily("samsung", "Galaxy"))
    }

    @Test
    fun vivoOriginIslandLifecycleFollowsCreateUpdateEnd() {
        assertEquals(OriginIslandOperation.CREATE, OriginIslandHelper.nextVivoOperation("track_1", ending = false))
        assertEquals(OriginIslandOperation.UPDATE, OriginIslandHelper.nextVivoOperation("track_1", ending = false))
        assertEquals(OriginIslandOperation.UPDATE, OriginIslandHelper.nextVivoOperation("track_2", ending = false))
        assertEquals(OriginIslandOperation.END, OriginIslandHelper.nextVivoOperation("track_2", ending = true))
        // After END, the next track starts cleanly with CREATE again.
        assertEquals(OriginIslandOperation.CREATE, OriginIslandHelper.nextVivoOperation("track_3", ending = false))
    }

    @Test
    fun allowlistedCapsulePackagesRecognizedCorrectly() {
        assertTrue(OriginIslandHelper.isAllowlistedCapsulePackage("com.apple.android.music"))
        assertTrue(OriginIslandHelper.isAllowlistedCapsulePackage("org.videolan.vlc"))
        assertTrue(OriginIslandHelper.isAllowlistedCapsulePackage("com.spotify.music"))
        assertFalse(OriginIslandHelper.isAllowlistedCapsulePackage("com.nekoplay.app"))
        assertFalse(OriginIslandHelper.isAllowlistedCapsulePackage("com.nekoplay.app.debug"))
    }

    @Test
    fun monochromeSessionParserNormalizesMillisAndRejectsExpired() {
        val now = 1_700_000_000L
        // Double-encoded JS string from WebView.evaluateJavascript with millisecond expiry
        val jsReturned = "\"{\\\"session\\\":\\\"tok_abc123\\\",\\\"expires\\\":1700003600000}\""
        val normalized = MonochromeSessionHelper.parseAndNormalizeSessionJson(jsReturned, nowSecs = now)
        assertNotNull(normalized)
        assertTrue(normalized!!.contains("\"session\":\"tok_abc123\""))
        assertTrue(normalized.contains("\"expires\":1700003600"))

        // Expired token is rejected
        val expired = "{\"session\":\"old_tok\",\"expires\":1699999000}"
        assertNull(MonochromeSessionHelper.parseAndNormalizeSessionJson(expired, nowSecs = now))

        // Null / empty JS values are rejected
        assertNull(MonochromeSessionHelper.parseAndNormalizeSessionJson("null", nowSecs = now))
        assertNull(MonochromeSessionHelper.parseAndNormalizeSessionJson("", nowSecs = now))
    }
}
