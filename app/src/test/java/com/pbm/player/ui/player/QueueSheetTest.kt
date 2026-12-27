package com.pbm.player.ui.player

import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class QueueSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val earlier = QueueEntry("history:1", "first", "Earlier song", null)
    private val request = QueueEntry("manual:1", "request", "Queued song", null)
    private val later = QueueEntry("context:2", "second", "Later song", null)
    private val current = PlayerUiState(
        currentEntryId = "context:1",
        currentTrackId = "current",
        title = "Current song",
        playbackHistory = listOf(earlier),
    )

    @Test
    fun historyAndUpcomingRowsSelectSongsWhileTheHighlightedCurrentRowHasNoAction() {
        val selected = mutableListOf<String>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun skipToQueueEntry(entryId: String) { selected += entryId }
        }
        compose.setContent {
            PbmTheme { QueueSheet(current.copy(queued = listOf(request), upcomingContext = listOf(later)), actions) {} }
        }

        compose.onNodeWithText("Current song")
            .assertIsDisplayed()
            .assertHasNoClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Now playing"))

        val list = compose.onNodeWithTag(QUEUE_LIST_TAG)
        list.performScrollToNode(hasText("Earlier song"))
        compose.onNodeWithText("Earlier song").performClick()
        list.performScrollToNode(hasText("Queued song"))
        compose.onNodeWithText("Queued song").performClick()
        list.performScrollToNode(hasText("Later song"))
        compose.onNodeWithText("Later song").performClick()
        compose.runOnIdle { assertEquals(listOf(earlier.entryId, request.entryId, later.entryId), selected) }
    }

    @Test
    fun clearCanForgetHistoryEvenWhenThereAreNoManualRequests() {
        var state by mutableStateOf(current)
        var clears = 0
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun clearQueue() {
                clears++
                state = state.copy(playbackHistory = emptyList())
            }
        }
        compose.setContent { PbmTheme { QueueSheet(state, actions) {} } }

        compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToNode(hasText("Earlier song"))
        compose.onNodeWithText("Earlier song").assertIsDisplayed()
        compose.onNodeWithText("Clear").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertEquals(1, clears) }
        compose.onNodeWithText("Clear").assertIsNotEnabled()
        compose.onNodeWithText("Earlier song").assertDoesNotExist()
        compose.onNodeWithText("Current song").assertIsDisplayed()
    }

    @Test
    fun longPressSelectsRowsAcrossSectionsAndCanCancelMoveOrRemove() {
        val moved = mutableListOf<Set<String>>()
        val removed = mutableListOf<Set<String>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun skipToQueueEntry(entryId: String) = error("Selected row played $entryId")
            override fun moveQueueEntriesToEnd(entryIds: Set<String>) { moved += entryIds }
            override fun removeQueueEntries(entryIds: Set<String>) { removed += entryIds }
        }
        compose.setContent {
            PbmTheme { QueueSheet(current.copy(queued = listOf(request), upcomingContext = listOf(later)), actions) {} }
        }
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG)
        list.performScrollToNode(hasText(earlier.title))
        compose.onNodeWithText(earlier.title).performTouchInput { longClick() }
        compose.onNodeWithText(earlier.title).assertIsSelected()
        compose.onNodeWithText("Clear").assertDoesNotExist()
        list.performScrollToNode(hasText(later.title))
        compose.onNodeWithText(later.title).performClick().assertIsSelected()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithText("Current song").assertHasNoClickAction()
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        compose.onNodeWithText("Clear").assertIsDisplayed()

        compose.onNodeWithText(later.title).performTouchInput { longClick() }
        compose.onNodeWithText(request.title).performClick()
        compose.onNodeWithText("Move to end").performClick()
        compose.onNodeWithText("Clear").assertIsDisplayed()

        compose.onNodeWithText(later.title).performTouchInput { longClick() }
        compose.onNodeWithText(request.title).performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Clear").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(setOf(request.entryId, later.entryId)), moved)
            assertEquals(listOf(setOf(request.entryId, later.entryId)), removed)
        }
    }

    @Test
    fun historyAndContextRowsHaveWorkingRemoveButtons() {
        var state by mutableStateOf(current.copy(upcomingContext = listOf(later)))
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun removeQueueEntries(entryIds: Set<String>) {
                state = state.copy(
                    playbackHistory = state.playbackHistory.filterNot { it.entryId in entryIds },
                    upcomingContext = state.upcomingContext.filterNot { it.entryId in entryIds },
                )
            }
        }
        compose.setContent { PbmTheme { QueueSheet(state, actions) {} } }
        for (entry in listOf(earlier, later)) {
            compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToNode(hasText(entry.title))
            compose.onNode(hasContentDescription("Remove from queue") and hasAnyAncestor(hasText(entry.title)))
                .performClick()
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithText(entry.title).assertDoesNotExist()
        }
        compose.onNodeWithText("Current song").assertIsDisplayed()
    }

    @Test
    fun draggingAHistoryHandleReordersHistoryWithoutEnteringTheCurrentSection() {
        val moves = mutableListOf<Pair<String, String>>()
        val second = QueueEntry("history:2", "another", "Another played song", null)
        var state by mutableStateOf(current.copy(playbackHistory = listOf(earlier, second), queued = listOf(request)))
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveWithinSection(section: QueueSection, entryId: String, toEntryId: String) {
                assertEquals(QueueSection.Played, section)
                moves += entryId to toEntryId
                state = state.copy(playbackHistory = listOf(second, earlier))
            }
        }
        compose.setContent { PbmTheme { QueueSheet(state, actions) {} } }
        compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToNode(hasText(earlier.title))
        dragHandle(earlier, second.title)
        compose.runOnIdle { assertEquals(listOf(earlier.entryId to second.entryId), moves) }
        compose.onNodeWithText("Current song").assertHasNoClickAction()
    }

    @Test
    fun draggingCrossesCurrentToOtherSectionsAndCanTargetAnEmptySection() {
        data class Move(val id: String, val section: QueueSection, val anchor: String?)
        val moves = mutableListOf<Move>()
        var state by mutableStateOf(current.copy(upcomingContext = listOf(later)))
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) {
                moves += Move(entryId, section, anchorId)
                state = if (section == QueueSection.Playlist) {
                    state.copy(playbackHistory = emptyList(), upcomingContext = listOf(later, earlier))
                } else {
                    state.copy(queued = listOf(earlier), upcomingContext = listOf(later))
                }
            }
        }
        compose.setContent { PbmTheme { QueueSheet(state, actions) {} } }
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG)
        list.performScrollToNode(hasText(earlier.title))
        dragHandle(earlier, "Current song")
        compose.runOnIdle { assertEquals(emptyList<Move>(), moves) }

        dragHandle(earlier, later.title)
        compose.runOnIdle { assertEquals(listOf(Move(earlier.entryId, QueueSection.Playlist, later.entryId)), moves) }
        dragHandle(earlier, "Up next")
        compose.runOnIdle {
            assertEquals(Move(earlier.entryId, QueueSection.UpNext, null), moves.last())
        }
        compose.onNodeWithText("Current song").assertHasNoClickAction()
    }

    @Test
    fun swipesDefaultToBothQueueEndsOnEverySectionAndRespectRebinding() {
        val moved = mutableListOf<Pair<String, Boolean>>()
        val invoked = mutableListOf<Pair<String, PlayerGestureAction>>()
        var gestures by mutableStateOf(PlayerGestures())
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun queueEntry(entryId: String, atFront: Boolean) { moved += entryId to atFront }
        }
        compose.setContent {
            PbmTheme {
                QueueSheet(
                    current.copy(queued = listOf(request), upcomingContext = listOf(later)), actions, gestures,
                    onRowGesture = { entry, gesture -> invoked += entry.entryId to gesture },
                ) {}
            }
        }
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG)
        val entries = listOf(earlier, request, later, QueueEntry("context:1", "current", "Current song", null))
        for (entry in entries) {
            list.performScrollToNode(hasText(entry.title))
            compose.onNodeWithText(entry.title).performTouchInput { swipeLeft() }
            compose.onNodeWithText(entry.title).performTouchInput { swipeRight() }
        }
        compose.runOnIdle {
            assertEquals(entries.flatMap { listOf(it.entryId to false, it.entryId to true) }, moved)
            gestures = gestures.copy(queueSwipeLeft = PlayerGestureAction.SeekForwardTenSeconds, queueSwipeRight = PlayerGestureAction.None)
        }
        compose.onNodeWithText("Current song").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Current song").performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertEquals(listOf("context:1" to PlayerGestureAction.SeekForwardTenSeconds), invoked)
            assertEquals(8, moved.size)
        }
    }

    @Test
    fun draggingNearTheBottomOfAnEmbeddedQueueScrollsToLaterPlaylistRows() {
        val playlist = List(30) { QueueEntry("playlist:$it", "track:$it", "Playlist song $it", null) }
        val moves = mutableListOf<Triple<String, QueueSection, String?>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) {
                moves += Triple(entryId, section, anchorId)
            }
        }
        compose.setContent {
            PbmTheme {
                Box(Modifier.height(228.dp)) {
                    QueueSheet(current.copy(queued = listOf(request), upcomingContext = playlist), actions, embedded = true) {}
                }
            }
        }
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG)
        list.performScrollToNode(hasText(request.title))
        val handle = compose.onNodeWithTag(queueHandleTag(request.entryId), useUnmergedTree = true)
        val bounds = list.fetchSemanticsNode().boundsInRoot
        val grab = handle.fetchSemanticsNode().boundsInRoot.center - bounds.topLeft
        val distance = bounds.height - 6f - grab.y
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(grab) }
            compose.mainClock.advanceTimeBy(120)
            list.performTouchInput { moveBy(Offset(0f, distance)) }
            compose.mainClock.advanceTimeBy(840)
            list.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle {
            val move = moves.single()
            assertEquals(request.entryId, move.first)
            assertEquals(QueueSection.Playlist, move.second)
            assertTrue(playlist.indexOfFirst { it.entryId == move.third } >= 2)
        }
    }

    @Test
    fun aSongChangeDuringADragKeepsTheDragGoing() {
        val third = QueueEntry("context:3", "third", "Third song", null)
        val fourth = QueueEntry("context:4", "fourth", "Fourth song", null)
        var state by mutableStateOf(current.copy(queued = listOf(request), upcomingContext = listOf(later, third, fourth)))
        val moves = mutableListOf<Triple<String, QueueSection, String?>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) {
                moves += Triple(entryId, section, anchorId)
            }
            override fun moveWithinSection(section: QueueSection, entryId: String, toEntryId: String) = error("Moved within the playlist")
        }
        val list = embeddedQueue(actions) { state }
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(handleCenter(fourth)) }
            compose.mainClock.advanceTimeBy(120)
            list.performTouchInput { moveTo(Offset(handleCenter(fourth).x, centerOf(third.title))) }
            compose.mainClock.advanceTimeBy(100)

            // The current song ends while the row is held: the next one plays, the old one is history.
            state = state.copy(
                currentEntryId = later.entryId,
                currentTrackId = later.trackId,
                title = later.title,
                playbackHistory = listOf(earlier, QueueEntry("history:2", "current", "Current song", null)),
                upcomingContext = listOf(third, fourth),
            )
            compose.mainClock.advanceTimeBy(100)

            list.performTouchInput { moveTo(Offset(handleCenter(fourth).x, centerOf("Up next"))) }
            compose.mainClock.advanceTimeBy(100)
            list.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(listOf(Triple(fourth.entryId, QueueSection.UpNext, null)), moves) }
    }

    @Test
    fun aDragEndsWhenTheHeldRowStartsPlaying() {
        val third = QueueEntry("context:3", "third", "Third song", null)
        var state by mutableStateOf(current.copy(queued = listOf(request), upcomingContext = listOf(later, third)))
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) =
                error("Moved $entryId, which is playing")
        }
        val list = embeddedQueue(actions) { state }
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(handleCenter(third)) }
            compose.mainClock.advanceTimeBy(120)
            list.performTouchInput { moveTo(Offset(handleCenter(third).x, centerOf(later.title))) }
            compose.mainClock.advanceTimeBy(100)
            state = state.copy(
                currentEntryId = third.entryId,
                currentTrackId = third.trackId,
                title = third.title,
                upcomingContext = listOf(later),
            )
            compose.mainClock.advanceTimeBy(100)
            list.performTouchInput {
                moveTo(Offset(centerX, centerOf("Up next")))
                up()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
    @Test
    fun screenReadersCanMoveAndRemoveRowsWithoutSwiping() {
        val moved = mutableListOf<Pair<String, Boolean>>()
        val removed = mutableListOf<Set<String>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun queueEntry(entryId: String, atFront: Boolean) { moved += entryId to atFront }
            override fun removeQueueEntries(entryIds: Set<String>) { removed += entryIds }
        }
        compose.setContent {
            PbmTheme { QueueSheet(current.copy(queued = listOf(request), upcomingContext = listOf(later)), actions) {} }
        }
        compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToNode(hasText(later.title))
        val row = compose.onNodeWithText(later.title)
        row.performCustomAccessibilityActionWithLabel("Move to front of Up next")
        row.performCustomAccessibilityActionWithLabel("Move to end of Up next")
        row.performCustomAccessibilityActionWithLabel("Remove from queue")
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle {
            assertEquals(listOf(later.entryId to true, later.entryId to false), moved)
            assertEquals(listOf(setOf(later.entryId)), removed)
        }
    }

    @Test
    fun draggingTheTopmostVisibleRowMovesItByAsMuchAsTheFingerWent() {
        val moves = mutableListOf<Pair<String, String>>()
        val list = scrolledPlaylist(moves)
        val row = centerOf(playlistTitle(11)) - centerOf(playlistTitle(10))
        val start = handleCenter(longPlaylist[10])
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(start) }
            compose.mainClock.advanceTimeBy(QUEUE_HELD_LONG_ENOUGH_MS, ignoreFrameDuration = true)
            // Before the next frame, to out of the edge where holding a row scrolls the list on purpose.
            list.performTouchInput { moveTo(start + Offset(0f, row * 1.6f), delayMillis = 0) }
            compose.mainClock.advanceTimeBy(500)
            assertEquals("the list scrolled", row / 2, centerOf(playlistTitle(11)), 1f)
            assertEquals(row * 1.5f, centerOf(playlistTitle(12)), 1f)
            list.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(listOf(longPlaylist[10].entryId to longPlaylist[12].entryId), moves) }
        assertEquals("the list scrolled", row / 2, centerOf(playlistTitle(11)), 1f)
    }

    @Test
    fun draggingARowOntoTheTopmostOneDoesNotScrollTheList() {
        val moves = mutableListOf<Pair<String, String>>()
        val list = scrolledPlaylist(moves)
        val row = centerOf(playlistTitle(11)) - centerOf(playlistTitle(10))
        val start = handleCenter(longPlaylist[12])
        compose.mainClock.autoAdvance = false
        try {
            list.performTouchInput { down(start) }
            compose.mainClock.advanceTimeBy(QUEUE_HELD_LONG_ENOUGH_MS, ignoreFrameDuration = true)
            // Let go at once: holding near the top edge scrolls on purpose.
            list.performTouchInput {
                moveTo(start - Offset(0f, row * 2), delayMillis = 0)
                up()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(listOf(longPlaylist[12].entryId to longPlaylist[10].entryId), moves) }
        assertEquals("the list scrolled", row / 2, centerOf(playlistTitle(12)), 1f)
        assertEquals(row * 1.5f, centerOf(playlistTitle(10)), 1f)
    }

    @Test
    fun backEndsTheSelectionInTheSheetBeforeItClosesTheQueue() {
        var dismissals = 0
        compose.setContent { PbmTheme { QueueSheet(current.copy(queued = listOf(request)), NoOpPlayerActions) { dismissals++ } } }
        compose.onNodeWithText(request.title).performTouchInput { longClick() }

        fun back() = compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        back()
        compose.onNodeWithText(request.title).assertIsDisplayed()
        compose.onNodeWithText("Clear").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, dismissals) }

        back()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun backEndsTheSelectionInAnEmbeddedQueueBeforeItClosesTheQueue() {
        var dismissals = 0
        compose.setContent {
            PbmTheme { QueueSheet(current.copy(queued = listOf(request)), NoOpPlayerActions, embedded = true) { dismissals++ } }
        }
        compose.onNodeWithText(request.title).performTouchInput { longClick() }
        pressBack()
        compose.onNodeWithText("Clear").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, dismissals) }
        pressBack()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun backEndsTheSelectionInTheUnfoldedPaneBeforeItLeavesTheScreen() {
        var backs = 0
        compose.setContent {
            BackHandler { backs++ } // The screen the pane is part of.
            PbmTheme { QueueSheet(current.copy(queued = listOf(request)), NoOpPlayerActions, embedded = true, onDismiss = null) }
        }
        compose.onNodeWithText(request.title).performTouchInput { longClick() }
        pressBack()
        compose.onNodeWithText("Clear").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, backs) }
        pressBack()
        compose.runOnIdle { assertEquals(1, backs) }
    }

    @Test
    fun theSelectionSurvivesRecreation() {
        val tester = StateRestorationTester(compose)
        val full = current.copy(queued = listOf(request), upcomingContext = listOf(later))
        var state by mutableStateOf(full)
        val removed = mutableListOf<Set<String>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun removeQueueEntries(entryIds: Set<String>) { removed += entryIds }
        }
        tester.setContent { PbmTheme { QueueSheet(state, actions, embedded = true, onDismiss = null) } }
        compose.onNodeWithText(request.title).performTouchInput { longClick() }
        compose.onNodeWithText(later.title).performClick()

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithText(later.title).assertIsSelected()

        // Recreated before the player is connected (Android restarted the app): nothing is dropped yet.
        state = PlayerUiState()
        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        // The player is back without one of them.
        state = full.copy(queued = emptyList())
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithText("Remove").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertEquals(listOf(setOf(later.entryId)), removed) }
    }

    @Test
    fun aRowWithoutAnArtistSaysSo() {
        compose.setContent {
            PbmTheme { QueueSheet(current.copy(queued = listOf(request.copy(artist = "Someone"))), NoOpPlayerActions, embedded = true) {} }
        }
        compose.onNode(hasText(current.title!!) and hasText("Unknown artist")).assertIsDisplayed()
        compose.onNode(hasText(earlier.title) and hasText("Unknown artist")).assertExists()
        compose.onNode(hasText(request.title) and hasText("Someone")).assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
    @Test
    fun screenReadersCanDoWhatSwipingTheCurrentRowDoes() {
        val moved = mutableListOf<Pair<String, Boolean>>()
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun queueEntry(entryId: String, atFront: Boolean) { moved += entryId to atFront }
        }
        compose.setContent { PbmTheme { QueueSheet(current.copy(queued = listOf(request)), actions, embedded = true) {} } }
        val row = compose.onNodeWithText("Current song")
        row.performCustomAccessibilityActionWithLabel("Play next")
        row.performCustomAccessibilityActionWithLabel("Add to end of queue")
        compose.runOnIdle { assertEquals(listOf("context:1" to true, "context:1" to false), moved) }

        compose.onNodeWithText(request.title).performTouchInput { longClick() }
        row.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
    }

    /** A full-height embedded queue (every row fits, nothing scrolls); returns its list. */
    private fun embeddedQueue(actions: PlayerActions, state: () -> PlayerUiState): SemanticsNodeInteraction {
        compose.setContent { PbmTheme { QueueSheet(state(), actions, embedded = true) {} } }
        return compose.onNodeWithTag(QUEUE_LIST_TAG)
    }

    private val longPlaylist = List(40) { QueueEntry("playlist:$it", "track:$it", playlistTitle(it), null) }

    private fun playlistTitle(index: Int) = "Playlist song $index"

    /** A queue scrolled so that song 10 of [longPlaylist] is the topmost row; reorders are applied and added to [moves]. */
    private fun scrolledPlaylist(moves: MutableList<Pair<String, String>>): SemanticsNodeInteraction {
        var state by mutableStateOf(current.copy(upcomingContext = longPlaylist))
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun moveWithinSection(section: QueueSection, entryId: String, toEntryId: String) {
                assertEquals(QueueSection.Playlist, section)
                moves += entryId to toEntryId
                val rows = state.upcomingContext.toMutableList()
                val to = rows.indexOfFirst { it.entryId == toEntryId }
                rows.add(to, rows.removeAt(rows.indexOfFirst { it.entryId == entryId }))
                state = state.copy(upcomingContext = rows)
            }
        }
        val list = embeddedQueue(actions) { state }
        // Before the playlist: two headers and the played song, the current song, and two more headers around "queue is empty".
        list.performScrollToIndex(FIRST_PLAYLIST_ITEM + 10)
        compose.waitForIdle()
        return list
    }

    private fun pressBack() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private val listTop get() = compose.onNodeWithTag(QUEUE_LIST_TAG).fetchSemanticsNode().boundsInRoot.top

    /** Where a row's drag handle is, in the list's coordinates. */
    private fun handleCenter(entry: QueueEntry): Offset =
        compose.onNodeWithTag(queueHandleTag(entry.entryId), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center -
            Offset(0f, listTop)

    /** The vertical middle of the row or header showing [text], in the list's coordinates. */
    private fun centerOf(text: String): Float = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center.y - listTop

    private fun dragHandle(from: QueueEntry, to: String) {
        val handle = compose.onNodeWithTag(queueHandleTag(from.entryId), useUnmergedTree = true)
        val distance = compose.onNodeWithText(to).fetchSemanticsNode().boundsInRoot.center.y -
            handle.fetchSemanticsNode().boundsInRoot.center.y
        compose.mainClock.autoAdvance = false
        try {
            handle.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(120)
            handle.performTouchInput {
                moveBy(Offset(0f, distance))
                up()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private companion object {
        const val FIRST_PLAYLIST_ITEM = 7
        const val QUEUE_HELD_LONG_ENOUGH_MS = 101L
    }
}
