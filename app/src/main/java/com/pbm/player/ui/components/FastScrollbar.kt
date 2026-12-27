package com.pbm.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.collectLatest

/** Test tag of the touch strip, so tests can target it. */
const val FAST_SCROLL_STRIP_TAG = "fastScrollStrip"

/** Test tag of the preview bubble (present from the start of a drag until it has shrunk away). */
const val FAST_SCROLL_BUBBLE_TAG = "fastScrollBubble"

/** Test tag of the thumb. */
const val FAST_SCROLL_THUMB_TAG = "fastScrollThumb"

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
 * Shared mapping for lazy lists and grids, counted in lines (a list's items, a grid's rows): the
 * scrollable range is all lines minus those that fit, and a fraction becomes a line plus a pixel
 * offset into it (the fractional part times that line's size), so dragging scrolls smoothly instead
 * of line by line.
 */
private abstract class LazyTarget : FastScrollTarget {
    abstract val lineCount: Int
    abstract val visibleLineCount: Float
    abstract val firstVisibleLine: Int
    abstract val firstVisibleLineSize: Float
    abstract val firstVisibleOffset: Int

    /** Scrolls so that [part] (0..1) of [line] is above the viewport. */
    abstract suspend fun scrollToLine(line: Int, part: Float)
    abstract suspend fun scrollToLastItem()

    private val range get() = lineCount - visibleLineCount

    override val scrollFraction: Float
        get() {
            val range = range
            val size = firstVisibleLineSize
            if (range <= 0 || size <= 0f) return 0f
            return ((firstVisibleLine + firstVisibleOffset / size) / range).coerceIn(0f, 1f)
        }

    override suspend fun scrollToFraction(fraction: Float) {
        if (totalItems == 0) return
        val range = range
        if (fraction >= SNAP_TO_END || range <= 0) {
            scrollToLastItem()
            return
        }
        val position = fraction.coerceAtLeast(0f) * range
        val line = floor(position).toInt()
        scrollToLine(line, position - line)
    }
}

/** A list's lines are its items. How many fit is taken to be how many are visible, of their average size. */
private class LazyListTarget(private val state: LazyListState) : LazyTarget() {
    override val totalItems get() = state.layoutInfo.totalItemsCount
    override val firstVisibleItem get() = state.firstVisibleItemIndex
    override val firstVisibleOffset get() = state.firstVisibleItemScrollOffset
    override val lineCount get() = totalItems
    override val visibleLineCount get() = state.layoutInfo.visibleItemsInfo.size.toFloat()
    override val firstVisibleLine get() = firstVisibleItem
    override val firstVisibleLineSize: Float
        get() = state.layoutInfo.visibleItemsInfo.map { it.size }.average().toFloat().takeUnless { it.isNaN() } ?: 0f
    override val canScroll get() = state.canScrollForward || state.canScrollBackward
    override val isScrollInProgress get() = state.isScrollInProgress
    override suspend fun scrollToLine(line: Int, part: Float) = state.scrollToItem(line, (part * firstVisibleLineSize).roundToInt())
    override suspend fun scrollToLastItem() = state.scrollToItem(totalItems - 1)
}

/**
 * A grid's lines are its rows. It may start with headers that each take a whole line, of their own
 * height; all other items take one cell and are about equally large.
 */
private class LazyGridTarget(private val state: LazyGridState) : LazyTarget() {
    override val totalItems get() = state.layoutInfo.totalItemsCount
    override val firstVisibleItem get() = state.firstVisibleItemIndex
    override val firstVisibleOffset get() = state.firstVisibleItemScrollOffset
    override val canScroll get() = state.canScrollForward || state.canScrollBackward
    override val isScrollInProgress get() = state.isScrollInProgress

    private val vertical get() = state.layoutInfo.orientation == Orientation.Vertical
    private val columns get() = state.layoutInfo.maxSpan.coerceAtLeast(1)
    private fun sizeOf(item: LazyGridItemInfo) = if (vertical) item.size.height else item.size.width

    /** How many headers there are, told by where the last visible item sits. */
    private val headers: Int
        get() {
            val item = state.layoutInfo.visibleItemsInfo.lastOrNull() ?: return 0
            val columns = columns
            if (columns == 1) return 0
            val line = if (vertical) item.row else item.column
            val cell = if (vertical) item.column else item.row
            return ((columns * line - (item.index - cell)) / (columns - 1)).coerceAtLeast(0)
        }

    private fun lineOf(index: Int): Int {
        val headers = headers
        return if (index < headers) index else headers + (index - headers) / columns
    }

    private fun firstItemOf(line: Int): Int {
        val headers = headers
        return if (line < headers) line else headers + (line - headers) * columns
    }

    /** The size of a line of cells, with the space to the next one. */
    private val cellLineSize: Float
        get() {
            val headers = headers
            val size = state.layoutInfo.visibleItemsInfo.filter { it.index >= headers }.map(::sizeOf).average().toFloat()
            return if (size.isNaN()) 0f else size + state.layoutInfo.mainAxisItemSpacing
        }

    override val lineCount get() = if (totalItems == 0) 0 else lineOf(totalItems - 1) + 1

    // From the room there is rather than from the lines that show, whose number changes while scrolling.
    override val visibleLineCount: Float
        get() {
            val info = state.layoutInfo
            val size = cellLineSize
            val viewport = if (vertical) info.viewportSize.height else info.viewportSize.width
            return if (size > 0f) (viewport - info.beforeContentPadding - info.afterContentPadding) / size else 0f
        }

    override val firstVisibleLine get() = lineOf(firstVisibleItem)

    override val firstVisibleLineSize: Float
        get() = if (firstVisibleItem >= headers) {
            cellLineSize
        } else {
            val header = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItem }
            header?.let { sizeOf(it) + state.layoutInfo.mainAxisItemSpacing }?.toFloat() ?: 0f
        }

    override suspend fun scrollToLine(line: Int, part: Float) {
        val index = firstItemOf(line)
        // A header's size is known once it is on screen.
        if (index < headers) state.scrollToItem(index)
        val size = if (index < headers) firstVisibleLineSize else cellLineSize
        state.scrollToItem(index, (part * size).roundToInt())
    }

    override suspend fun scrollToLastItem() = state.scrollToItem(totalItems - 1)
}

