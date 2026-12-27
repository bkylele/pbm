package com.pbm.player.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FastScrollbarTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var listState: LazyListState
    private lateinit var gridState: LazyGridState
    private var parentDrag = 0f

    private fun setList(count: Int = 1000) {
        compose.setContent {
            MaterialTheme {
                listState = rememberLazyListState()
                Box(
                    Modifier
                        .fillMaxSize()
                        .draggable(
                            orientation = Orientation.Horizontal,
                            state = rememberDraggableState { parentDrag += it },
                        ),
                ) {
                    FastScrollbar(
                        rememberFastScrollTarget(listState),
                        Modifier.fillMaxSize(),
                        sectionLabel = { "S${it / 100}" },
                    ) {
                        LazyColumn(Modifier.fillMaxSize(), state = listState) {
                            items((0 until count).toList()) { Text("Item $it", Modifier.height(48.dp)) }
                        }
                    }
                }
            }
        }
    }

    private fun drag(vararg ys: Float) = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
        val x = width / 2f
        down(Offset(x, height * ys.first()))
        ys.drop(1).forEach { moveTo(Offset(x, height * it)) }
    }

    private fun release() = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput { up() }

    @Test
    fun dragToBottomMiddleAndTop() {
        setList()
        drag(0.3f, 0.5f)
        compose.waitForIdle()
        assertTrue(abs(listState.firstVisibleItemIndex - 500) < 50)
        release()
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height * 0.5f))
            moveTo(Offset(width / 2f, height - 1f))
            up()
        }
        compose.waitForIdle()
        assertEquals(999, listState.layoutInfo.visibleItemsInfo.last().index)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height * 0.5f))
            moveTo(Offset(width / 2f, 1f))
            up()
        }
        compose.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
    }

    @Test
    fun precisionScrollingSlowsDownAwayFromEdge() {
        setList()
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height * 0.5f))
            moveTo(Offset(width / 2f, height * 0.55f))
        }
        compose.waitForIdle()
        val start = listState.firstVisibleItemIndex
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            moveTo(Offset(width / 2f - 200.dp.toPx(), height * 0.55f))
            moveTo(Offset(width / 2f - 200.dp.toPx(), height * 0.8f))
        }
        compose.waitForIdle()
        val far = listState.firstVisibleItemIndex - start
        // A 25% drag at the edge would move 250 items.
        assertTrue("moved $far", far in 1..100)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            moveTo(Offset(width / 2f, height * 0.8f))
        }
        compose.waitForIdle()
        assertTrue(abs(listState.firstVisibleItemIndex - start - far) < 5)
        release()
    }

    @Test
    fun horizontalSwipeIsNotConsumed() {
        parentDrag = 0f
        setList()
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height / 2f))
            moveTo(Offset(width / 2f - 150f, height / 2f + 5f))
            moveTo(Offset(width / 2f - 300f, height / 2f + 10f))
            up()
        }
        compose.waitForIdle()
        assertTrue(parentDrag < 0f)
        assertEquals(0, listState.firstVisibleItemIndex)
    }

    @Test
    fun bubbleShowsLabelWhileDragging() {
        setList()
        compose.onNodeWithText("S5").assertDoesNotExist()
        drag(0.3f, 0.5f)
        compose.waitForIdle()
        compose.onNodeWithText("S${listState.firstVisibleItemIndex / 100}").assertIsDisplayed()
        release()
        compose.waitForIdle()
        compose.onNodeWithText("S${listState.firstVisibleItemIndex / 100}").assertDoesNotExist()
    }

    private fun centerY(tag: String): Dp = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }

    @Test
    fun bubbleFollowsFingerNotThumb() {
        setList()
        val strip = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).getUnclippedBoundsInRoot()
        var fingerDp = 0.dp
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height * 0.5f))
            moveTo(Offset(width / 2f, height * 0.55f))
            moveTo(Offset(width / 2f - 200.dp.toPx(), height * 0.55f))
            moveTo(Offset(width / 2f - 200.dp.toPx(), height * 0.8f))
            fingerDp = strip.top + (height * 0.8f).toDp()
        }
        compose.waitForIdle()
        val bubble = centerY(FAST_SCROLL_BUBBLE_TAG)
        val thumb = centerY(FAST_SCROLL_THUMB_TAG)
        assertTrue("bubble $bubble finger $fingerDp", abs((bubble - fingerDp).value) < 4f)
        assertTrue("thumb $thumb finger $fingerDp", (fingerDp - thumb).value > 40f)
        release()
    }

    @Test
    fun bubbleShrinksOutAfterRelease() {
        setList()
        drag(0.3f, 0.5f)
        compose.waitForIdle()
        compose.onNodeWithTag(FAST_SCROLL_BUBBLE_TAG).assertExists()
        compose.mainClock.autoAdvance = false
        release()
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithTag(FAST_SCROLL_BUBBLE_TAG).assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag(FAST_SCROLL_BUBBLE_TAG).assertDoesNotExist()
    }

    @Test
    fun letterUpdatesWhenDraggingFurther() {
        setList()
        drag(0.3f, 0.5f)
        compose.waitForIdle()
        compose.onNodeWithText("S${listState.firstVisibleItemIndex / 100}").assertIsDisplayed()
        val first = listState.firstVisibleItemIndex / 100
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput { moveTo(Offset(width / 2f, height * 0.9f)) }
        compose.waitForIdle()
        val second = listState.firstVisibleItemIndex / 100
        assertTrue(second != first)
        compose.onNodeWithText("S$second").assertIsDisplayed()
        compose.onNodeWithText("S$first").assertDoesNotExist()
        release()
    }

    private val clicks = mutableListOf<Int>()
    private val longPresses = mutableListOf<Int>()

    private fun setClickableList(layoutDirection: LayoutDirection = LayoutDirection.Ltr, showIdleThumb: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MaterialTheme {
                    listState = rememberLazyListState()
                    FastScrollbar(rememberFastScrollTarget(listState), Modifier.fillMaxSize(), showIdleThumb = showIdleThumb) {
                        LazyColumn(Modifier.fillMaxSize(), state = listState) {
                            items((0 until 1000).toList()) { item ->
                                Text(
                                    "Item $item",
                                    Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .combinedClickable(onLongClick = { longPresses += item }) { clicks += item },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun tapUnderTheStripReachesTheList() {
        setClickableList()
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput { click(Offset(centerX, 72.dp.toPx())) }
        compose.waitForIdle()
        assertEquals(listOf(1), clicks)
    }

    @Test
    fun longPressUnderTheStripBelongsToTheListEvenIfTheFingerThenDrags() {
        setClickableList()
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(centerX, 24.dp.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(Offset(centerX, height * 0.5f))
            moveTo(Offset(centerX, height * 0.8f))
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(0), longPresses)
        assertEquals(emptyList<Int>(), clicks)
        assertEquals(0, listState.firstVisibleItemIndex)
    }

    private fun position() = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset

    @Test
    fun aHeldVisibleThumbFastScrollsInsteadOfPressingTheRowUnderIt() {
        setClickableList(showIdleThumb = true)
        compose.runOnIdle { listState.requestScrollToItem(400, 25) }
        compose.waitForIdle()
        val thumb = centerY(FAST_SCROLL_THUMB_TAG)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(centerX, thumb.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis * 3)
            move()
        }
        compose.waitForIdle()
        // Held still, it moves nothing: not the list, and not the thumb under the finger.
        assertEquals(400 to 25, position())
        assertEquals(thumb.value, centerY(FAST_SCROLL_THUMB_TAG).value, 1f)

        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput { moveBy(Offset(0f, 200.dp.toPx())) }
        compose.waitForIdle()
        assertTrue("at ${listState.firstVisibleItemIndex}", listState.firstVisibleItemIndex in 600..700)
        // The thumb stays under the finger all the way to the end of the list.
        assertEquals(thumb.value + 200f, centerY(FAST_SCROLL_THUMB_TAG).value, 1f)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            moveTo(Offset(centerX, height - 20.dp.toPx()))
            up()
        }
        compose.waitForIdle()
        assertEquals(999, listState.layoutInfo.visibleItemsInfo.last().index)
        assertEquals(emptyList<Int>(), longPresses)
        assertEquals(emptyList<Int>(), clicks)
    }

    @Test
    fun aHoldBesideTheVisibleThumbStillBelongsToTheList() {
        setClickableList(showIdleThumb = true)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(centerX, 72.dp.toPx()))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(1), longPresses)
        assertEquals(0 to 0, position())
    }

    @Test
    fun rightToLeftStripIsAtTheLeftEdge() {
        setClickableList(LayoutDirection.Rtl)
        val strip = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).getUnclippedBoundsInRoot()
        assertEquals(0.dp, strip.left)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(centerX, height * 0.3f))
            moveTo(Offset(centerX, height * 0.4f))
            moveTo(Offset(centerX, height * 0.5f))
        }
        compose.waitForIdle()
        assertTrue("at ${listState.firstVisibleItemIndex}", abs(listState.firstVisibleItemIndex - 500) < 50)
        val start = listState.firstVisibleItemIndex
        // Away from the edge is to the right here: the scroll slows down the same way.
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            moveTo(Offset(centerX + 200.dp.toPx(), height * 0.5f))
            moveTo(Offset(centerX + 200.dp.toPx(), height * 0.75f))
            up()
        }
        compose.waitForIdle()
        val far = listState.firstVisibleItemIndex - start
        assertTrue("moved $far", far in 1..100)
        assertEquals(emptyList<Int>(), clicks)
    }

    @Test
    fun noStripWhenListFits() {
        setList(count = 3)
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).assertDoesNotExist()
    }

    @Test
    fun gridReachesLastItem() {
        compose.setContent {
            MaterialTheme {
                gridState = rememberLazyGridState()
                FastScrollbar(rememberFastScrollTarget(gridState), Modifier.fillMaxSize()) {
                    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = gridState) {
                        items((0 until 600).toList()) { Text("Cell $it", Modifier.height(100.dp)) }
                    }
                }
            }
        }
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(width / 2f, height * 0.5f))
            moveTo(Offset(width / 2f, height * 0.6f))
            moveTo(Offset(width / 2f, height - 1f))
            up()
        }
        compose.waitForIdle()
        assertEquals(599, gridState.layoutInfo.visibleItemsInfo.last().index)
    }

    /** Like the Albums tab: a header across all columns, then cells of equal height. */
    private fun assertGridScrollsSteadily(columns: Int) {
        lateinit var target: FastScrollTarget
        compose.setContent {
            MaterialTheme {
                gridState = rememberLazyGridState()
                target = rememberFastScrollTarget(gridState)
                LazyVerticalGrid(
                    GridCells.Fixed(columns),
                    Modifier.fillMaxSize(),
                    state = gridState,
                    contentPadding = PaddingValues(bottom = 64.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Text("Header", Modifier.height(48.dp)) }
                    items((0 until 120).toList()) { Text("Cell $it", Modifier.height(200.dp)) }
                }
            }
        }
        val header = with(compose.density) { 48.dp.roundToPx() }
        val row = with(compose.density) { 200.dp.roundToPx() }
        val rows = (120 + columns - 1) / columns
        val furthest = header + rows * row +
            with(compose.density) { 64.dp.roundToPx() } - compose.runOnIdle { gridState.layoutInfo.viewportSize.height }
        fun scrolled(): Int {
            val index = gridState.firstVisibleItemIndex
            val offset = gridState.firstVisibleItemScrollOffset
            return if (index == 0) offset else header + (index - 1) / columns * row + offset
        }
        fun scrollTo(fraction: Float) = compose.runOnIdle {
            runBlocking { target.scrollToFraction(fraction) }
            scrolled()
        }

        val steps = 2000
        // A line's worth more than the whole way is allowed for, since the header is shorter than a row.
        val largest = (furthest + row) / steps + 2
        var before = 0
        for (step in 0..(steps * 0.99f).toInt()) {
            val fraction = step.toFloat() / steps
            val now = scrollTo(fraction)
            assertTrue("$columns columns at $fraction: from $before to $now", now - before in 0..largest)
            // The thumb is drawn where the finger is.
            assertEquals("$columns columns", fraction, compose.runOnIdle { target.scrollFraction }, 0.01f)
            before = now
        }
        scrollTo(1f)
        assertEquals(furthest, compose.runOnIdle { scrolled() })
        assertEquals(1f, compose.runOnIdle { target.scrollFraction }, 0.001f)
        // Coming from far away lands in the header just as well.
        val nearTop = scrollTo(0.001f)
        assertTrue("$nearTop", nearTop in 1..largest)
    }

    @Test
    fun aGridWithTwoColumnsScrollsSteadily() = assertGridScrollsSteadily(2)

    @Test
    fun aGridWithThreeColumnsScrollsSteadily() = assertGridScrollsSteadily(3)
}
