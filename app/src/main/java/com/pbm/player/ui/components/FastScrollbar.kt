package com.pbm.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.collectLatest

/** Test tag of the touch strip, so tests can target it. */
const val FAST_SCROLL_STRIP_TAG = "fastScrollStrip"

/**
 * What the fast scrollbar drives: a lazy list or grid, seen as a sequence of items.
 *
 * Extension point: other scrollables (a pager, a custom list) implement this to get the scrollbar.
 */
interface FastScrollTarget {
    /** Total number of items (including headers). */
    val totalItems: Int

    /** Index of the item at the top of the viewport. */
    val firstVisibleItem: Int

    /** How far the list is scrolled, 0 = top, 1 = end. */
    val scrollFraction: Float

    /** True when the content doesn't fit, i.e. there is something to scroll. */
    val canScroll: Boolean
    val isScrollInProgress: Boolean

    /** Scrolls so that [fraction] (0..1) of the list is above the viewport; 1 shows the end. */
    suspend fun scrollToFraction(fraction: Float)
}

@Composable
fun rememberFastScrollTarget(state: LazyListState): FastScrollTarget = remember(state) { LazyListTarget(state) }

@Composable
fun rememberFastScrollTarget(state: LazyGridState): FastScrollTarget = remember(state) { LazyGridTarget(state) }

/**
 * Shared item-unit mapping for lazy lists and grids: the scrollable range is `total - visible`
 * items, and a fraction becomes an item index plus a pixel offset into that item (the fractional
 * part times the average visible item size), so dragging scrolls smoothly instead of item by item.
 * For a grid this counts items, not rows, which is only an approximation but monotonic and cheap.
 */
private abstract class LazyTarget : FastScrollTarget {
    abstract val visibleItemCount: Int
    abstract val averageItemSize: Float
    abstract val firstVisibleOffset: Int
    abstract suspend fun scrollToItem(index: Int, offset: Int)

    private val range get() = totalItems - visibleItemCount

    override val scrollFraction: Float
        get() {
            val size = averageItemSize
            if (range <= 0 || size <= 0f) return 0f
            return ((firstVisibleItem + firstVisibleOffset / size) / range).coerceIn(0f, 1f)
        }

    override suspend fun scrollToFraction(fraction: Float) {
        if (totalItems == 0) return
        if (fraction >= SNAP_TO_END || range <= 0) {
            scrollToItem(totalItems - 1, 0)
            return
        }
        val position = fraction.coerceAtLeast(0f) * range
        val index = floor(position).toInt()
        scrollToItem(index, ((position - index) * averageItemSize).roundToInt())
    }
}

private class LazyListTarget(private val state: LazyListState) : LazyTarget() {
    override val totalItems get() = state.layoutInfo.totalItemsCount
    override val firstVisibleItem get() = state.firstVisibleItemIndex
    override val firstVisibleOffset get() = state.firstVisibleItemScrollOffset
    override val visibleItemCount get() = state.layoutInfo.visibleItemsInfo.size
    override val averageItemSize: Float
        get() = state.layoutInfo.visibleItemsInfo.map { it.size }.average().toFloat().takeUnless { it.isNaN() } ?: 0f
    override val canScroll get() = state.canScrollForward || state.canScrollBackward
    override val isScrollInProgress get() = state.isScrollInProgress
    override suspend fun scrollToItem(index: Int, offset: Int) = state.scrollToItem(index, offset)
}

private class LazyGridTarget(private val state: LazyGridState) : LazyTarget() {
    override val totalItems get() = state.layoutInfo.totalItemsCount
    override val firstVisibleItem get() = state.firstVisibleItemIndex
    override val firstVisibleOffset get() = state.firstVisibleItemScrollOffset
    override val visibleItemCount get() = state.layoutInfo.visibleItemsInfo.size
    override val averageItemSize: Float
        get() {
            val vertical = state.layoutInfo.orientation == Orientation.Vertical
            return state.layoutInfo.visibleItemsInfo
                .map { if (vertical) it.size.height else it.size.width }
                .average().toFloat().takeUnless { it.isNaN() } ?: 0f
        }
    override val canScroll get() = state.canScrollForward || state.canScrollBackward
    override val isScrollInProgress get() = state.isScrollInProgress
    override suspend fun scrollToItem(index: Int, offset: Int) = state.scrollToItem(index, offset)
}

/**
 * Fast-scroll bar for long lists, drawn on top of the list and filling the same bounds:
 * `Box { LazyColumn(state = listState, ...); FastScrollbar(rememberFastScrollTarget(listState), Modifier.matchParentSize()) }`.
 *
 * Only a thin strip at the end edge takes touches, so the list underneath stays fully usable.
 * Dragging along it scrolls to the same proportion of the list. Moving the finger away from the
 * edge slows the scroll down (precision scrolling, like YouTube's seek bar); updates are relative,
 * so changing the distance never makes the list jump. A mostly horizontal swipe is left alone so a
 * parent pager still works from the strip.
 */
