package com.pbm.player.ui.components

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeFormatTest {

    private data class Case(val name: String, val ms: Long, val text: String)

    @Test
    fun durationsReadAsMinutesAndSecondsWithHoursWhenThereAreAny() {
        listOf(
            Case("zero", 0, "0:00"),
            Case("seconds", 5_000, "0:05"),
            Case("minutes and seconds", 65_000, "1:05"),
            Case("part of a second is dropped", 599_999, "9:59"),
            Case("exactly one hour", 3_600_000, "1:00:00"),
            Case("hours, minutes and seconds", 3_725_000, "1:02:05"),
            Case("a negative time", -1, "0:00"),
            Case("the most negative time", Long.MIN_VALUE, "0:00"),
        ).forEach { assertEquals(it.name, it.text, formatDuration(it.ms)) }
    }

    @Test
    fun theTextOfAnyTimeReadsBackAsTheSameSecond() {
        val random = Random(1)
        repeat(10_000) {
            // Mostly the lengths of songs, some far longer.
            val ms = random.nextLong(if (it % 10 == 0) 1_000_000_000L else 4_000_000L)
            val text = formatDuration(ms)
            assertTrue("$ms ms is $text", Regex("""[1-5]?\d:[0-5]\d|[1-9]\d*:[0-5]\d:[0-5]\d""").matches(text))
            assertEquals("$ms ms is $text", ms / 1_000, text.split(':').fold(0L) { total, part -> total * 60 + part.toLong() })
        }
    }
}