/**
 * Fast-scroll bar for long lists, drawn on top of [content] (the list) and filling the same bounds:
 * `FastScrollbar(rememberFastScrollTarget(listState), Modifier.fillMaxSize()) { LazyColumn(state = listState, ...) }`.
 *
 * A thin strip at the end edge takes vertical drags. It claims a touch only once it has moved past
 * the touch slop mostly vertically, so taps, long presses and horizontal swipes that start there
 * still reach [content] (a song row's swipe, an album card, a button's edge) or a parent pager.
 * The thumb itself, while it is visible, is grabbed as soon as it is touched, like any handle.
 * Dragging along the strip scrolls to the same proportion of the list. Moving the finger away from the
 * edge slows the scroll down (precision scrolling, like YouTube's seek bar); updates are relative,
 * so changing the distance never makes the list jump.
 *
 * While dragging, a teardrop bubble with the section label follows the *finger* (not the thumb,
 * which is slower in precision mode) and its tip points at the finger's height. It grows out of
 * its tip with a spring when the drag starts and shrinks back when it ends.
 */
@Composable
fun FastScrollbar(
    target: FastScrollTarget,
    modifier: Modifier = Modifier,
    /** Keeps the track clear of what the list scrolls under (e.g. a mini player at the bottom). */
    contentPadding: PaddingValues = PaddingValues(),
    /** Label of the item at [index] for the bubble, or null for none (e.g. a header). */
    sectionLabel: (index: Int) -> String? = { null },
    showIdleThumb: Boolean = false,
    /** False shows [content] alone and leaves every touch to it (e.g. while an alphabet index is shown). */
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    // Everything that changes per scroll frame is read in layout/graphicsLayer lambdas or derived
    // state, so scrolling a 10,000 item list never recomposes the scrollbar (or its parent).
    val canScroll by remember(target) { derivedStateOf { target.canScroll } }
    val shown = enabled && canScroll
    // A fresh drag state each time the bar appears, so it never replays an old drag.
    val drag = remember(target, shown) { FastScrollDrag() }
    val layoutDirection = LocalLayoutDirection.current
    // On the parent of both the list and the bar rather than on the strip: a sibling drawn over
    // the list would end hit testing there and keep every touch in the strip from the list.
    val gestures = if (shown) {
        Modifier.pointerInput(target, drag, contentPadding, layoutDirection, showIdleThumb) {
            detectFastScroll(target, drag, contentPadding, layoutDirection, showIdleThumb)
        }
    } else {
        Modifier
    }
    Box(modifier.then(gestures)) {
        content()
        if (shown) {
            FastScrollOverlay(target, drag, contentPadding, sectionLabel, showIdleThumb, Modifier.matchParentSize())
        }
    }
}

