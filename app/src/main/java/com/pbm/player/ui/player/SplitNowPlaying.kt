package com.pbm.player.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.window.layout.DisplayFeature
import androidx.window.layout.FoldingFeature
import com.pbm.player.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Whether Now Playing shows the player and the queue side by side, like YouTube Music on an
 * unfolded phone: a window at least [SPLIT_MIN_WINDOW_WIDTH_DP] wide that is held upright
 * (portrait), or one with a vertical fold (book posture, e.g. an unfolded Pixel Fold, whose
 * inner screen is wider than tall). Folding the phone shrinks the window below the minimum
 * width, so the usual layout comes back.
 */
internal fun isSplitPlayerWindow(widthDp: Int, heightDp: Int, features: List<DisplayFeature>): Boolean =
    widthDp >= SPLIT_MIN_WINDOW_WIDTH_DP && (heightDp >= widthDp || features.any {
        it is FoldingFeature && it.orientation == FoldingFeature.Orientation.VERTICAL
    })

/**
 * Where the divider between the player (start) and the queue (end) sits, as the player's share
 * of the width: 0 shows only the queue, 1 only the player. Survives configuration changes via
 * [rememberPlayerSplitState]; hoist it above the player screen to keep it while the player is
 * closed and reopened.
 */
@Stable
class PlayerSplitState(fraction: Float = DEFAULT_SPLIT_FRACTION, restoreFraction: Float = DEFAULT_SPLIT_FRACTION) {
    /** The player's share of the width, from 0 to 1. */
    var fraction by mutableFloatStateOf(fraction.coerceIn(0f, 1f))
        private set

    /** The last side-by-side position, which "show both" returns to. */
    var restoreFraction by mutableFloatStateOf(restoreFraction.coerceIn(0f, 1f))
        private set

    var isDragging by mutableStateOf(false)
        private set

    val isPlayerVisible: Boolean get() = fraction > 0f
    val isQueueVisible: Boolean get() = fraction < 1f

    private val mutex = MutatorMutex()

    /** Stops a running animation and hands the divider to the finger. */
    suspend fun startDrag() {
        mutex.mutate(MutatePriority.UserInput) { isDragging = true }
    }

    fun dragBy(deltaFraction: Float) {
        fraction = (fraction + deltaFraction).coerceIn(0f, 1f)
    }

    /** Snaps to the stop the release (and its fling) points to; see [splitSettleTarget]. */
    suspend fun settle(velocityFraction: Float, flingFraction: Float) {
        isDragging = false
        animateTo(splitSettleTarget(fraction, velocityFraction, flingFraction), velocityFraction)
    }

    suspend fun showBoth() = animateTo(restoreFraction.takeIf { it > 0f && it < 1f } ?: DEFAULT_SPLIT_FRACTION)

    suspend fun showPlayerOnly() = animateTo(1f)

    suspend fun showQueueOnly() = animateTo(0f)

    /** One side-by-side stop toward a larger player (1:2 -> 1:1 -> 2:1). */
    suspend fun enlargePlayer() {
        SPLIT_RATIO_STOPS.firstOrNull { it > fraction + STOP_TOLERANCE }?.let { animateTo(it) }
    }

    /** One side-by-side stop toward a larger queue (2:1 -> 1:1 -> 1:2). */
    suspend fun enlargeQueue() {
        SPLIT_RATIO_STOPS.lastOrNull { it < fraction - STOP_TOLERANCE }?.let { animateTo(it) }
    }

    /** The player's "Up Next" control: brings a hidden queue back; a visible one stays as it is. */
    suspend fun showQueue() {
        if (!isQueueVisible) showBoth()
    }

