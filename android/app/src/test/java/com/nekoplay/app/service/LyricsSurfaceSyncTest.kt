package com.nekoplay.app.service

import com.nekoplay.app.domain.LyricLine
import com.nekoplay.app.domain.LyricSource
import com.nekoplay.app.domain.LyricWord
import com.nekoplay.app.domain.LyricsBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSurfaceSyncTest {

    private val lineSource = LyricSource(
        provider = "lrclib",
        syncKind = "line",
        language = "en",
        lines = listOf(
            LyricLine(startMs = 5_000, durationMs = 4_000, text = "Needless to say I keep her in check", words = emptyList()),
            LyricLine(startMs = 10_000, durationMs = 4_000, text = "She was a bad-bad nevertheless", words = emptyList()),
            LyricLine(startMs = 15_000, durationMs = 4_000, text = "Callin' it quits now baby I'm a wreck", words = emptyList())
        )
    )

    private val wordSource = LyricSource(
        provider = "better_lyrics",
        syncKind = "word",
        language = "en",
        lines = listOf(
            LyricLine(
                startMs = 5_000,
                durationMs = 4_000,
                text = "Needless to say",
                words = listOf(LyricWord(5_000, 1_000, "Needless"))
            )
        )
    )

    private val unsyncedSource = LyricSource(
        provider = "ytm",
        syncKind = "unsynced",
        language = "en",
        lines = listOf(LyricLine(startMs = 0, durationMs = 0, text = "Plain static lyric", words = emptyList()))
    )

    @Test
    fun picksHighestPrecisionSyncedSourceAndIgnoresUnsynced() {
        val mixed = LyricsBundle("vid1", listOf(unsyncedSource, lineSource, wordSource))
        val best = LyricsSyncEngine.pickBestSyncedSource(mixed)
        assertNotNull(best)
        assertEquals("word", best!!.syncKind)

        val unsyncedOnly = LyricsBundle("vid2", listOf(unsyncedSource))
        assertNull(LyricsSyncEngine.pickBestSyncedSource(unsyncedOnly))
        assertNull(LyricsSyncEngine.pickBestSyncedSource(null))
    }

    @Test
    fun resolvesSynchronizedLinesTracksNextLineAndDeduplicatesSequence() {
        val bundle = LyricsBundle("vid1", listOf(lineSource))

        // Before first lyric (instrumental intro)
        val intro = LyricsSyncEngine.resolveActiveLyric("vid1", bundle, positionMs = 1_000L, isPlaying = true)
        assertTrue(intro.isSynced)
        assertNull(intro.currentLine)
        assertEquals("Needless to say I keep her in check", intro.nextLine)
        assertEquals(-1, intro.lineIndex)
        assertEquals(1L, intro.sequence)

        // First lyric active
        val first = LyricsSyncEngine.resolveActiveLyric("vid1", bundle, positionMs = 5_200L, isPlaying = true, previous = intro)
        assertEquals("Needless to say I keep her in check", first.currentLine)
        assertEquals("She was a bad-bad nevertheless", first.nextLine)
        assertEquals(0, first.lineIndex)
        assertEquals(2L, first.sequence)

        // Same line still active -> sequence does NOT advance (avoids redundant notification work)
        val sameLine = LyricsSyncEngine.resolveActiveLyric("vid1", bundle, positionMs = 7_500L, isPlaying = true, previous = first)
        assertEquals(0, sameLine.lineIndex)
        assertEquals(first.sequence, sameLine.sequence)

        // Second lyric active -> sequence advances cleanly
        val second = LyricsSyncEngine.resolveActiveLyric("vid1", bundle, positionMs = 10_200L, isPlaying = true, previous = sameLine)
        assertEquals("She was a bad-bad nevertheless", second.currentLine)
        assertEquals("Callin' it quits now baby I'm a wreck", second.nextLine)
        assertEquals(1, second.lineIndex)
        assertEquals(3L, second.sequence)

        // Track switch with missing lyrics degrades gracefully
        val nextTrack = LyricsSyncEngine.resolveActiveLyric("vid2", null, positionMs = 0L, isPlaying = true, previous = second)
        assertFalse(nextTrack.isSynced)
        assertNull(nextTrack.currentLine)
        assertNull(nextTrack.nextLine)
    }

    @Test
    fun formatsCapsuleAndNotificationLyricTextSafely() {
        val playing = LyricsSyncEngine.formatCapsuleText(
            lyricLine = "Needless to say I keep her in check",
            fallbackTitle = "Sunflower",
            isPlaying = true,
            maxChars = 20
        )
        assertTrue(playing.startsWith("♪ "))
        assertTrue(playing.endsWith("…"))
        assertTrue(playing.length <= 20)

        // Paused or missing lyrics fall back cleanly to track title
        assertEquals(
            "Sunflower",
            LyricsSyncEngine.formatCapsuleText("Needless to say", "Sunflower", isPlaying = false)
        )
        assertEquals(
            "Sunflower",
            LyricsSyncEngine.formatCapsuleText(null, "Sunflower", isPlaying = true)
        )

        val notif = LyricsSyncEngine.formatNotificationLyricSubText("She was a bad-bad nevertheless")
        assertEquals("♪ She was a bad-bad nevertheless", notif)
        assertNull(LyricsSyncEngine.formatNotificationLyricSubText("   "))
        assertNull(LyricsSyncEngine.formatNotificationLyricSubText(null))
    }
}