/** What a drag on the strip has set; written by the touch handling, read by the drawing. */
private class FastScrollDrag {
    var dragging by mutableStateOf(false)
    var fraction by mutableFloatStateOf(0f)
    // Bumped whenever the list should go to [fraction], so a new drag asks for its start fraction
    // even if it equals the last one, and grabbing the thumb without moving it asks for nothing.
    var scrollRequests by mutableIntStateOf(0)
    // Whether a scroll or a drag shows the thumb, now or a moment ago.
    var thumbActive by mutableStateOf(false)
    // Finger height inside the track. Kept after release so the bubble shrinks away where it was.
    var fingerY by mutableFloatStateOf(0f)
    // Direction of the last finger movement, which decides which way the label slides.
    var movingDown by mutableStateOf(true)
    // Thumb offset (as a fraction) still to be eased out after the thumb switches between following
    // the list and following the finger; set together with [dragging] so it never shows a jump.
    var thumbJump by mutableFloatStateOf(0f)
}

/**
 * Turns vertical drags that start in the strip into [drag] updates. Runs in the Initial pass, which
 * sees each event before the content underneath, so a drag claimed here (by consuming it) never
 * also scrolls the list or swipes a row. Until then nothing is consumed and the content handles
 * the touch as usual.
 *
 * A touch on the visible thumb is claimed at once, however long it is held before it moves: waiting
 * to see whether it becomes a drag would let the row under it take it as a long press.
 */