@Composable
fun FastScrollbar(
    target: FastScrollTarget,
    modifier: Modifier = Modifier,
    /** Keeps the track clear of what the list scrolls under (e.g. a mini player at the bottom). */
    contentPadding: PaddingValues = PaddingValues(),
    /** Label of the item at [index] for the bubble, or null for none (e.g. a header, or a list not sorted by text). */
    sectionLabel: (index: Int) -> String? = { null },
    stripWidth: Dp = 24.dp,
) {
    // Everything that changes per scroll frame is read in layout/graphicsLayer lambdas or derived
    // state, so scrolling a 10,000 item list never recomposes the scrollbar (or its parent).
    val canScroll by remember(target) { derivedStateOf { target.canScroll } }
    if (!canScroll) return

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    // Bumped per drag so a new drag re-requests its start fraction even if it equals the last one.
    var dragCount by remember { mutableIntStateOf(0) }
    var trackHeight by remember { mutableIntStateOf(0) }
    val currentLabel by rememberUpdatedState(sectionLabel)
    val label by remember(target) {
        derivedStateOf { if (dragging) currentLabel(target.firstVisibleItem) else null }
    }

    // Conflate: only the latest requested fraction matters, so a fast drag never queues up work.
    // Not gated on [dragging], so the final position still arrives if the finger lifts at once.
    LaunchedEffect(target) {
        snapshotFlow { dragCount to dragFraction }
            .filter { it.first > 0 }
            .collectLatest { target.scrollToFraction(it.second) }
    }

    // Visible while scrolling or dragging, and for a moment after.
    var visible by remember { mutableStateOf(false) }
    val active by remember(target) { derivedStateOf { dragging || target.isScrollInProgress } }
    LaunchedEffect(active) {
        if (active) {
            visible = true
        } else {
            delay(HIDE_DELAY_MS)
            visible = false
        }
    }
    val alpha = animateFloatAsState(if (visible) 1f else 0f, label = "fastScrollAlpha")
    val thumbWidth by animateDpAsState(if (dragging) 8.dp else 4.dp, label = "fastScrollThumbWidth")

    val haptics = LocalHapticFeedback.current
    LaunchedEffect(label) {
        if (label != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    val fraction: () -> Float = { if (dragging) dragFraction else target.scrollFraction }

    Box(modifier.padding(contentPadding)) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(stripWidth)
                .testTag(FAST_SCROLL_STRIP_TAG)
                .onSizeChanged { trackHeight = it.height }
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    val precisionPx = PRECISION_DISTANCE.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = Offset.Zero
                        var started = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed || change.changedToUp()) break
                                val delta = change.positionChange()
                                if (!started) {
                                    moved += delta
                                    if (moved.getDistance() < slop) continue
                                    // Mostly horizontal: leave it to e.g. a pager around the list.
                                    if (abs(moved.x) > abs(moved.y)) break
                                    started = true
                                    dragFraction = (change.position.y / size.height).coerceIn(0f, 1f)
                                    dragCount++
                                    dragging = true
                                } else {
                                    val away = max(0f, -change.position.x)
                                    val factor = 1f / (1f + away / precisionPx)
                                    dragFraction = (dragFraction + delta.y * factor / size.height).coerceIn(0f, 1f)
                                }
                                change.consume()
                            }
                        } finally {
                            dragging = false
                        }
                    }
                },
        )
        val density = androidx.compose.ui.platform.LocalDensity.current
        val thumbHeightPx = with(density) { THUMB_HEIGHT.roundToPx() }
        val thumbTop: () -> Int = { ((trackHeight - thumbHeightPx) * fraction()).roundToInt().coerceAtLeast(0) }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbTop()) }
                .graphicsLayer { this.alpha = alpha.value }
                .size(thumbWidth, THUMB_HEIGHT)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)),
        )
        label?.let { text ->
            val bubblePx = with(density) { BUBBLE_SIZE.roundToPx() }
            val gapPx = with(density) { (thumbWidth + 8.dp).roundToPx() }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val center = thumbTop() + thumbHeightPx / 2
                        val y = (center - bubblePx / 2).coerceIn(0, max(0, trackHeight - bubblePx))
                        IntOffset(-gapPx, y)
                    }
                    .size(BUBBLE_SIZE)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        // Teardrop: the corner pointing at the thumb stays square.
                        RoundedCornerShape(topStartPercent = 50, topEndPercent = 0, bottomEndPercent = 50, bottomStartPercent = 50),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val HIDE_DELAY_MS = 1500L
private val PRECISION_DISTANCE = 64.dp
private val THUMB_HEIGHT = 40.dp
private val BUBBLE_SIZE = 64.dp

/** Fractions this close to the bottom count as the end, since a finger rarely hits the last pixel. */
private const val SNAP_TO_END = 0.995f
