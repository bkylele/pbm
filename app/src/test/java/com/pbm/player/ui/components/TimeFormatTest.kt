package com.pbm.player.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {

    @Test
    fun zeroIsZeroSeconds() {
        assertEquals("0:00", formatDuration(0))
    }

    @Test
    fun seconds() {
        assertEquals("0:05", formatDuration(5_000))
    }

    @Test
    fun minutesAndSeconds() {
        assertEquals("1:05", formatDuration(65_000))
    }

    @Test
    fun truncatesSubSecond() {
        assertEquals("9:59", formatDuration(599_999))
    }

    @Test
    fun exactlyOneHour() {
        assertEquals("1:00:00", formatDuration(3_600_000))
    }

    @Test
    fun hoursMinutesSeconds() {
        assertEquals("1:02:05", formatDuration(3_725_000))
    }

    @Test
    fun negativeCountsAsZero() {
        assertEquals("0:00", formatDuration(-1))
        assertEquals("0:00", formatDuration(Long.MIN_VALUE))
    }
}