private suspend fun PointerInputScope.detectFastScroll(
    target: FastScrollTarget,
    drag: FastScrollDrag,
    padding: PaddingValues,
    layoutDirection: LayoutDirection,
    showIdleThumb: Boolean,
) {
    val slop = viewConfiguration.touchSlop
    val precisionPx = PRECISION_DISTANCE.toPx()
    val stripPx = STRIP_WIDTH.toPx()
    val thumbPx = THUMB_HEIGHT.toPx()
    val thumbSlop = THUMB_TOUCH_SLOP.toPx()
    val top = padding.calculateTopPadding().toPx()
    val endInset = padding.calculateEndPadding(layoutDirection).toPx()
    val rtl = layoutDirection == LayoutDirection.Rtl
    // How far [x] is from the track's end edge, toward the content; the strip covers 0..stripPx.
    fun fromEnd(x: Float) = if (rtl) x - endInset else size.width - endInset - x
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val trackHeight = size.height - top - padding.calculateBottomPadding().toPx()
        if (trackHeight <= 0f || fromEnd(down.position.x) !in 0f..stripPx || down.position.y !in top..top + trackHeight) {
            return@awaitEachGesture
        }
        // The thumb travels the track minus its own height; the finger on it moves along with it.
        val thumbTravel = trackHeight - thumbPx
        val thumbTop = top + thumbTravel * (target.scrollFraction + drag.thumbJump).coerceIn(0f, 1f)
        val onThumb = (showIdleThumb || drag.thumbActive) && thumbTravel > 0f &&
            down.position.y in thumbTop - thumbSlop..thumbTop + thumbPx + thumbSlop
        var change: PointerInputChange
        if (onThumb) {
            change = down
            drag.fraction = target.scrollFraction
            // Holding the thumb stops a list that is still flinging, as holding the list would.
            if (target.isScrollInProgress) drag.scrollRequests++
        } else {
            // A touch that hasn't moved by the time it would become a long press belongs to the
            // content (a long press selects the row under it), and so does a horizontal swipe.
            change = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                awaitVerticalSlop(down.id, slop)
            } ?: return@awaitEachGesture
            drag.fraction = ((change.position.y - top) / trackHeight).coerceIn(0f, 1f)
            drag.thumbJump = target.scrollFraction - drag.fraction
            drag.scrollRequests++
        }
        val travel = if (onThumb) thumbTravel else trackHeight
        drag.dragging = true
        try {
            while (true) {
                val delta = change.positionChange()
                drag.fingerY = change.position.y - top
                if (delta.y != 0f) drag.movingDown = delta.y > 0f
                change.consume()
                change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val away = max(0f, fromEnd(change.position.x) - stripPx)
                val factor = 1f / (1f + away / precisionPx)
                val moved = change.positionChange().y * factor / travel
                if (moved != 0f) {
                    drag.fraction = (drag.fraction + moved).coerceIn(0f, 1f)
                    drag.scrollRequests++
                }
            }
        } finally {
            drag.thumbJump = drag.fraction - target.scrollFraction
            drag.dragging = false
        }
    }
}

/**
 * Waits in the Initial pass until pointer [id] has moved past [slop]: returns that change if the
 * movement is mostly vertical, or null if it is mostly horizontal or the pointer lifts first.
 */
private suspend fun AwaitPointerEventScope.awaitVerticalSlop(id: PointerId, slop: Float): PointerInputChange? {
    var moved = Offset.Zero
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: return null
        if (!change.pressed) return null
        moved += change.positionChange()
        if (moved.getDistance() >= slop) return change.takeIf { abs(moved.y) >= abs(moved.x) }
    }
}

