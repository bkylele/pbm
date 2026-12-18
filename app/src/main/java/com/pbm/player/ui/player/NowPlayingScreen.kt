package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.Emphasized
import com.pbm.player.ui.components.PreloadPlayerArtwork
import com.pbm.player.ui.components.playerArtworkRequest
import com.pbm.player.ui.components.playerArtworkSize
import com.pbm.player.ui.components.rememberArtworkColor
import com.pbm.player.ui.components.rememberLivePosition
import com.pbm.player.ui.theme.PbmTheme
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen now playing. Gestures (see [PlayerGestures]): the artwork reacts to tap, double
 * tap, long press and horizontal swipes, and a downward drag anywhere that no child consumes
 * moves the whole screen and closes it ([PlayerGestures.nowPlayingSwipeDown], via [onCollapse]).
 * When the swipe closes the screen its offset is not reset, so the navigation's exit animation
 * continues from where the finger left off.
 *
 * The playback position comes from [positionMs] (by default [PlayerUiState.positionMs]). Only
 * the seek bar and the artwork's swipe read it, and only when they need it, so a position update
 * doesn't recompose the rest of the screen.
 *
 * Extension points: [topBarActions] (e.g. an overflow menu), [gestures] (for a user
 * setting), and the sub-composables below which can be swapped out individually.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    positionMs: () -> Long = { state.positionMs },
    gestures: PlayerGestures = PlayerGestures.Default,
    onShowAlbum: () -> Unit = {},
    onShowArtist: () -> Unit = {},
    buttons: PlayerButtons = PlayerButtons.Default,
    topBarActions: @Composable RowScope.() -> Unit = {},
    showArtwork: Boolean = true,
    showTrackDetails: Boolean = true,
    onOpenQueue: () -> Unit = {},
    relativeSeeking: Boolean = false,
    tabletopFold: IntRect? = null,
    tabletopQueue: (@Composable () -> Unit)? = null,
    splitQueue: (@Composable () -> Unit)? = null,
    splitState: PlayerSplitState? = null,
) {
    val surface = MaterialTheme.colorScheme.surface
    val onAction = remember(actions, onCollapse, onShowAlbum, onShowArtist) {
        { action: PlayerGestureAction ->
            performPlayerGesture(
                action,
                actions,
                onClosePlayer = onCollapse,
                onShowAlbum = onShowAlbum,
                onShowArtist = onShowArtist,
            )
        }
    }
    val screenOffset = key(tabletopFold != null) { rememberDragOffset() }
    val closes = tabletopFold == null && gestures.nowPlayingSwipeDown == PlayerGestureAction.ClosePlayer
    // Like Spotify and YouTube Music, the screen takes on the artwork's color, fading from one
    // song's color to the next. Read only while drawing, so the fade doesn't recompose the screen.
    val artworkColor = rememberArtworkColor(state.currentArtwork)
    val tint = animateColorAsState(
        targetValue = artworkColor ?: MaterialTheme.colorScheme.primaryContainer,
        animationSpec = tween(COLOR_FADE_MS),
        label = "nowPlayingTint",
    )
    val swipeDown = gestures.nowPlayingSwipeDown.takeIf {
        it != PlayerGestureAction.None && (tabletopFold == null || tabletopQueue == null)
    }
    val backgroundModifier = modifier
        // Measure a swipe in the screen's own coordinates. Keep both panes anchored to the hinge.
        .verticalSwipe(
            offset = screenOffset,
            thresholdFraction = CLOSE_DRAG_FRACTION,
            onSwipeDown = swipeDown?.let { action -> { onAction(action) } },
            exitOnSwipeDown = closes,
        )
        .then(if (tabletopFold == null) Modifier.graphicsLayer { translationY = screenOffset.value } else Modifier)
        .fillMaxSize()
        .background(surface)
        .drawBehind {
            drawRect(Brush.verticalGradient(listOf(tint.value.copy(alpha = TINT_ALPHA), surface)))
        }
    val screenModifier = backgroundModifier.safeDrawingPadding()

    if (tabletopFold != null) {
        TabletopNowPlaying(
            fold = tabletopFold,
            state = state,
            positionMs = positionMs,
            actions = actions,
            gestures = gestures,
            onAction = onAction,
            onCollapse = onCollapse,
            onOpenQueue = onOpenQueue,
            showArtwork = showArtwork,
            showTrackDetails = showTrackDetails,
            relativeSeeking = relativeSeeking,
            topBarActions = topBarActions,
            queue = tabletopQueue,
            modifier = screenModifier,
        )
        return
    }

    if (splitQueue != null) {
        // Unfolded phone: the player and the queue side by side, each with its own system bar padding.
        val split = splitState ?: rememberPlayerSplitState()
        val scope = rememberCoroutineScope()
        val showQueue: () -> Unit = { scope.launch { split.showQueue() } }
        SplitPanes(
            state = split,
            modifier = backgroundModifier,
            start = {
                NowPlayingPlayer(
                    state, positionMs, actions, gestures, buttons, onAction, onCollapse, showQueue, showArtwork,
                    showTrackDetails, relativeSeeking, topBarActions, Modifier.fillMaxSize().safeDrawingPadding(),
                )
            },
            end = {
                val queueColor = MaterialTheme.colorScheme.surfaceContainerLow
                Box(
                    Modifier.fillMaxSize()
                        .drawBehind {
                            // The artwork's color carries over the divider and fades into the
                            // queue's. It narrows away as the player closes, so a full-screen
                            // queue has no tinted edge.
                            val blend = SPLIT_TINT_BLEND.toPx() * (split.fraction / SPLIT_TINT_FULL_FRACTION).coerceIn(0f, 1f)
                            if (blend < 1f) {
                                drawRect(queueColor)
                            } else {
                                drawRect(
                                    Brush.horizontalGradient(
                                        0f to queueColor.copy(alpha = 0f),
                                        0.45f to queueColor.copy(alpha = 0.55f),
                                        1f to queueColor,
                                        endX = blend,
                                    ),
                                )
                            }
                        }
                        .safeDrawingPadding(),
                ) {
                    splitQueue()
                }
            },
        )
        return
    }

    NowPlayingPlayer(
        state, positionMs, actions, gestures, buttons, onAction, onCollapse, onOpenQueue, showArtwork,
        showTrackDetails, relativeSeeking, topBarActions, screenModifier,
    )
}

