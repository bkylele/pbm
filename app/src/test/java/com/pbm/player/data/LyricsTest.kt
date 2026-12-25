package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {
    private fun lines(text: String) = parseLyrics(text)!!.lines.map { it.startMs to it.text }

    @Test
    fun readsTimedLinesAndSkipsWhatDescribesTheFile() {
        val lyrics = parseLyrics("\uFEFF[ar:Someone]\r\n[ti: A Song]\r\n[length: 03:20]\r\n\r\n[00:01.50]First\r\n[01:02.345] Second \r\n[00:59]Third")!!
        assertTrue(lyrics.isSynced)
        assertEquals(
            listOf(1_500L to "First", 59_000L to "Third", 62_345L to "Second"),
            lyrics.lines.map { it.startMs to it.text },
        )
    }

    @Test
    fun aLineCanBeSungSeveralTimesAndLinesAtTheSameTimeBelongTogether() {
        assertEquals(
            listOf(1_000L to "Hello\nHallo", 5_000L to "", 9_000L to "Hello"),
            lines("[00:01.00][00:09.00]Hello\n[00:05.00]\n[00:01.00]Hallo"),
        )
    }

    @Test
    fun aPositiveOffsetShowsLinesEarlier() {
        assertEquals(listOf(0L to "a", 1_500L to "b"), lines("[offset:+500]\n[00:00.20]a\n[00:02.00]b"))
        assertEquals(listOf(2_500L to "b"), lines("[offset:-500]\n[00:02.00]b"))
    }

    @Test
    fun leavesOutTheTimesOfSingleWords() {
        assertEquals(listOf(1_000L to "One two"), lines("[00:01.00]<00:01.00>One <00:01.40>two"))
    }

    @Test
    fun plainTextKeepsItsLinesAndVerses() {
        val lyrics = parseLyrics("\n\nFirst line\nSecond line\n\n[Chorus]\nLa la\n\n")!!
        assertFalse(lyrics.isSynced)
        assertEquals(listOf("First line", "Second line", "", "[Chorus]", "La la"), lyrics.lines.map { it.text })
        assertEquals(-1, lyrics.lineAt(5_000))
    }

    @Test
    fun namesOfVersesAreNotTakenForWhatDescribesTheFile() {
        val lyrics = parseLyrics("[ti:A Song]\n[re:Some Editor]\n[Intro: Someone]\nLa la\n[Chorus: Someone & Another]\nNa na")!!
        assertEquals(listOf("[Intro: Someone]", "La la", "[Chorus: Someone & Another]", "Na na"), lyrics.lines.map { it.text })
    }

    @Test
    fun nothingButInfoOrEmptyLinesAreNoLyrics() {
        assertNull(parseLyrics(""))
        assertNull(parseLyrics(" \n\n"))
        assertNull(parseLyrics("[ar:Someone]\n[00:01.00]\n"))
    }

    @Test
    fun findsTheLineBeingSung() {
        val lyrics = parseLyrics("[00:01.00]a\n[00:03.00]b\n[00:06.00]c")!!
        assertEquals(listOf(-1, 0, 0, 1, 1, 2, 2), listOf(999L, 1_000L, 2_999L, 3_000L, 5_000L, 6_000L, 600_000L).map(lyrics::lineAt))
    }

    @Test
    fun readsTheUsualTextEncodings() {
        val text = "Grüße, señor"
        assertEquals(text, text.toByteArray().decodeText())
        assertEquals(text, text.toByteArray(charset("windows-1252")).decodeText())
        assertEquals(text, (byteArrayOf(-1, -2) + text.toByteArray(Charsets.UTF_16LE)).decodeText())
        assertEquals(text, (byteArrayOf(-2, -1) + text.toByteArray(Charsets.UTF_16BE)).decodeText())
    }
}