/** The strip (for tests and the track size), the thumb and the preview bubble; takes no touches itself. */
@Composable
private fun FastScrollOverlay(
    target: FastScrollTarget,
    drag: FastScrollDrag,
    contentPadding: PaddingValues,
    sectionLabel: (index: Int) -> String?,
    showIdleThumb: Boolean,
    modifier: Modifier = Modifier,
) {
    var trackHeight by remember { mutableIntStateOf(0) }
    val currentLabel by rememberUpdatedState(sectionLabel)
    val label by remember(target, drag) {
        derivedStateOf {
            if (!drag.dragging) null else {
                // At the end the viewport still contains earlier rows, but the drag targets the last item.
                val item = if (drag.fraction >= SNAP_TO_END) target.totalItems - 1 else target.firstVisibleItem
                currentLabel(item)
            }
        }
    }

    // Conflate: only the latest requested fraction matters, so a fast drag never queues up work.
    // Not gated on [dragging], so the final position still arrives if the finger lifts at once.
    LaunchedEffect(target, drag) {
        snapshotFlow { drag.scrollRequests }
            .filter { it > 0 }
            .collectLatest { target.scrollToFraction(drag.fraction) }
    }

    // Visible while scrolling or dragging, and for a moment after.
    val active by remember(target, drag) { derivedStateOf { drag.dragging || target.isScrollInProgress } }
    LaunchedEffect(active) {
        if (active) {
            drag.thumbActive = true
        } else {
            delay(HIDE_DELAY_MS)
            drag.thumbActive = false
        }
    }
    val idleAlpha = if (showIdleThumb) 0.5f else 0f
    val alpha = animateFloatAsState(if (drag.thumbActive) 1f else idleAlpha, label = "fastScrollAlpha")
    val thumbWidth = animateDpAsState(
        if (drag.dragging) THUMB_WIDTH_ACTIVE else THUMB_WIDTH,
        spring(stiffness = Spring.StiffnessMediumLow),
        label = "fastScrollThumbWidth",
    )
    LaunchedEffect(drag.dragging) {
        animate(drag.thumbJump, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> drag.thumbJump = value }
    }

    // The bubble keeps the last label while it shrinks out; it is dropped once fully shrunk.
    var shownLabel by remember { mutableStateOf<String?>(null) }
    val bubbleOn = label != null
    val bubbleScale = animateFloatAsState(
        if (bubbleOn) 1f else 0f,
        // Overshoot on the way in, none on the way out (it would cross zero and flip).
        if (bubbleOn) spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium) else spring(stiffness = Spring.StiffnessMedium),
        label = "fastScrollBubbleScale",
    )
    val bubbleOnState by rememberUpdatedState(bubbleOn)
    val bubbleComposed by remember { derivedStateOf { bubbleOnState || bubbleScale.value > 0.001f } }
    LaunchedEffect(bubbleComposed) {
        if (!bubbleComposed) shownLabel = null
    }
    val pop = remember { Animatable(1f) }

    val haptics = LocalHapticFeedback.current
    LaunchedEffect(label) {
        val text = label
        if (text == null) {
            pop.animateTo(1f)
            return@LaunchedEffect
        }
        val previous = shownLabel
        shownLabel = text
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        // A small pop on every label change; the first label already grows in.
        if (previous != null && previous != text) {
            pop.animateTo(1.08f, tween(60))
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }

    val fraction: () -> Float = { (if (drag.dragging) drag.fraction else target.scrollFraction) + drag.thumbJump }

    Box(modifier.padding(contentPadding)) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(STRIP_WIDTH)
                .testTag(FAST_SCROLL_STRIP_TAG)
                .onSizeChanged { trackHeight = it.height },
        )
        val thumbColor = MaterialTheme.colorScheme.primary
        val thumbHeightPx = with(LocalDensity.current) { THUMB_HEIGHT.roundToPx() }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val top = ((trackHeight - thumbHeightPx) * fraction().coerceIn(0f, 1f)).roundToInt()
                    IntOffset(0, top.coerceAtLeast(0))
                }
                .testTag(FAST_SCROLL_THUMB_TAG)
                .graphicsLayer { this.alpha = alpha.value }
                .size(THUMB_WIDTH_ACTIVE, THUMB_HEIGHT)
                .drawBehind {
                    // Drawn at the animated width here, so widening never re-runs composition or layout.
                    val width = thumbWidth.value.toPx()
                    drawRoundRect(
                        thumbColor,
                        topLeft = Offset(size.width - width, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(width / 2f),
                    )
                },
        )
        val text = shownLabel
        if (bubbleComposed && text != null) {
            FastScrollBubble(
                text,
                bubbleScale,
                { pop.value },
                fingerY = { drag.fingerY },
                trackHeight = { trackHeight },
                movingDown = { drag.movingDown },
                Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

/**
 * The scroll preview. Every per-frame value (scale, finger height) is read in layout/graphicsLayer
 * lambdas, so animating or following the finger never recomposes anything.
 */
@Composable
private fun FastScrollBubble(
    label: String,
    scale: State<Float>,
    pop: () -> Float,
    fingerY: () -> Float,
    trackHeight: () -> Int,
    movingDown: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Grows from the tip, the corner nearest the thumb.
    val origin = TransformOrigin(if (rtl) 0f else 1f, 0.5f)
    val textWidth = if (label.length > 4) BUBBLE_WIDE_TEXT_WIDTH else BUBBLE_HEIGHT
    Box(
        modifier
            .offset {
                val height = BUBBLE_HEIGHT.roundToPx()
                // The tip is at the bubble's vertical center, so this puts it at the finger.
                val y = (fingerY() - height / 2f).roundToInt().coerceIn(0, max(0, trackHeight() - height))
                IntOffset(-(THUMB_WIDTH_ACTIVE + BUBBLE_GAP).roundToPx(), y)
            }
            .graphicsLayer {
                val grown = scale.value.coerceAtLeast(0f) * pop()
                scaleX = grown
                scaleY = grown
                alpha = scale.value.coerceIn(0f, 1f)
                transformOrigin = origin
                shadowElevation = BUBBLE_ELEVATION.toPx()
                shape = TeardropShape
                clip = false
            }
            .testTag(FAST_SCROLL_BUBBLE_TAG)
            .size(textWidth + BUBBLE_TIP_WIDTH, BUBBLE_HEIGHT)
            .background(MaterialTheme.colorScheme.primaryContainer, TeardropShape),
    ) {
        Box(Modifier.width(textWidth).align(Alignment.CenterStart), contentAlignment = Alignment.Center) {
            AnimatedContent(
                label,
                transitionSpec = {
                    // Scrolling down brings the next label in from below, like a rolling counter.
                    val sign = if (movingDown()) 1 else -1
                    (slideInVertically(tween(160)) { sign * it / 2 } + fadeIn(tween(160)))
                        .togetherWith(slideOutVertically(tween(160)) { -sign * it / 2 } + fadeOut(tween(100)))
                        .using(SizeTransform(clip = false))
                },
                label = "fastScrollLabel",
            ) { text ->
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = 8.dp),
                    style = when {
                        text.length > 4 -> MaterialTheme.typography.titleMedium
                        text.length > 2 -> MaterialTheme.typography.headlineSmall
                        else -> MaterialTheme.typography.headlineLarge
                    },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * A rounded body with a tip in the middle of its end side. The body stretches to fit longer
 * labels while keeping the tip the same shape.
 */
private object TeardropShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val radius = size.height / 2f
        val tipWidth = with(density) { BUBBLE_TIP_WIDTH.toPx() }
        val nearX = if (rtl) tipWidth + radius else size.width - tipWidth - radius
        val farX = if (rtl) size.width - radius else radius
        val tip = Offset(if (rtl) 0f else size.width, radius)
        val tangent = Math.toDegrees(acos((radius / (radius + tipWidth)).toDouble())).toFloat()
        val turn = if (rtl) 1f else -1f
        val nearEnd = Rect(nearX - radius, 0f, nearX + radius, size.height)
        val farEnd = Rect(farX - radius, 0f, farX + radius, size.height)
        val path = Path().apply {
            moveTo(tip.x, tip.y)
            arcTo(nearEnd, if (rtl) 180f + tangent else -tangent, turn * (90f - tangent), false)
            arcTo(farEnd, -90f, turn * 180f, false)
            arcTo(nearEnd, 90f, turn * (90f - tangent), false)
            close()
        }
        return Outline.Generic(path)
    }
}

private const val HIDE_DELAY_MS = 1500L
private val STRIP_WIDTH = 24.dp
private val PRECISION_DISTANCE = 64.dp
private val THUMB_HEIGHT = 40.dp

/** How far above and below the thumb a touch still grabs it: 48 dp in all, a comfortable target. */
private val THUMB_TOUCH_SLOP = 4.dp
private val THUMB_WIDTH = 4.dp
private val THUMB_WIDTH_ACTIVE = 8.dp
private val BUBBLE_HEIGHT = 72.dp

/** A sharp 90 degree tip extends 0.207 diameters past the rounded body. */
private val BUBBLE_TIP_WIDTH = BUBBLE_HEIGHT * ((sqrt(2f) - 1f) / 2f)
private val BUBBLE_WIDE_TEXT_WIDTH = 136.dp
private val BUBBLE_GAP = 8.dp
private val BUBBLE_ELEVATION = 6.dp

/** Fractions this close to the bottom count as the end, since a finger rarely hits the last pixel. */
private const val SNAP_TO_END = 0.995f