/** The top bar, artwork, details and controls: the whole player on a phone, one pane when unfolded. */
@Composable
private fun NowPlayingPlayer(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    gestures: PlayerGestures,
    buttons: PlayerButtons,
    onAction: (PlayerGestureAction) -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    showArtwork: Boolean,
    showTrackDetails: Boolean,
    relativeSeeking: Boolean,
    topBarActions: @Composable RowScope.() -> Unit,
    modifier: Modifier,
) {
    Column(modifier = modifier) {
        NowPlayingTopBar(
            onCollapse = onCollapse,
            showClose = buttons.nowPlayingClose,
            hiddenButtonActions = hiddenButtonActions(state, actions, onCollapse, buttons),
            actions = topBarActions,
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * WIDE_LAYOUT_RATIO) {
                // Landscape / wide windows: artwork on the left, details and controls on the right.
                // Each side gets half the width, so the controls always keep room.
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showArtwork) {
                        NowPlayingArtwork(
                            state, gestures, onAction,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            coverModifier = Modifier.fillMaxHeight().aspectRatio(1f),
                            positionMs = positionMs,
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Scrolls instead of clipping in very short windows (e.g. split screen).
                        NowPlayingDetails(
                            state, positionMs, actions, buttons, showTrackDetails, onOpenQueue, relativeSeeking,
                            Modifier.verticalScroll(rememberScrollState()),
                        )
                    }
                }
            } else {
                // Artwork just below the top bar and the details just below the artwork; the
                // height left over goes under the controls, keeping them clear of the bottom
                // edge. On short screens the artwork shrinks so the controls still fit.
                Column(modifier = Modifier.fillMaxSize()) {
                    Spacer(Modifier.size(16.dp))
                    if (showArtwork) Box(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        NowPlayingArtwork(
                            state, gestures, onAction,
                            modifier = Modifier.fillMaxWidth(),
                            coverModifier = Modifier.padding(horizontal = 32.dp).aspectRatio(1f),
                            positionMs = positionMs,
                        )
                    }
                    if (showArtwork) Spacer(Modifier.size(32.dp))
                    NowPlayingDetails(
                        state, positionMs, actions, buttons, showTrackDetails, onOpenQueue, relativeSeeking,
                        Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.size(48.dp))
                }
            }
        }
    }
}

/** How far the artwork's color reaches into the unfolded queue before fading into the queue's color. */
private val SPLIT_TINT_BLEND = 96.dp

/** Player share of the width from which the color carries over the divider in full. */
private const val SPLIT_TINT_FULL_FRACTION = 0.25f

/** Width-to-height ratio above which the side-by-side layout is used. */
private const val WIDE_LAYOUT_RATIO = 1.2f

/** Fraction of the screen height a downward drag must pass to close it. */
private const val CLOSE_DRAG_FRACTION = 0.25f

