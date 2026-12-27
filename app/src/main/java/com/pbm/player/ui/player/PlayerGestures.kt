package com.pbm.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** What a gesture on a player screen can do. [None] means the gesture isn't detected at all. */
enum class PlayerGestureAction {
    None, PlayPause, Next, Previous, ShowAlbum, ShowArtist, OpenPlayer, ClosePlayer,
    QueueBack, QueueFront, SeekBackTenSeconds, SeekForwardTenSeconds, Favorite,
}

/** The action's name, as the gesture settings list it and screen readers offer it. */
@Composable
internal fun PlayerGestureAction.label(): String = stringResource(
    when (this) {
        PlayerGestureAction.None -> R.string.gesture_action_none
        PlayerGestureAction.PlayPause -> R.string.gesture_action_play_pause
        PlayerGestureAction.Next -> R.string.player_next
        PlayerGestureAction.Previous -> R.string.player_previous
        PlayerGestureAction.ShowAlbum -> R.string.gesture_action_show_album
        PlayerGestureAction.ShowArtist -> R.string.gesture_action_show_artist
        PlayerGestureAction.OpenPlayer -> R.string.gesture_action_open_player
        PlayerGestureAction.ClosePlayer -> R.string.gesture_action_close_player
        PlayerGestureAction.QueueBack -> R.string.queue_add_end
        PlayerGestureAction.QueueFront -> R.string.queue_play_next
        PlayerGestureAction.SeekBackTenSeconds -> R.string.player_seek_back_ten_seconds
        PlayerGestureAction.SeekForwardTenSeconds -> R.string.player_seek_forward_ten_seconds
        PlayerGestureAction.Favorite -> R.string.favorite_toggle
    },
)

/**
 * Where a gesture can be made. [actions] are those that do something there; the settings offer no
 * others. An action saved before that still loads, and does what [performPlayerGesture] makes of it.
 */
internal enum class GesturePlace(vararg without: PlayerGestureAction) {
    /** Now Playing and its artwork: the player is open already, and only rows can be queued. */
    NowPlaying(PlayerGestureAction.OpenPlayer, PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront),
    MiniPlayer(PlayerGestureAction.ClosePlayer, PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront),
    /** Song rows are never on Now Playing. */
    SongRow(PlayerGestureAction.ClosePlayer),
    /** The queue covers Now Playing, so opening that closes the queue. */
    QueueRow,
    ;

    val actions: List<PlayerGestureAction> = PlayerGestureAction.entries - without.toSet()
}

/** For screen readers, which can't make the gestures of a [place]: the [actions] set for them, by name. */
@Composable
internal fun gestureAccessibilityActions(
    place: GesturePlace,
    vararg actions: PlayerGestureAction,
    onAction: (PlayerGestureAction) -> Unit,
): List<CustomAccessibilityAction> =
    actions.filter { it != PlayerGestureAction.None && it in place.actions }.distinct().map { action ->
        CustomAccessibilityAction(action.label()) { onAction(action); true }
    }

/**
 * What every gesture on the player screens, song rows and queue rows does. The user chooses in the
 * gesture settings.
 *
 * Extension point: add a field per new gesture, list it in the settings' `GestureSettings`, and
 * handle it in the screen that detects it.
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
        PlayerGestureAction.Favorite -> actions.toggleFavorite()
        PlayerGestureAction.ShowAlbum -> onShowAlbum()
        PlayerGestureAction.ShowArtist -> onShowArtist()
        PlayerGestureAction.OpenPlayer -> onOpenPlayer()
        PlayerGestureAction.ClosePlayer -> onClosePlayer()
        PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront -> Unit
    }
}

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

    fun springBack(spec: AnimationSpec<Float> = dragSpring()) {
        scope.launch { animatable.animateTo(0f, spec) }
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

/** Where a dragged element settles back to: gentle, with a hint of overshoot. */
private fun dragSpring() = spring<Float>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)

@Composable
internal fun rememberDragOffset(): DragOffset {
    val scope = rememberCoroutineScope()
    return remember { DragOffset(scope) }
}

/** Speed (per second) above which a drag counts as a fling, whatever the distance. */
internal val FLING_VELOCITY = 800.dp

/** [FLING_VELOCITY] in px/s. */
@Composable
internal fun flingVelocityPx(): Float = with(LocalDensity.current) { FLING_VELOCITY.toPx() }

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
                if (commit) swipe()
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
