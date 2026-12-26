package com.nekoplay.app.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningPartyTest {

    @Test
    fun generatesAndNormalizesRoomCodesAndInviteLinks() {
        val code = PartyProtocol.generateRoomCode()
        assertEquals(PartyProtocol.CODE_LEN, code.length)
        assertTrue(code.all { it in PartyProtocol.CODE_ALPHABET })

        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink(code))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink(code.lowercase()))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink("${code.take(3)}-${code.drop(3)}"))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink("JM$code"))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink(PartyProtocol.buildInviteLink(code)))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink("nekoplay://party/$code"))
        assertEquals(code, PartyProtocol.normalizeRoomCodeOrLink("https://aerimusic.app/jam/?c=$code"))

        // Rejects ambiguous characters (O, I, L, 0, 1) and invalid lengths
        assertNull(PartyProtocol.normalizeRoomCodeOrLink(""))
        assertNull(PartyProtocol.normalizeRoomCodeOrLink("ABC"))
        assertNull(PartyProtocol.normalizeRoomCodeOrLink("OOO111"))
        assertNull(PartyProtocol.normalizeRoomCodeOrLink("https://nekoplay.app/party?c=BAD"))
    }

    @Test
    fun enforcesEightParticipantCapAndSanitizesInputs() {
        assertEquals(8, PartyProtocol.MAX_PARTICIPANTS)
        assertTrue(PartyProtocol.canAcceptParticipant(0))
        assertTrue(PartyProtocol.canAcceptParticipant(7))
        assertFalse(PartyProtocol.canAcceptParticipant(8))
        assertFalse(PartyProtocol.canAcceptParticipant(12))

        assertEquals("Neko Listener", PartyProtocol.sanitizeDisplayName("   \u0000\u0007  "))
        assertEquals("Mochi", PartyProtocol.sanitizeDisplayName("  Mo\u0000chi  "))
        assertEquals(32, PartyProtocol.sanitizeDisplayName("A".repeat(80)).length)

        assertNull(PartyProtocol.sanitizeChatText("   \n\t\r  "))
        assertEquals("Hello party!", PartyProtocol.sanitizeChatText("Hello\nparty!\u0007"))
        assertEquals(280, PartyProtocol.sanitizeChatText("x".repeat(500))!!.length)
    }

    @Test
    fun validatesRelayUrlsSecurelyAndVideoIds() {
        assertEquals(PartyProtocol.DEFAULT_RELAY_URL, PartyProtocol.validateRelayUrl(""))
        assertEquals("wss://jam.aerimusic.app", PartyProtocol.validateRelayUrl("wss://jam.aerimusic.app/"))
        assertEquals("ws://127.0.0.1:8787", PartyProtocol.validateRelayUrl("ws://127.0.0.1:8787"))
        assertEquals("ws://localhost:8787", PartyProtocol.validateRelayUrl("ws://localhost:8787"))
        assertEquals("ws://192.168.1.42:8787", PartyProtocol.validateRelayUrl("ws://192.168.1.42:8787"))
        assertEquals("ws://10.0.2.2:8787", PartyProtocol.validateRelayUrl("ws://10.0.2.2:8787"))

        // Plaintext public ws:// and non-ws schemes must be rejected
        assertNull(PartyProtocol.validateRelayUrl("ws://public.example.com/jam"))
        assertNull(PartyProtocol.validateRelayUrl("https://jam.aerimusic.app"))
        assertNull(PartyProtocol.validateRelayUrl("javascript:alert(1)"))

        assertTrue(PartyProtocol.isValidYouTubeVideoId("ApXoWvfEYVU"))
        assertFalse(PartyProtocol.isValidYouTubeVideoId("mono:123456"))
        assertFalse(PartyProtocol.isValidYouTubeVideoId("short"))
    }

    @Test
    fun syncMathCompensatesClockOffsetDriftAndReconnectBackoff() {
        // Client clock is 500ms behind server clock; RTT is 100ms
        val offset = PartySyncMath.computeClockOffsetMs(
            clientSendMs = 1_000L,
            clientRecvMs = 1_100L,
            serverMs = 1_550L
        )
        assertEquals(500L, offset)

        // Playing track: host reported 20_000ms at serverTs 10_000ms; now is client 12_500ms (server 13_000ms) -> 23_000ms
        val targetPlaying = PartySyncMath.computeTargetPositionMs(
            reportedPosMs = 20_000L,
            reportedServerTsMs = 10_000L,
            isPlaying = true,
            clockOffsetMs = offset,
            nowClientMs = 12_500L,
            maxDurationMs = 180_000L
        )
        assertEquals(23_000L, targetPlaying)

        // Paused track does not advance playhead
        val targetPaused = PartySyncMath.computeTargetPositionMs(
            reportedPosMs = 20_000L,
            reportedServerTsMs = 10_000L,
            isPlaying = false,
            clockOffsetMs = offset,
            nowClientMs = 18_500L,
            maxDurationMs = 180_000L
        )
        assertEquals(20_000L, targetPaused)

        // Drift threshold check (1_800ms)
        assertFalse(PartySyncMath.needsSeekCorrection(localPosMs = 22_000L, targetPosMs = 23_000L))
        assertTrue(PartySyncMath.needsSeekCorrection(localPosMs = 20_500L, targetPosMs = 23_000L))

        // Exponential backoff capped at 15s
        assertEquals(1_000L, PartySyncMath.reconnectBackoffMs(1))
        assertEquals(2_000L, PartySyncMath.reconnectBackoffMs(2))
        assertEquals(4_000L, PartySyncMath.reconnectBackoffMs(3))
        assertEquals(8_000L, PartySyncMath.reconnectBackoffMs(4))
        assertEquals(15_000L, PartySyncMath.reconnectBackoffMs(5))
        assertEquals(15_000L, PartySyncMath.reconnectBackoffMs(10))
        assertNotNull(PartyProtocol.buildInviteLink("NEK023"))
    }
}
