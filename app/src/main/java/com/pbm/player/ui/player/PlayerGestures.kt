package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.SkipDirection
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** What a gesture on a player screen can do. [None] means the gesture isn't detected at all. */
enum class PlayerGestureAction {
    None, PlayPause, Next, Previous, ShowAlbum, ShowArtist, OpenPlayer, ClosePlayer,
    QueueBack, QueueFront, SeekBackTenSeconds, SeekForwardTenSeconds,
}

/** The action's name, as the gesture settings list it and screen readers offer it. */
@Composable
internal fun PlayerGestureAction.label(): String = when (this) {
    PlayerGestureAction.None -> "None"
    PlayerGestureAction.PlayPause -> "Play / pause"
    PlayerGestureAction.Next -> "Next track"
    PlayerGestureAction.Previous -> "Previous track"
    PlayerGestureAction.ShowAlbum -> "Open album"
    PlayerGestureAction.ShowArtist -> "Open artist"
    PlayerGestureAction.OpenPlayer -> "Open Now Playing"
    PlayerGestureAction.ClosePlayer -> "Close Now Playing"
    PlayerGestureAction.QueueBack -> "Add to end of queue"
    PlayerGestureAction.QueueFront -> "Play next"
    PlayerGestureAction.SeekBackTenSeconds -> stringResource(R.string.player_seek_back_ten_seconds)
    PlayerGestureAction.SeekForwardTenSeconds -> stringResource(R.string.player_seek_forward_ten_seconds)
}

/**
 * What every gesture on the player screens does, as one plain value so it can later come from a
 * user setting (pass the stored value to the screens' `gestures` parameter).
 *
 * Extension point: add a field per new gesture and handle it in the screen that detects it.
 */
data class PlayerGestures(
    val artworkTap: PlayerGestureAction = PlayerGestureAction.PlayPause,
    val artworkDoubleTap: PlayerGestureAction = PlayerGestureAction.ShowAlbum,
    val artworkLongPress: PlayerGestureAction = PlayerGestureAction.ShowArtist,
    val artworkSwipeLeft: PlayerGestureAction = PlayerGestureAction.Next,
    val artworkSwipeRight: PlayerGestureAction = PlayerGestureAction.Previous,
    val nowPlayingSwipeDown: PlayerGestureAction = PlayerGestureAction.ClosePlayer,
    val miniPlayerSwipeLeft: PlayerGestureAction = PlayerGestureAction.Next,
    val miniPlayerSwipeRight: PlayerGestureAction = PlayerGestureAction.Previous,
    val miniPlayerSwipeUp: PlayerGestureAction = PlayerGestureAction.OpenPlayer,
    val listSwipeLeft: PlayerGestureAction = PlayerGestureAction.QueueBack,
    val listSwipeRight: PlayerGestureAction = PlayerGestureAction.QueueFront,
    val queueSwipeLeft: PlayerGestureAction = PlayerGestureAction.QueueBack,
    val queueSwipeRight: PlayerGestureAction = PlayerGestureAction.QueueFront,
) {
    companion object {
        val Default = PlayerGestures()
    }
}

/**
 * Performs [action]: player commands go to [actions], navigation to the callbacks.
 * Extension point: handle new [PlayerGestureAction]s here.
 */
fun performPlayerGesture(
    action: PlayerGestureAction,
    actions: PlayerActions,
    onOpenPlayer: () -> Unit = {},
    onClosePlayer: () -> Unit = {},
    onShowAlbum: () -> Unit = {},
    onShowArtist: () -> Unit = {},
) {
    when (action) {
        PlayerGestureAction.None -> Unit
        PlayerGestureAction.PlayPause -> actions.togglePlayPause()
        PlayerGestureAction.Next -> actions.skipToNext()
        PlayerGestureAction.Previous -> actions.skipToPrevious()
        PlayerGestureAction.SeekBackTenSeconds -> actions.seekBy(-10_000L)
        PlayerGestureAction.SeekForwardTenSeconds -> actions.seekBy(10_000L)
        PlayerGestureAction.ShowAlbum -> onShowAlbum()
        PlayerGestureAction.ShowArtist -> onShowArtist()
        PlayerGestureAction.OpenPlayer -> onOpenPlayer()
        PlayerGestureAction.ClosePlayer -> onClosePlayer()
        PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront -> Unit
    }
}

// region Motion

/** Material "emphasized decelerate"-like curve: quick start, long soft landing. */
internal val PlayerEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

internal const val SKIP_ANIMATION_MS = 350

/** Where a dragged element settles back to: gentle, with a hint of overshoot. */
internal fun <T> dragSpring() = spring<T>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)

/**
 * Slides the old content out and the new content in, [fraction] of the container's width, in
 * [direction] (Forward: new comes from the right), with a crossfade.
 */
internal fun skipTransform(direction: SkipDirection, fraction: Float = 1f, clip: Boolean = true): ContentTransform {
    val sign = if (direction == SkipDirection.Forward) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInHorizontally(tween(SKIP_ANIMATION_MS, easing = PlayerEasing)) {
            (it * fraction).toInt() * sign
        } + fadeIn(tween(SKIP_ANIMATION_MS, easing = PlayerEasing)),
        initialContentExit = slideOutHorizontally(tween(SKIP_ANIMATION_MS, easing = PlayerEasing)) {
            -(it * fraction).toInt() * sign
        } + fadeOut(tween(SKIP_ANIMATION_MS / 2, easing = PlayerEasing)),
        sizeTransform = SizeTransform(clip = clip),
    )
}

