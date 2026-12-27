package com.pbm.player.ui.player

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.QueueSection
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The queue's "Back to now playing" button, with a queue as long as a large library. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class QueueReturnButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val long = PlayerUiState(
        currentEntryId = "context:current",
        currentTrackId = "current",
        title = "Current song",
        playbackHistory = List(200) { QueueEntry("history:$it", "played:$it", "Played $it", null) },
        upcomingContext = List(3_000) { QueueEntry("context:$it", "next:$it", "Next $it", null) },
    )

    private val list get() = compose.onNodeWithTag(QUEUE_LIST_TAG)
    private val button get() = compose.onNodeWithText("Back to now playing")

    @Test
    fun popsUpOnceTheCurrentSongIsScrolledAwayAndReturnsToIt() = returnsFromBelow(embedded = false)

    @Test
    fun worksInTheEmbeddedQueueToo() = returnsFromBelow(embedded = true)

    private fun returnsFromBelow(embedded: Boolean) {
        show(embedded) { long }
        compose.onNodeWithText("Current song").assertIsDisplayed()
        button.assertDoesNotExist()

        list.scrollTo("context:2999")
        button.assertIsDisplayed().assertHasClickAction()
        val gap = list.getBoundsInRoot().bottom - button.getBoundsInRoot().bottom
        assertTrue("$gap above the bottom of the list", gap in 0.dp..24.dp)

        button.performClick()
        compose.onNodeWithText("Current song").assertIsDisplayed()
        button.assertDoesNotExist()
    }

    @Test
    fun returnsFromThePlayedSongsAboveToo() {
        show { long }
        list.scrollTo("history:0")
        button.assertIsDisplayed().performClick()
        compose.onNodeWithText("Current song").assertIsDisplayed()
        button.assertDoesNotExist()
    }

    @Test
    fun hidesWhenScrollingBackByHand() {
        show { long }
        list.scrollTo("context:40")
        button.assertIsDisplayed()
        list.scrollTo("current") // The current song's row.
        button.assertDoesNotExist()
    }

    @Test
    fun staysAwayWhenEverythingFitsOrNothingPlays() {
        var state by mutableStateOf(long.copy(playbackHistory = long.playbackHistory.take(2), upcomingContext = long.upcomingContext.take(3)))
        show { state }
        list.performTouchInput { swipeUp() }
        button.assertDoesNotExist()

        state = PlayerUiState(upcomingContext = long.upcomingContext)
        compose.onNodeWithText("Current song").assertDoesNotExist()
        list.scrollTo("context:100")
        button.assertDoesNotExist()
    }

    @Test
    fun theLastSongCanBeScrolledClearOfTheButton() {
        show { long }
        list.scrollTo("context:2999")
        list.performTouchInput { swipeUp() }
        val lastRow = compose.onNodeWithText("Next 2999").assertIsDisplayed().getBoundsInRoot()
        val button = button.assertIsDisplayed().getBoundsInRoot()
        assertTrue("last row ends at ${lastRow.bottom}, the button starts at ${button.top}", lastRow.bottom <= button.top)
    }

    @Test
    fun aQueueThatFitsGetsNoEmptyRoomForTheButton() {
        val short = long.copy(playbackHistory = emptyList(), upcomingContext = long.upcomingContext.take(2))
        show { short }
        val lastRow = compose.onNodeWithTag(queueHandleTag("context:1"), useUnmergedTree = true).getBoundsInRoot()
        val room = list.getBoundsInRoot().bottom - lastRow.bottom
        assertTrue("$room below the last row", room < 8.dp)
    }

    @Test
    fun getsOutOfTheWayOfAHeldRow() {
        show { long }
        list.scrollTo("context:40")
        button.assertIsDisplayed()
        val listBounds = list.fetchSemanticsNode().boundsInRoot
        val handle = compose.onNodeWithTag(queueHandleTag("context:40"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(handle - listBounds.topLeft) }
            compose.mainClock.advanceTimeBy(500)
            button.assertDoesNotExist()
            list.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        button.assertIsDisplayed()
    }

    @Test
    fun followsTheSongThatPlaysNext() {
        var state by mutableStateOf(long)
        show { state }
        list.scrollTo("context:40")
        state = long.copy(
            currentEntryId = "context:0",
            currentTrackId = "next:0",
            title = "Next 0",
            playbackHistory = long.playbackHistory + QueueEntry("history:current", "current", "Current song", null),
            upcomingContext = long.upcomingContext.drop(1),
        )
        button.assertIsDisplayed().performClick()
        compose.onNodeWithText("Next 0").assertIsDisplayed()
        button.assertDoesNotExist()
    }

    @Test
    fun comingAndGoingRebuildsNoRows() {
        show { long }
        // The heading (36 dp) and a third of the current song's row (56 dp) are scrolled away.
        list.scrollBy(55.dp)
        button.assertDoesNotExist()
        val counter = RecompositionCounter()
        counter.install()
        try {
            compose.waitForIdle()
            counter.reset()
            list.scrollBy(16.dp)
            button.assertIsDisplayed()
            list.scrollBy((-16).dp)
            button.assertDoesNotExist()
        } finally {
            counter.uninstall()
        }
        // At most the one row that scrolls into view at the bottom is composed.
        val rows = counter.count("com.pbm.player.ui.player.QueueRow")
        assertTrue("$rows rows\n${counter.summary()}", rows <= 1)
        // The button itself runs when it comes or goes, not with every frame.
        val runs = counter.count("com.pbm.player.ui.player.QueueReturnButton")
        assertTrue("$runs runs\n${counter.summary()}", runs in 1..4)
    }

    @Test
    fun aRowIsOnScreenWhileHalfOfItShows() {
        fun place(offset: Int, vararg others: Row) =
            Layout(listOf(*others, Row("current", null, offset)).sortedBy { it.offset }).currentSongPlace("current")
        assertEquals(CurrentSongPlace.OnScreen, place(offset = 0))
        assertEquals(CurrentSongPlace.OnScreen, place(offset = -50))
        assertEquals(CurrentSongPlace.Above, place(offset = -51))
        assertEquals(CurrentSongPlace.OnScreen, place(offset = 950, Row("p", QueueSection.Played, 850)))
        assertEquals(CurrentSongPlace.Below, place(offset = 951, Row("p", QueueSection.Played, 851)))
    }

    @Test
    fun theRowsOnScreenTellWhereTheCurrentSongIs() {
        fun place(vararg rows: Row) = Layout(rows.toList()).currentSongPlace("current")
        assertEquals(CurrentSongPlace.Below, place(Row("history_header", QueueSection.Played, 0), Row("p", QueueSection.Played, 100)))
        assertEquals(CurrentSongPlace.Above, place(Row("q", QueueSection.UpNext, 0), Row("c", QueueSection.Playlist, 100)))
        assertEquals(CurrentSongPlace.Above, place(Row("c", QueueSection.Playlist, 0)))
        assertEquals("before the first layout", CurrentSongPlace.OnScreen, place())
    }

    private fun show(embedded: Boolean = true, state: () -> PlayerUiState) = compose.setContent {
        PbmTheme {
            Box(Modifier.height(700.dp)) { QueueSheet(state(), NoOpPlayerActions, embedded = embedded) {} }
        }
    }

    /** Jumps to the row with [key]. Looking for a row by its text would compose every row on the way. */
    private fun SemanticsNodeInteraction.scrollTo(key: String) {
        performScrollToKey(key)
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.scrollBy(distance: Dp) {
        val pixels = with(compose.density) { distance.toPx() }
        performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, pixels) }
        compose.waitForIdle()
    }

    private class Row(override val key: Any, override val contentType: Any?, override val offset: Int) : LazyListItemInfo {
        override val index = 0
        override val size = 100
    }

    private class Layout(override val visibleItemsInfo: List<Row>) : LazyListLayoutInfo {
        override val viewportStartOffset = 0
        override val viewportEndOffset = 1_000
        override val totalItemsCount = visibleItemsInfo.size
        override val orientation = Orientation.Vertical
    }
}
