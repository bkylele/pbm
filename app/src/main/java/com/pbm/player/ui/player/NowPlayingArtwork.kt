package com.pbm.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.pbm.player.R
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.components.Emphasized
import com.pbm.player.ui.components.PreloadPlayerArtwork
import com.pbm.player.ui.components.playerArtworkRequest
import com.pbm.player.ui.components.playerArtworkSize
import com.pbm.player.ui.components.rememberLivePosition
import com.pbm.player.ui.player.style.CoverPose
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SkipAnimation
import com.pbm.player.ui.player.style.StyledCover
import com.pbm.player.ui.player.style.clipToSides
import com.pbm.player.ui.player.style.coverPlace
import com.pbm.player.ui.player.style.pose
import com.pbm.player.ui.player.style.rememberPlayClock
import com.pbm.player.ui.player.style.tonearm
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SWIPE_DRAG_FRACTION = 0.3f
private const val ARTWORK_PLAY_PAUSE_MS = 260
private const val PAUSED_ARTWORK_SCALE = 0.94f
private const val SKIP_CONFIRMATION_MS = 1_500L
internal const val NOW_PLAYING_COVER_TAG = "nowPlayingCover"
internal const val TURNTABLE_ARM_TAG = "turntableArm"

private data class Cover(val entryId: String?, val artwork: Any?)

/** [ahead] holds the covers after [right], for animations that show more than one. */
private data class CoverNeighbors(val left: Cover?, val current: Cover, val right: Cover?, val ahead: List<Cover> = emptyList())
private data class CoverSwipe(val step: Int, val targetEntryId: String?, val direction: SkipDirection)

private fun QueueEntry.toCover() = Cover(entryId, artwork)

/**
 * Keeps the covers at fixed page positions with one shared scroll offset, from which
 * [PlayerStyle.skip] works out where each one is drawn. [positionMs] is read only when a swipe
 * ends (does "previous" restart the song?) and while drawing, never while composing. [fadeSides]
 * is for a pane beside something else, where covers can't leave over the edge of the screen.
 */