private const val SWIPE_DRAG_FRACTION = 0.3f
private const val ARTWORK_SLIDE_MS = 260
private const val ARTWORK_PLAY_PAUSE_MS = 260
private const val PAUSED_ARTWORK_SCALE = 0.94f
private const val SKIP_CONFIRMATION_MS = 1_500L
internal const val NOW_PLAYING_COVER_TAG = "nowPlayingCover"

private data class Cover(val entryId: String?, val artwork: Any?)
private data class CoverNeighbors(val left: Cover?, val current: Cover, val right: Cover?)
private data class CoverSwipe(val step: Int, val targetEntryId: String?, val direction: SkipDirection)

private fun QueueEntry.toCover() = Cover(entryId, artwork)

/**
 * Keeps the covers at fixed page positions with one shared scroll offset. [positionMs] is read
 * only when a swipe ends (does "previous" restart the song?), never while composing.
 */
@Composable
internal fun NowPlayingArtwork(
    state: PlayerUiState,
    gestures: PlayerGestures,
    onAction: (PlayerGestureAction) -> Unit,
    modifier: Modifier,
    coverModifier: Modifier,
    positionMs: () -> Long = { state.positionMs },
) {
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
    val latest = CoverNeighbors(neighbor(rightAction), current, neighbor(leftAction))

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
    val flingVelocityPx = flingVelocityPx()
    val livePosition = rememberLivePosition(positionMs, state.isPlaying)
    val artworkLabel = stringResource(R.string.player_artwork)
    val gestureActions = artworkAccessibilityActions(gestures, onAction)

    fun settle(targetPage: Int = page) {
        slideJob?.cancel()
        if (position == targetPage.toFloat()) {
            leaving = emptyMap()
            return
        }
        slideJob = scope.launch {
            animate(position, targetPage.toFloat(), animationSpec = tween(ARTWORK_SLIDE_MS, easing = Emphasized)) { value, _ ->
                position = value
            }
            leaving = emptyMap()
        }
    }

    LaunchedEffect(latest) {
        val old = neighbors.current
        neighbors = latest
        if (current.entryId == old.entryId) return@LaunchedEffect

        val swipe = pendingSwipe?.takeIf {
            it.targetEntryId == current.entryId || it.direction == state.skipDirection
        }
        pendingSwipe = null
        confirmationJob?.cancel()
        if (old.entryId == null || current.entryId == null) {
            slideJob?.cancel()
            position = page.toFloat()
            leaving = emptyMap()
            return@LaunchedEffect
        }

        // Keep the old cover at its original position even if playback removes it from the queue.
        leaving = leaving + (page to old)
        page += swipe?.step ?: if (state.skipDirection == SkipDirection.Forward) 1 else -1
        // Confirmation promotes the preloaded cover in place. The gesture already started its
        // animation, so restarting the tween here would introduce a second acceleration.
        if (!dragging && (swipe == null || slideJob?.isActive != true)) settle()
    }

    val dragState = rememberDraggableState { delta ->
        dragDistance += delta
        val minimum = if (rightAction == none) page else page - 1
        val maximum = if (leftAction == none) page else page + 1
        position = (position - delta / pageWidth(coverSize.width.toFloat())).coerceIn(
            minOf(position, minimum.toFloat()),
            maxOf(position, maximum.toFloat()),
        )
    }
    Box(
        modifier = modifier
            .onSizeChanged { viewportWidth = it.width }
            .clipToBounds()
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
                putAll(leaving)
                put(page, neighbors.current)
            }
            covers.forEach { (index, cover) ->
                key(index, cover.entryId) {
                    // Before the first layout there is no size yet: the picture is decoded for
                    // the first measured size, then again only if the size step grows.
                    val request = remember(context, cover.artwork, decodeSize) {
                        cover.artwork?.let { playerArtworkRequest(context, it, decodeSize).build() }
                    }
                    Artwork(
                        model = request,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                translationX = (index - position) * pageWidth(size.width)
                                scaleX = artworkScale
                                scaleY = artworkScale
                            }
                            .then(if (index == page) Modifier.testTag(NOW_PLAYING_COVER_TAG) else Modifier)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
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

    val composedArtwork = listOf(latest.current.artwork, latest.left?.artwork, latest.right?.artwork)
    PreloadPlayerArtwork(state.upcomingArtwork.distinct().filterNot { it in composedArtwork }, decodeSize)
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
private const val BADGE_MIN_SCALE = 0.6f
private const val BADGE_IN_MS = 180
private const val BADGE_HOLD_MS = 250L
private const val BADGE_OUT_MS = 350

/** Title/artist, seek bar and transport controls. */
@Composable
private fun NowPlayingDetails(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    buttons: PlayerButtons,
    showTrackDetails: Boolean,
    onOpenQueue: () -> Unit,
    relativeSeeking: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (showTrackDetails) {
            TrackInfo(title = state.title, artist = state.artist, skipDirection = state.skipDirection)
            Spacer(Modifier.size(16.dp))
        }
        NowPlayingSeekBar(state, positionMs, actions, relativeSeeking)
        Spacer(Modifier.size(8.dp))
        PlayerControlsRow(state, actions, buttons = buttons, onOpenQueue = onOpenQueue)
    }
}

@Composable
internal fun NowPlayingSeekBar(state: PlayerUiState, positionMs: () -> Long, actions: PlayerActions, relativeSeeking: Boolean) {
    key(state.currentEntryId ?: state.currentTrackId) {
        SeekBar(positionMs, state.durationMs, actions::seekTo, relativeSeeking = relativeSeeking)
    }
}

/**
 * Screen-reader actions for the buttons [buttons] hides, so a TalkBack user can still close the
 * player, play/pause and skip (the gestures that replace them are hard to do with TalkBack on).
 */
@Composable
private fun hiddenButtonActions(
    state: PlayerUiState,
    actions: PlayerActions,
    onCollapse: () -> Unit,
    buttons: PlayerButtons,
): List<CustomAccessibilityAction> {
    val close = stringResource(R.string.player_collapse)
    val playPause = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play)
    val previous = stringResource(R.string.player_previous)
    val next = stringResource(R.string.player_next)
    return buildList {
        if (!buttons.nowPlayingClose) add(CustomAccessibilityAction(close) { onCollapse(); true })
        if (!buttons.nowPlayingPlayPause) add(CustomAccessibilityAction(playPause) { actions.togglePlayPause(); true })
        if (!buttons.nowPlayingSkipPrevious) add(CustomAccessibilityAction(previous) { actions.skipToPrevious(); true })
        if (!buttons.nowPlayingSkipNext) add(CustomAccessibilityAction(next) { actions.skipToNext(); true })
    }
}

/** Collapse button, centered label, and [actions] at the end. */
@Composable
fun NowPlayingTopBar(
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    /** Show the close arrow; without it, closing is a swipe, Back, or the title's screen-reader action. */
    showClose: Boolean = true,
    /** Screen-reader actions offered on the title, standing in for hidden buttons. */
    hiddenButtonActions: List<CustomAccessibilityAction> = emptyList(),
    actions: @Composable RowScope.() -> Unit = {},
) {
    val closeLabel = stringResource(R.string.player_collapse)
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showClose) {
            IconButton(onClick = onCollapse) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = closeLabel)
            }
        } else {
            // Keeps the title centered (the actions on the other side reserve the same width).
            Spacer(Modifier.size(48.dp))
        }
        Text(
            text = stringResource(R.string.player_now_playing),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f).semantics {
                if (hiddenButtonActions.isNotEmpty()) customActions = hiddenButtonActions
            },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Row(
            modifier = Modifier.defaultMinSize(minWidth = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            content = actions,
        )
    }
}