    suspend fun animateTo(target: Float, initialVelocity: Float = 0f) {
        val clamped = target.coerceIn(0f, 1f)
        mutex.mutate {
            if (clamped > 0f && clamped < 1f) restoreFraction = clamped
            animate(fraction, clamped, initialVelocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { value, _ ->
                fraction = value
            }
        }
    }

    companion object {
        val Saver = listSaver<PlayerSplitState, Float>(
            save = { listOf(it.fraction, it.restoreFraction) },
            restore = { PlayerSplitState(it[0], it[1]) },
        )
    }
}

@Composable
fun rememberPlayerSplitState(): PlayerSplitState = rememberSaveable(saver = PlayerSplitState.Saver) { PlayerSplitState() }

/**
 * Where the divider snaps when released at [fraction] with [velocity] (both as shares of the
 * width): the nearest of [SPLIT_STOPS] (a side full screen, or player to queue 1:2, 1:1, 2:1).
 * A fling at or above [flingVelocity] moves one stop in its direction instead.
 */
internal fun splitSettleTarget(fraction: Float, velocity: Float, flingVelocity: Float): Float {
    if (abs(velocity) >= flingVelocity) {
        return if (velocity > 0f) {
            SPLIT_STOPS.firstOrNull { it > fraction + STOP_TOLERANCE } ?: 1f
        } else {
            SPLIT_STOPS.lastOrNull { it < fraction - STOP_TOLERANCE } ?: 0f
        }
    }
    return SPLIT_STOPS.minBy { abs(it - fraction) }
}

/**
 * The player ([start]) and the queue ([end]) side by side, with a draggable divider between them,
 * like the resizable panes of the Claude app on foldables. Dragging resizes both; releasing near
 * an edge or flinging toward it shows one pane full screen, and the divider then waits at that
 * edge to bring the other pane back (drag it, or tap it).
 *
 * A pane narrower than the narrowest stop (a third of the width) keeps that layout and slides out
 * of view, fading, instead
 * of squeezing its contents further. A pane at zero width is not composed.
 */
@Composable
internal fun SplitPanes(
    state: PlayerSplitState,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showStart by remember(state) { derivedStateOf { state.isPlayerVisible } }
    val showEnd by remember(state) { derivedStateOf { state.isQueueVisible } }
    var width by remember { mutableIntStateOf(0) }
    Layout(
        modifier = modifier.onSizeChanged { width = it.width },
        content = {
            Box(Modifier.clipToBounds().testTag(SPLIT_START_PANE_TAG)) {
                if (showStart) Box(Modifier.paneContent({ width * NARROWEST_STOP }, alignEnd = true)) { start() }
            }
            Box(Modifier.clipToBounds().testTag(SPLIT_END_PANE_TAG)) {
                if (showEnd) Box(Modifier.paneContent({ width * NARROWEST_STOP }, alignEnd = false)) { end() }
            }
            SplitDivider(state, widthPx = { width })
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val height = constraints.maxHeight
        val dividerX = (state.fraction * totalWidth).roundToInt().coerceIn(0, totalWidth)
        val startPane = measurables[0].measure(Constraints.fixed(dividerX, height))
        val endPane = measurables[1].measure(Constraints.fixed(totalWidth - dividerX, height))
        val divider = measurables[2].measure(Constraints(maxWidth = totalWidth, maxHeight = height))
        layout(totalWidth, height) {
            startPane.place(0, 0)
            endPane.place(dividerX, 0)
            // At an edge the handle stays fully on screen, so it can be grabbed to bring the pane back.
            val handleX = (dividerX - divider.width / 2).coerceIn(0, (totalWidth - divider.width).coerceAtLeast(0))
            divider.place(handleX, (height - divider.height) / 2)
        }
    }
}

/**
 * Lays the pane's content out at least [minWidthPx] wide, aligned to the divider's side so a
 * narrowing pane slides its content out of view (the pane clips it), fading as it goes.
 */
private fun Modifier.paneContent(minWidth: () -> Float, alignEnd: Boolean) = layout { measurable, constraints ->
    val minWidthPx = minWidth()
    val paneWidth = constraints.maxWidth
    val contentWidth = maxOf(paneWidth, minWidthPx.roundToInt())
    val placeable = measurable.measure(Constraints.fixed(contentWidth, constraints.maxHeight))
    layout(paneWidth, constraints.maxHeight) {
        placeable.placeWithLayer(if (alignEnd) paneWidth - contentWidth else 0, 0) {
            alpha = if (minWidthPx <= 0f) 1f else (paneWidth / minWidthPx).coerceIn(0f, 1f)
        }
    }
}

@Composable
private fun SplitDivider(state: PlayerSplitState, widthPx: () -> Int) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val flingPx = with(LocalDensity.current) { SPLIT_FLING_VELOCITY.toPx() }
    val dragState = rememberDraggableState { delta ->
        val width = widthPx()
        if (width <= 0) return@rememberDraggableState
        val before = state.fraction
        state.dragBy(delta / width)
        val after = state.fraction
        // A tick as the divider passes a stop, where it would snap if let go.
        if (SPLIT_STOPS.any { stop -> (before < stop && after >= stop) || (before > stop && after <= stop) }) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    val active = state.isDragging
    val handleWidth by animateDpAsState(if (active) 6.dp else 4.dp, label = "splitHandleWidth")
    val handleHeight by animateDpAsState(if (active) 72.dp else 48.dp, label = "splitHandleHeight")
    val handleColor by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        label = "splitHandleColor",
    )

    val label = stringResource(R.string.player_split_divider)
    val bothLabel = stringResource(R.string.player_split_show_both)
    val playerLabel = stringResource(R.string.player_split_player_only)
    val queueLabel = stringResource(R.string.player_split_queue_only)
    val largerPlayerLabel = stringResource(R.string.player_split_larger_player)
    val largerQueueLabel = stringResource(R.string.player_split_larger_queue)
    // Only these three states matter to the semantics; reading them doesn't recompose per drag frame.
    val playerOnly by remember(state) { derivedStateOf { !state.isQueueVisible } }
    val queueOnly by remember(state) { derivedStateOf { !state.isPlayerVisible } }
    val canEnlargePlayer by remember(state) { derivedStateOf { state.isPlayerVisible && state.fraction < SPLIT_RATIO_STOPS.last() - STOP_TOLERANCE } }
    val canEnlargeQueue by remember(state) { derivedStateOf { state.isQueueVisible && state.fraction > SPLIT_RATIO_STOPS.first() + STOP_TOLERANCE } }
    val description = when {
        playerOnly -> playerLabel
        queueOnly -> queueLabel
        else -> bothLabel
    }
    // Parked at a screen edge, the handle shrinks to a strip along it, so it doesn't take the
    // touches meant for the pane beside it (a queue row's artwork, say).
    val touchWidth by animateDpAsState(
        if ((playerOnly || queueOnly) && !active) DIVIDER_EDGE_TOUCH_WIDTH else DIVIDER_TOUCH_WIDTH,
        label = "splitTouchWidth",
    )
    Box(
        modifier = Modifier
            .size(width = touchWidth, height = DIVIDER_TOUCH_HEIGHT)
            // At the screen edge, a drag on the handle moves it instead of triggering system Back.
            .systemGestureExclusion()
            .testTag(SPLIT_DIVIDER_TAG)
            .semantics {
                contentDescription = label
                stateDescription = description
                customActions = buildList {
                    if (playerOnly || queueOnly) add(CustomAccessibilityAction(bothLabel) { scope.launch { state.showBoth() }; true })
                    if (!playerOnly) add(CustomAccessibilityAction(playerLabel) { scope.launch { state.showPlayerOnly() }; true })
                    if (!queueOnly) add(CustomAccessibilityAction(queueLabel) { scope.launch { state.showQueueOnly() }; true })
                    if (canEnlargePlayer) add(CustomAccessibilityAction(largerPlayerLabel) { scope.launch { state.enlargePlayer() }; true })
                    if (canEnlargeQueue) add(CustomAccessibilityAction(largerQueueLabel) { scope.launch { state.enlargeQueue() }; true })
                }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = { state.startDrag() },
                onDragStopped = { velocity ->
                    val width = widthPx()
                    scope.launch {
                        state.settle(
                            velocityFraction = if (width > 0) velocity / width else 0f,
                            flingFraction = if (width > 0) flingPx / width else Float.MAX_VALUE,
                        )
                    }
                },
            )
            .pointerInput(state) {
                // A tap on the handle at an edge brings the hidden pane back.
                detectTapGestures(onTap = {
                    if (!state.isPlayerVisible || !state.isQueueVisible) scope.launch { state.showBoth() }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(handleWidth, handleHeight).background(handleColor, CircleShape))
    }
}

/** Narrowest window (in dp) that gets the side-by-side player; below it, the phone layout. */
internal const val SPLIT_MIN_WINDOW_WIDTH_DP = 600

/** Where the divider can rest, as the player's share of the width: queue only, 1:2, 1:1, 2:1, player only. */
internal val SPLIT_STOPS = listOf(0f, 1f / 3f, 0.5f, 2f / 3f, 1f)

/** The side-by-side stops (both panes showing). */
private val SPLIT_RATIO_STOPS = SPLIT_STOPS.filter { it > 0f && it < 1f }

/** A pane's narrowest resting share of the width; its content never lays out narrower. */
private val NARROWEST_STOP = SPLIT_RATIO_STOPS.first()

private const val DEFAULT_SPLIT_FRACTION = 0.5f
private const val STOP_TOLERANCE = 0.01f
private val SPLIT_FLING_VELOCITY = 800.dp
private val DIVIDER_TOUCH_WIDTH = 32.dp
private val DIVIDER_TOUCH_HEIGHT = 160.dp

/** Width of the handle's touch strip while it waits at a screen edge. */
private val DIVIDER_EDGE_TOUCH_WIDTH = 12.dp

internal const val SPLIT_DIVIDER_TAG = "splitDivider"
internal const val SPLIT_START_PANE_TAG = "splitPlayerPane"
internal const val SPLIT_END_PANE_TAG = "splitQueuePane"