@Composable
internal fun NowPlayingArtwork(
    state: PlayerUiState,
    gestures: PlayerGestures,
    onAction: (PlayerGestureAction) -> Unit,
    modifier: Modifier,
    coverModifier: Modifier,
    positionMs: () -> Long = { state.positionMs },
    style: PlayerStyle = PlayerStyle.Default,
    fadeSides: Boolean = false,
) {
    val animation = style.skip
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val paused = state.hasTrack && !state.isPlaying
    val badge = remember { Animatable(if (paused) 1f else 0f) }
    var wasPaused by remember { mutableStateOf(paused) }
    // All artwork pages share one scale so a swipe keeps the same size when the queue advances.
    val artworkScale by animateFloatAsState(
        targetValue = if (paused) PAUSED_ARTWORK_SCALE else 1f,
        animationSpec = tween(ARTWORK_PLAY_PAUSE_MS, easing = Emphasized),
        label = "artworkPlayPauseScale",
    )

    // Follow playback state so every pause control shows the same feedback on the artwork.
    LaunchedEffect(state.hasTrack, paused) {
        if (!state.hasTrack) {
            wasPaused = false
            badge.snapTo(0f)
            return@LaunchedEffect
        }
        if (!paused && !wasPaused) return@LaunchedEffect

        wasPaused = paused
        if (badge.value < 1f) badge.animateTo(1f, tween(BADGE_IN_MS, easing = Emphasized))
        if (!paused) {
            delay(BADGE_HOLD_MS)
            badge.animateTo(0f, tween(BADGE_OUT_MS))
        }
    }

    val leftAction = gestures.artworkSwipeLeft
    val rightAction = gestures.artworkSwipeRight
    val none = PlayerGestureAction.None
    val current = Cover(state.currentEntryId ?: state.currentTrackId, state.currentArtwork)
    val next = state.next?.toCover()
    val previous = state.previous?.toCover()
    fun neighbor(action: PlayerGestureAction) = when (action) {
        PlayerGestureAction.Next -> next
        PlayerGestureAction.Previous -> previous
        else -> null
    }?.takeUnless { it.entryId == current.entryId }
    // Other animations than the plain slide show the songs on either side even when the swipes do
    // something else, and some show a few more behind the next one.
    val showsSides = animation != SkipAnimation.Slide &&
        leftAction != PlayerGestureAction.Previous && rightAction != PlayerGestureAction.Next
    val right = neighbor(leftAction) ?: if (showsSides) neighbor(PlayerGestureAction.Next) else null
    val latest = CoverNeighbors(
        left = neighbor(rightAction) ?: if (showsSides) neighbor(PlayerGestureAction.Previous) else null,
        current = current,
        right = right,
        ahead = if (right != null && right.entryId == next?.entryId) coversAfter(right, state, animation.coversAhead - 1) else emptyList(),
    )

    var neighbors by remember { mutableStateOf(latest) }
    var page by remember { mutableIntStateOf(0) }
    var position by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableStateOf(emptyMap<Int, Cover>()) }
    var slideJob by remember { mutableStateOf<Job?>(null) }
    var confirmationJob by remember { mutableStateOf<Job?>(null) }
    var pendingSwipe by remember { mutableStateOf<CoverSwipe?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var dragDistance by remember { mutableFloatStateOf(0f) }
    // The cover a drag started from (counting a skip still waiting for the player).
    var dragOrigin by remember { mutableIntStateOf(0) }

    var viewportWidth by remember { mutableIntStateOf(0) }
    // Read only in callbacks and as the decode size, so resizing the cover doesn't recompose it.
    var coverSize by remember { mutableStateOf(IntSize.Zero) }
    val decodeSize by remember { derivedStateOf { playerArtworkSize(coverSize) } }
    val context = LocalContext.current
    // At rest each neighboring cover's inner edge sits just outside the viewport.
    fun pageWidth(width: Float) = maxOf(width, (viewportWidth + width) / 2f, 1f)
    /** How far the finger moves for one page. */
    fun dragWidth() = coverSize.width.toFloat().let { width -> animation.dragSpan?.let { (it * width).coerceAtLeast(1f) } ?: pageWidth(width) }
    // Pages per second, so that an animation taking over from another, or from the finger, keeps its speed.
    val speed = remember { mutableFloatStateOf(0f) }
    val flingVelocityPx = flingVelocityPx()
    val livePosition = rememberLivePosition(positionMs, state.isPlaying)
    val artworkLabel = stringResource(R.string.player_artwork)
    val gestureActions = artworkAccessibilityActions(gestures, onAction)
    val currentPosition by rememberUpdatedState(positionMs)
    val duration by rememberUpdatedState(state.durationMs)
    val progress = remember { { if (duration > 0) currentPosition().toFloat() / duration else 0f } }

    fun settle(targetPage: Int = page) {
        slideJob?.cancel()
        if (position == targetPage.toFloat()) {
            speed.floatValue = 0f
            leaving = emptyMap()
            return
        }
        slideJob = scope.launch {
            animate(position, targetPage.toFloat(), if (animation.springy) speed.floatValue else 0f, animation.settle) { value, velocity ->
                position = value
                speed.floatValue = velocity
            }
            speed.floatValue = 0f
            leaving = emptyMap()
        }
    }

    LaunchedEffect(latest) {
        val old = neighbors.current
        val oldLeft = neighbors.left
        neighbors = latest
        if (current.entryId == old.entryId) return@LaunchedEffect

        val swipe = pendingSwipe?.takeIf {
            it.targetEntryId == current.entryId || it.direction == state.skipDirection
        }
        pendingSwipe = null
        confirmationJob?.cancel()
        if (old.entryId == null || current.entryId == null) {
            slideJob?.cancel()
            speed.floatValue = 0f
            position = page.toFloat()
            leaving = emptyMap()
            return@LaunchedEffect
        }

        // Keep the old cover at its original position even if playback removes it from the queue.
        leaving = leaving + (page to old)
        val step = swipe?.step ?: if (state.skipDirection == SkipDirection.Forward) 1 else -1
        // The cover on its left may still be in view; it leaves with it. (Going back, the covers
        // on the right are among the new ones.)
        if (step > 0 && oldLeft != null && animation != SkipAnimation.Slide) leaving = leaving + (page - 1 to oldLeft)
        // Skipping quickly never lets the animation finish: forget covers that are long out of sight.
        leaving = leaving.filterKeys { abs(it - position) <= FURTHEST_VISIBLE }
        page += step
        // Confirmation promotes the preloaded cover in place. The gesture already started its
        // animation, so restarting the tween here would introduce a second acceleration.
        if (!dragging && (swipe == null || slideJob?.isActive != true)) settle()
    }

    val dragState = rememberDraggableState { delta ->
        dragDistance += delta
        val minimum = if (rightAction == none) page else page - 1
        val maximum = if (leftAction == none) page else page + 1
        position = (position - delta / dragWidth()).coerceIn(
            minOf(position, minimum.toFloat()),
            maxOf(position, maximum.toFloat()),
        )
    }
    Box(
        modifier = modifier
            .onSizeChanged { viewportWidth = it.width }
            .then(if (animation == SkipAnimation.Slide) Modifier.clipToBounds() else Modifier.clipToSides(fadeSides))
            .semantics {
                contentDescription = artworkLabel
                // TalkBack can't swipe or double-tap the artwork; it offers the same actions.
                if (gestureActions.isNotEmpty()) customActions = gestureActions
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = leftAction != none || rightAction != none,
                onDragStarted = {
                    slideJob?.cancel()
                    dragging = true
                    dragDistance = 0f
                    dragOrigin = page + (pendingSwipe?.step ?: 0)
                },
                onDragStopped = { velocity ->
                    dragging = false
                    speed.floatValue = (-velocity / dragWidth()).coerceIn(-MAX_THROW_SPEED, MAX_THROW_SPEED)
                    val fling = abs(velocity) > flingVelocityPx
                    // A quick flick goes its own way, even back past where the drag began.
                    val swipedLeft = if (fling) velocity < 0f else dragDistance < 0f
                    val action = if (swipedLeft) leftAction else rightAction
                    // If the song changed under the finger (say the last one ended), the drag was
                    // aimed at covers that have moved on: settle on the new song, don't skip it.
                    val songChanged = page + (pendingSwipe?.step ?: 0) != dragOrigin
                    val committed = !songChanged &&
                        (fling || abs(dragDistance) > SWIPE_DRAG_FRACTION * coverSize.width)
                    if (committed && action != none) {
                        confirmationJob?.cancel()
                        pendingSwipe = null
                        // The player decides from where playback is now, not its last report.
                        val restartsTrack = action == PlayerGestureAction.Previous &&
                            livePosition() > state.maxSeekToPreviousPositionMs
                        val target = if (restartsTrack) null else neighbor(action)
                        if (target != null) {
                            pendingSwipe = CoverSwipe(
                                step = if (swipedLeft) 1 else -1,
                                targetEntryId = target.entryId,
                                direction = if (action == PlayerGestureAction.Next) SkipDirection.Forward else SkipDirection.Backward,
                            )
                            confirmationJob = scope.launch {
                                delay(SKIP_CONFIRMATION_MS)
                                pendingSwipe = null
                                // A rejected command or a changed queue leaves the old item current.
                                if (!dragging) settle()
                            }
                        }
                        settle(page + (pendingSwipe?.step ?: 0))
                        onAction(action)
                    } else {
                        settle(page + (pendingSwipe?.step ?: 0))
                    }
                },
            )
            .tapGestures(
                onTap = gestures.artworkTap.takeIf { it != none }?.let { action -> { onAction(action) } },
                onDoubleTap = gestures.artworkDoubleTap.takeIf { it != none }?.let { action -> { onAction(action) } },
                onLongPress = gestures.artworkLongPress.takeIf { it != none }?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onAction(action)
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(coverModifier.onSizeChanged { coverSize = it }) {
            // Offscreen neighbors load at the display size. A confirmed neighbor keeps its
            // composition and loaded image as it becomes current.
            val covers = buildMap {
                neighbors.left?.let { put(page - 1, it) }
                neighbors.right?.let { put(page + 1, it) }
                neighbors.ahead.forEachIndexed { i, cover -> put(page + 2 + i, cover) }
                putAll(leaving)
                put(page, neighbors.current)
            }
            // The player is at another song already, and the covers are about to move to it.
            val songChanging = current.entryId != neighbors.current.entryId
            val currentlyChanging by rememberUpdatedState(songChanging)
            covers.forEach { (index, cover) ->
                key(index, cover.entryId) {
                    // Before the first layout there is no size yet: the picture is decoded for
                    // the first measured size, then again only if the size step grows.
                    val request = remember(context, cover.artwork, decodeSize) {
                        cover.artwork?.let { playerArtworkRequest(context, it, decodeSize).build() }
                    }
                    val pose = remember { CoverPose() }
                    val isCurrent = index == page
                    // How far the song had played when it was last the current one: a cassette
                    // on its way out keeps its tape as it was.
                    val played = remember { FloatArray(1) }
                    StyledCover(
                        shape = style.cover,
                        model = request,
                        // Its own clock: the last record slows down while the new one spins up.
                        clock = rememberPlayClock(state.isPlaying && isCurrent, enabled = style.cover.animated),
                        modifier = Modifier
                            .matchParentSize()
                            .coverPlace(animation, style.cover, index, { position }, { artworkScale }, ::pageWidth, pose)
                            .then(if (isCurrent) Modifier.testTag(NOW_PLAYING_COVER_TAG) else Modifier),
                        shade = {
                            // The pose object isn't state; reading the scroll makes this follow it.
                            position
                            pose.shade
                        },
                        progress = {
                            if (isCurrent && !songChanging) played[0] = progress()
                            played[0]
                        },
                    )
                }
            }
            if (style.cover == CoverShape.Vinyl) {
                TurntableArm(
                    playing = state.isPlaying,
                    animation = animation,
                    changing = { currentlyChanging || abs(position - page) > ARM_LIFTS_AT },
                    scale = { artworkScale },
                    progress = progress,
                    modifier = Modifier.matchParentSize().zIndex(ABOVE_COVERS),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .zIndex(ABOVE_COVERS)
                    .size(BADGE_SIZE)
                    .graphicsLayer {
                        alpha = badge.value
                        scaleX = BADGE_MIN_SCALE + (1f - BADGE_MIN_SCALE) * badge.value
                        scaleY = scaleX
                    }
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (paused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(BADGE_SIZE / 2),
                )
            }
        }
    }

    val composedArtwork = listOf(latest.current.artwork, latest.left?.artwork, latest.right?.artwork) + latest.ahead.map { it.artwork }
    PreloadPlayerArtwork(state.upcomingArtwork.distinct().filterNot { it in composedArtwork }, decodeSize)
}

/** Up to [count] covers of the songs that play after [cover], the next song's. */
private fun coversAfter(cover: Cover, state: PlayerUiState, count: Int): List<Cover> {
    if (count <= 0) return emptyList()
    val upcoming = (state.queued.asSequence() + state.upcomingContext).take(count + 1).map { it.toCover() }.toList()
    return if (upcoming.firstOrNull()?.entryId == cover.entryId) upcoming.drop(1) else emptyList()
}

/** The turntable's arm: on the record while it plays, and lifted aside while records are [changing]. */
@Composable
private fun TurntableArm(
    playing: Boolean,
    animation: SkipAnimation,
    changing: () -> Boolean,
    scale: () -> Float,
    progress: () -> Float,
    modifier: Modifier,
) {
    val lifted by remember { derivedStateOf(changing) }
    val down by animateFloatAsState(
        targetValue = if (playing && !lifted) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = if (lifted) Spring.StiffnessMediumLow else Spring.StiffnessLow),
        label = "tonearm",
    )
    // The arm lifts off where the last song was, not where the new one starts.
    val groove = remember { FloatArray(1) }
    // Where the current record rests in this animation.
    val rest = remember(animation) { CoverPose().also { animation.pose(0f, it) } }
    Spacer(
        modifier
            .testTag(TURNTABLE_ARM_TAG)
            .graphicsLayer {
                translationY = rest.y * size.width
                scaleX = rest.scale * scale()
                scaleY = scaleX
                transformOrigin = TransformOrigin(rest.pivotX, rest.pivotY)
            }
            .tonearm(
                down = { down },
                progress = {
                    if (!lifted || down < ARM_IS_UP) groove[0] = progress()
                    groove[0]
                },
            ),
    )
}

/** The artwork's gestures as screen-reader actions, each named after what it does. */
@Composable
private fun artworkAccessibilityActions(
    gestures: PlayerGestures,
    onAction: (PlayerGestureAction) -> Unit,
): List<CustomAccessibilityAction> =
    listOf(
        gestures.artworkTap,
        gestures.artworkDoubleTap,
        gestures.artworkLongPress,
        gestures.artworkSwipeLeft,
        gestures.artworkSwipeRight,
    ).filter { it != PlayerGestureAction.None }.distinct().map { action ->
        CustomAccessibilityAction(action.label()) { onAction(action); true }
    }

private val BADGE_SIZE = 72.dp
private const val ABOVE_COVERS = 10f
/** No skip animation shows covers further than this many songs from the scroll position. */
private const val FURTHEST_VISIBLE = 3f
/** How far from resting on a song, in pages, the covers are when the turntable's arm lifts. */
private const val ARM_LIFTS_AT = 0.03f
/** How little of the way down is left when the arm counts as lifted. */
private const val ARM_IS_UP = 0.05f
/** Limits a hard flick, in pages per second, so the cover doesn't shoot far past its place. */
private const val MAX_THROW_SPEED = 6f
private const val BADGE_MIN_SCALE = 0.6f
private const val BADGE_IN_MS = 180
private const val BADGE_HOLD_MS = 250L
private const val BADGE_OUT_MS = 350
