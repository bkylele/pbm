package com.pbm.player.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class QueueSheetTest {
    @get:Rule
    val compose = createComposeRule()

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
            override fun moveHistory(entryId: String, toEntryId: String) {
                moves += entryId to toEntryId
                state = state.copy(playbackHistory = listOf(second, earlier))
            }
        }
        compose.setContent { PbmTheme { QueueSheet(state, actions) {} } }
        compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToNode(hasText(earlier.title))
        val handle = compose.onNode(hasContentDescription("Reorder song") and hasAnyAncestor(hasText(earlier.title)))
        val distance = compose.onNodeWithText(second.title).fetchSemanticsNode().boundsInRoot.center.y -
            compose.onNodeWithText(earlier.title).fetchSemanticsNode().boundsInRoot.center.y
        compose.mainClock.autoAdvance = false
        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(150)
        handle.performTouchInput {
            moveBy(Offset(0f, distance))
            up()
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(listOf(earlier.entryId to second.entryId), moves) }
        compose.onNodeWithText("Current song").assertHasNoClickAction()
    }
}
