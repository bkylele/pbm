package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.pbm.player.data.Track
import com.pbm.player.ui.CompositionCounter
import com.pbm.player.ui.theme.PbmTheme
import java.lang.management.ManagementFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What song rows cost while scrolling through a list: every composable the list runs for a row is
 * counted, and the main thread's allocations and time are printed for comparison across changes.
 * The count per row is the same for any length of list, so a few screens of rows are enough.
 * Only the playing row may set up the "now playing" animations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TrackRowCostTest {
    @get:Rule
    val compose = createComposeRule()

    private val counter = CompositionCounter()
    private val tracks = List(SONG_COUNT) { n ->
        Track("song$n", Uri.parse("content://test/$n"), "Song $n", "Artist ${n % 100}", "Album ${n % 300}", 180_000)
    }

    @Test
    fun scrollingThroughTheSongsAnimatesOnlyThePlayingRow() {
        lateinit var list: LazyListState
        compose.setContent {
            counter.Install()
            list = rememberLazyListState()
            PbmTheme {
                LazyColumn(state = list) {
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(track = track, isCurrent = track.id == PLAYING, onClick = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        val rowHeight = list.layoutInfo.visibleItemsInfo.first().size.toFloat()
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

        counter.reset()
        val bytesBefore = threads.currentThreadAllocatedBytes
        val start = System.nanoTime()
        while (list.canScrollForward) {
            compose.runOnIdle { list.dispatchRawDelta(rowHeight * ROWS_PER_STEP) }
            compose.waitForIdle()
        }
        val bytes = threads.currentThreadAllocatedBytes - bytesBefore
        val ms = (System.nanoTime() - start) / 1_000_000
        val rows = counter["TrackRowKt.TrackRow"]
        val perRow = counter.sum { true }.toDouble() / rows
        println(
            "Scrolling through $SONG_COUNT songs: $rows rows composed, ${bytes / rows} bytes allocated and " +
                "${"%.3f".format(ms.toDouble() / rows)} ms per row ($ms ms in all), " +
                "${"%.2f".format(perRow)} composable functions per row; " +
                "compositions: ${counter.top(30)}",
        )

        assertTrue(rows >= SONG_COUNT - 20)
        assertEquals("rows with a now playing mark", 1, counter["AnimatedVisibilityKt.AnimatedVisibility"])
        // With Material's clickable ListItem and its animations in every row it was 66.
        assertTrue("$perRow composable functions per row", perRow <= MAX_COMPOSABLES_PER_ROW)
    }

    private companion object {
        const val SONG_COUNT = 300
        const val ROWS_PER_STEP = 7
        /** Far enough down that its row is composed by the scrolling, and so counted. */
        const val PLAYING = "song150"
        const val MAX_COMPOSABLES_PER_ROW = 31.0 // 30.4 now: one more per row fails.
    }
}