/** Play/pause icon that morphs (crossfade + scale) between its two states. */
@Composable
internal fun AnimatedPlayPauseIcon(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    contentDescribed: Boolean = true,
) {
    AnimatedContent(
        targetState = isPlaying,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(200, delayMillis = 60)) + scaleIn(tween(250, easing = PlayerEasing), initialScale = 0.6f))
                .togetherWith(fadeOut(tween(120)) + scaleOut(tween(200), targetScale = 0.6f))
        },
        label = "playPauseIcon",
    ) { playing ->
        Icon(
            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (contentDescribed) {
                stringResource(if (playing) R.string.player_pause else R.string.player_play)
            } else {
                null
            },
            modifier = iconModifier,
        )
    }
}

// endregion

// region Drag helpers

/** A draggable offset in pixels that follows the finger instantly and animates back afterwards. */
@Stable
internal class DragOffset(private val scope: CoroutineScope) {
    private val animatable = Animatable(0f)
    val value: Float get() = animatable.value

    fun dragBy(delta: Float, min: Float, max: Float) {
        // Undispatched so the offset is already updated when the next drag event arrives.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { animatable.snapTo((value + delta).coerceIn(min, max)) }
    }

    fun springBack() {
        scope.launch { animatable.animateTo(0f, dragSpring()) }
    }

    fun snapTo(value: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { animatable.snapTo(value) }
    }

    /**
     * Carries on to [target] (e.g. off the screen) starting at the finger's [velocity], so letting
     * go of a fling doesn't pause before the content leaves.
     */
    fun flingTo(target: Float, velocity: Float) {
        scope.launch {
            animatable.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                initialVelocity = velocity,
            )
        }
    }
}

@Composable
internal fun rememberDragOffset(): DragOffset {
    val scope = rememberCoroutineScope()
    return remember { DragOffset(scope) }
}

/** Speed (px/s) above which a drag counts as a fling, whatever the distance. */
@Composable
private fun flingVelocityPx(): Float = with(LocalDensity.current) { FLING_VELOCITY.toPx() }

private val FLING_VELOCITY = 800.dp

/**
 * Horizontal drag that moves [offset]. On release, a drag past [thresholdFraction] of the width
 * (or a fling) calls [onSwipeLeft] / [onSwipeRight] when that direction is enabled; the offset
 * always springs back to 0 afterwards (the caller's content transition takes over).
 */
@Composable
internal fun Modifier.horizontalSwipe(
    offset: DragOffset,
    canSwipeLeft: Boolean,
    canSwipeRight: Boolean,
    thresholdFraction: Float,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
): Modifier {
    if (!canSwipeLeft && !canSwipeRight) return this
    var width by remember { mutableIntStateOf(0) }
    val flingPx = flingVelocityPx()
    val left by rememberUpdatedState(onSwipeLeft)
    val right by rememberUpdatedState(onSwipeRight)
    val state = rememberDraggableState { delta ->
        offset.dragBy(delta, min = if (canSwipeLeft) -width.toFloat() else 0f, max = if (canSwipeRight) width.toFloat() else 0f)
    }
    return this
        .onSizeChanged { width = it.width }
        .draggable(
            state = state,
            orientation = Orientation.Horizontal,
            onDragStopped = { velocity ->
                val fling = abs(velocity) > flingPx
                val toLeft = if (fling) velocity < 0 else offset.value < 0
                val commit = fling || abs(offset.value) > thresholdFraction * width
                if (commit) {
                    if (toLeft && canSwipeLeft) left() else if (!toLeft && canSwipeRight) right()
                }
                offset.springBack()
            },
        )
}

/**
 * Vertical drag that moves [offset] in the directions with callbacks. A drag past
 * [thresholdFraction] of the height, or a fling, calls the matching callback. The offset springs
 * back unless [exitOnSwipeDown] is enabled and a downward swipe commits.
 */
@Composable
internal fun Modifier.verticalSwipe(
    offset: DragOffset,
    thresholdFraction: Float,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    exitOnSwipeDown: Boolean = false,
): Modifier {
    if (onSwipeUp == null && onSwipeDown == null) return this
    var height by remember { mutableIntStateOf(0) }
    val flingPx = flingVelocityPx()
    val state = rememberDraggableState { delta ->
        offset.dragBy(
            delta,
            min = if (onSwipeUp != null) -height.toFloat() else 0f,
            max = if (onSwipeDown != null) height.toFloat() else 0f,
        )
    }
    return this
        .onSizeChanged { height = it.height }
        .draggable(
            state = state,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val fling = abs(velocity) > flingPx
                val down = if (fling) velocity > 0f else offset.value > 0f
                val swipe = if (down) onSwipeDown else onSwipeUp
                val commit = swipe != null && (fling || abs(offset.value) > thresholdFraction * height)
                if (commit && down && exitOnSwipeDown) {
                    offset.flingTo(height.toFloat(), velocity)
                } else {
                    offset.springBack()
                }
                if (commit) swipe?.invoke()
            },
        )
}

/**
 * Tap, double tap and long press; a null callback means that gesture isn't detected. Without a
 * double-tap callback a tap fires immediately instead of waiting out the double-tap timeout.
 */
@Composable
internal fun Modifier.tapGestures(
    onTap: (() -> Unit)?,
    onDoubleTap: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
): Modifier {
    if (onTap == null && onDoubleTap == null && onLongPress == null) return this
    val tap by rememberUpdatedState(onTap)
    val double by rememberUpdatedState(onDoubleTap)
    val long by rememberUpdatedState(onLongPress)
    return pointerInput(onTap != null, onDoubleTap != null, onLongPress != null) {
        detectTapGestures(
            onTap = if (onTap != null) ({ tap?.invoke() }) else null,
            onDoubleTap = if (onDoubleTap != null) ({ double?.invoke() }) else null,
            onLongPress = if (onLongPress != null) ({ long?.invoke() }) else null,
        )
    }
}

// endregion
