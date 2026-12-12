package com.pbm.player.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DateAddedTest {

    private fun track(id: String, added: Long) = Track(id, Uri.parse("content://docs/$id"), id, dateAddedMs = added)

    @Test
    fun knownSongsKeepTheirDateAndNewOnesGetNow() {
        val scanned = listOf(track("a", 900), track("b", 800), track("c", 700))
        val previous = listOf(track("a", 100), track("c", 300), track("gone", 5))
        val result = scanned.withDatesAddedFrom(previous, nowMs = 5_000)
        assertEquals(listOf(100L, 5_000L, 300L), result.map { it.dateAddedMs })
        assertEquals(listOf("a", "b", "c"), result.map { it.id })
    }

    @Test
    fun firstScanKeepsTheScannedDates() {
        val scanned = listOf(track("a", 900), track("b", 0))
        assertEquals(scanned, scanned.withDatesAddedFrom(emptyList(), nowMs = 5_000))
    }

    @Test
    fun aPreviousDateOfZeroIsUnknown() {
        val result = listOf(track("a", 900)).withDatesAddedFrom(listOf(track("a", 0), track("z", 1)), nowMs = 5_000)
        assertEquals(900L, result.single().dateAddedMs)
    }
}
