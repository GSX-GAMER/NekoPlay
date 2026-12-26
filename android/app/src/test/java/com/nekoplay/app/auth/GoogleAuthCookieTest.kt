package com.nekoplay.app.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleAuthCookieTest {

    @Test
    fun musicYouTubeTakesPrecedenceAndNeverMergesExternalOrigins() {
        val ytRoot = "PREF=tz=Asia.Kolkata; SAPISID=yt_root_sap; SID=yt_sid_1"
        val ytWww = "LOGIN_INFO=yt_login_info; SAPISID=yt_www_sap"
        val ytm = "SAPISID=ytm_sap_final; __Secure-3PAPISID=ytm_3p; __Secure-3PSID=ytm_3psid"

        val merged = mergeYouTubeCookieStrings(listOf(ytRoot, ytWww, ytm))
        assertTrue(merged.contains("SAPISID=ytm_sap_final"))
        assertTrue(merged.contains("SID=yt_sid_1"))
        assertTrue(merged.contains("LOGIN_INFO=yt_login_info"))
        assertTrue(merged.contains("__Secure-3PAPISID=ytm_3p"))
        assertFalse(merged.contains("yt_root_sap"))
        assertFalse(merged.contains("yt_www_sap"))
        assertTrue(hasCompleteYouTubeAuthCookie(merged))
    }

    @Test
    fun sanitizeImportedCookieHeaderStripsPrefixAndDeduplicates() {
        val raw = "Cookie: SAPISID=old; SID=sid123; SAPISID=fresh; EMPTY="
        val sanitized = sanitizeImportedCookieHeader(raw)
        assertEquals("SAPISID=fresh; SID=sid123", sanitized)
        assertTrue(hasCompleteYouTubeAuthCookie(sanitized))
    }

    @Test
    fun onlyMusicYouTubeOriginTriggersAutoCapture() {
        assertTrue(isYouTubeMusicOrigin("https://music.youtube.com/"))
        assertTrue(isYouTubeMusicOrigin("https://music.youtube.com/?hl=en"))
        assertFalse(isYouTubeMusicOrigin("https://accounts.google.com/ServiceLogin"))
        assertFalse(isYouTubeMusicOrigin("https://accounts.youtube.com/accounts/SetSID"))
        assertFalse(isYouTubeMusicOrigin("https://m.youtube.com/"))
        assertFalse(isYouTubeMusicOrigin(null))
    }

    @Test
    fun googleAccountManagementPagesTriggerYouTubeMusicHandoff() {
        assertTrue(isGoogleAccountManagementUrl("https://myaccount.google.com/"))
        assertTrue(isGoogleAccountManagementUrl("https://myaccount.google.com/?utm_source=sign_in_no_continue"))
        assertTrue(isGoogleAccountManagementUrl("https://accounts.google.com/ManageAccount"))
        assertFalse(isGoogleAccountManagementUrl("https://accounts.google.com/v3/signin/identifier"))
        assertFalse(isGoogleAccountManagementUrl("https://accounts.google.com/ServiceLogin?service=youtube"))
        assertFalse(isGoogleAccountManagementUrl("https://music.youtube.com/"))
    }

    @Test
    fun nonMusicYouTubeLandingTriggersRedirectNotDuringSignInHandoff() {
        assertTrue(isYouTubeHomeNonMusic("https://m.youtube.com/"))
        assertTrue(isYouTubeHomeNonMusic("https://www.youtube.com/"))
        assertFalse(isYouTubeHomeNonMusic("https://www.youtube.com/signin?action_handle_signin=true"))
        assertFalse(isYouTubeHomeNonMusic("https://music.youtube.com/"))
    }
}
