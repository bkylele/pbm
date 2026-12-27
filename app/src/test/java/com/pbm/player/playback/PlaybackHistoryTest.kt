package com.pbm.player.playback

import android.net.Uri
import com.pbm.player.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Play history keeps its newest visits only, however long the app plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackHistoryTest {
    private fun visit(n: Int) = HistoryVisit("history:$n", "entry:$n", Track("song-$n", Uri.parse("file:///$n.mp3"), "Song $n"))

    @Test
    fun aLongSessionKeepsOnlyTheNewestVisits() {
        var history = HistorySnapshot()
        repeat(3_000) { history = history.append(visit(it)) }
        assertTrue("${history.size} visits", history.size in (MAX_HISTORY_VISITS - 32)..MAX_HISTORY_VISITS)
        // The newest visits are kept, in order; the oldest went.
        assertEquals("history:2999", history.last().entryId)
        assertEquals((3_000 - history.size until 3_000).map { "history:$it" }, history.map { it.entryId })
    }

    @Test
    fun rewindingAcrossHistoryBlocksKeepsEarlierSnapshotsReadable() {
        val history = PlaybackHistory()
        repeat(70) { index -> history.remember(visit(index % 3).track.toMediaItem(), index) }
        val original = history.visits.value
        val replay = history.rewind(original[32].entryId)
        assertEquals(original.drop(32), replay)
        assertEquals(original.take(32), history.visits.value)

        history.remember(visit(0).track.toMediaItem(), 0)
        assertEquals(33, history.visits.value.size)
        assertEquals(original[32].entryId, replay!!.first().entryId)
        assertEquals(70, original.rows.size)
    }

    @Test
    fun aSavedOrEditedHistoryIsCappedToo() {
        val snapshot = HistorySnapshot.of(List(5_000) { visit(it) })
        assertEquals(MAX_HISTORY_VISITS, snapshot.size)
        assertEquals("history:4999", snapshot.last().entryId)
        assertEquals("history:${5_000 - MAX_HISTORY_VISITS}", snapshot.first().entryId)
    }
}