/**
 * Title and artist, with a [trailing] slot (e.g. a like button) at the end. A different song
 * slides and fades in from the side given by [skipDirection].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackInfo(
    title: String?,
    artist: String?,
    modifier: Modifier = Modifier,
    skipDirection: SkipDirection = SkipDirection.Forward,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = title to artist,
            modifier = Modifier.weight(1f),
            transitionSpec = { skipTransform(skipDirection, fraction = 0.25f) },
            label = "trackInfo",
        ) { (shownTitle, shownArtist) ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = shownTitle ?: stringResource(R.string.player_unknown_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                Text(
                    text = shownArtist ?: stringResource(R.string.player_unknown_artist),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

private val sampleState = PlayerUiState(
    currentTrackId = "1",
    title = "Sample Song",
    artist = "Sample Artist",
    isPlaying = true,
    positionMs = 61_000,
    durationMs = 215_000,
)

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun NowPlayingPreview() {
    PbmTheme { NowPlayingScreen(sampleState, NoOpPlayerActions, onCollapse = {}) }
}

@Preview(showBackground = true, showSystemUi = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NowPlayingDarkPreview() {
    PbmTheme { NowPlayingScreen(sampleState, NoOpPlayerActions, onCollapse = {}) }
}

/** How long the background takes to fade to the next song's color. */
private const val COLOR_FADE_MS = 600

/** Strength of the artwork color at the top of the screen; it fades into the surface below. */
private const val TINT_ALPHA = 0.5f
