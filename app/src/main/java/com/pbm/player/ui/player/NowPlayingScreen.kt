package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.RepeatMode
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.PreloadArtwork
import com.pbm.player.ui.components.rememberArtworkColor
import com.pbm.player.ui.theme.PbmTheme
import kotlin.math.abs
import kotlinx.coroutines.CoroutineStart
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
 * Extension points: [topBarActions] (e.g. an overflow menu), [gestures] (for a user
 * setting), and the sub-composables below which can be swapped out individually.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    gestures: PlayerGestures = PlayerGestures.Default,
    onShowAlbum: () -> Unit = {},
    onShowArtist: () -> Unit = {},
    buttons: PlayerButtons = PlayerButtons.Default,
    topBarActions: @Composable RowScope.() -> Unit = {},
    showArtwork: Boolean = true,
    showTrackDetails: Boolean = true,
    onOpenQueue: () -> Unit = {},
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
    val screenOffset = rememberDragOffset()
    val closes = gestures.nowPlayingSwipeDown == PlayerGestureAction.ClosePlayer
    // Like Spotify and YouTube Music, the screen takes on the artwork's color, fading from one
    // song's color to the next. Read only while drawing, so the fade doesn't recompose the screen.
    val artworkColor = rememberArtworkColor(state.currentArtwork ?: state.artworkUri)
    val tint = animateColorAsState(
        targetValue = artworkColor ?: MaterialTheme.colorScheme.primaryContainer,
        animationSpec = tween(COLOR_FADE_MS),
        label = "nowPlayingTint",
    )
    Column(
        modifier = modifier
            // Before the layer: the drag must be measured in the screen's own, unmoved coordinates.
            .verticalSwipe(
                offset = screenOffset,
                enabled = gestures.nowPlayingSwipeDown != PlayerGestureAction.None,
                towardsEnd = true,
                thresholdFraction = CLOSE_DRAG_FRACTION,
                exitOnSwipe = closes,
                onSwipe = { onAction(gestures.nowPlayingSwipeDown) },
            )
            .graphicsLayer { translationY = screenOffset.value }
            .fillMaxSize()
            .background(surface)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(tint.value.copy(alpha = TINT_ALPHA), surface)))
            }
            .safeDrawingPadding(),
    ) {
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
                    if (showArtwork) Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            NowPlayingArtwork(state, gestures, onAction, Modifier.fillMaxHeight().aspectRatio(1f))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Scrolls instead of clipping in very short windows (e.g. split screen).
                        NowPlayingDetails(state, actions, buttons, showTrackDetails, onOpenQueue, Modifier.verticalScroll(rememberScrollState()))
                    }
                }
            } else {
                // Artwork just below the top bar and the details just below the artwork; the
                // height left over goes under the controls, keeping them clear of the bottom
                // edge. On short screens the artwork shrinks so the controls still fit.
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    Spacer(Modifier.size(16.dp))
                    if (showArtwork) Box(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        NowPlayingArtwork(state, gestures, onAction, Modifier.padding(horizontal = 8.dp).aspectRatio(1f))
                    }
                    if (showArtwork) Spacer(Modifier.size(32.dp))
                    NowPlayingDetails(state, actions, buttons, showTrackDetails, onOpenQueue)
                    Spacer(Modifier.size(48.dp))
                }
            }
        }
    }
}

/** Width-to-height ratio above which the side-by-side layout is used. */
private const val WIDE_LAYOUT_RATIO = 1.2f

/** Fraction of the screen height a downward drag must pass to close it. */
private const val CLOSE_DRAG_FRACTION = 0.25f

private const val SWIPE_DRAG_FRACTION = 0.3f
private const val ARTWORK_SLIDE_MS = 220

private data class PendingArtworkSlide(val sourceEntryId: String?, val direction: Int)

/** The cover moves on a single horizontal line; the next image is loaded without being drawn. */
@Composable
private fun NowPlayingArtwork(
    state: PlayerUiState,
    gestures: PlayerGestures,
    onAction: (PlayerGestureAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offset = remember { Animatable(0f) }
    val badge = remember { Animatable(0f) }
    var badgeShowsPlay by remember { mutableStateOf(false) }
    var badgeJob by remember { mutableStateOf<Job?>(null) }
    var widthPx by remember { mutableIntStateOf(1) }
    var dragStartOffset by remember { mutableFloatStateOf(0f) }
    var dragActive by remember { mutableStateOf(false) }
    var displayedEntryId by remember { mutableStateOf(state.currentEntryId ?: state.currentTrackId) }
    var displayedArtwork by remember { mutableStateOf(state.currentArtwork ?: state.artworkUri) }
    var pendingSlide by remember { mutableStateOf<PendingArtworkSlide?>(null) }
    var slideInProgress by remember { mutableStateOf(false) }
    val none = PlayerGestureAction.None
    val leftAction by rememberUpdatedState(gestures.artworkSwipeLeft)
    val rightAction by rememberUpdatedState(gestures.artworkSwipeRight)
    val currentEntryId = state.currentEntryId ?: state.currentTrackId
    val nextArtwork = (state.queued.firstOrNull() ?: state.upcomingContext.firstOrNull())?.artwork
    val previousArtwork = state.previous?.artwork
    val flingVelocityPx = with(LocalDensity.current) { 800.dp.toPx() }
    val artworkLabel = stringResource(R.string.player_artwork)

    PreloadArtwork(nextArtwork, widthPx)
    PreloadArtwork(previousArtwork, widthPx)

    LaunchedEffect(currentEntryId, state.currentArtwork, state.artworkUri) {
        if (currentEntryId == displayedEntryId) {
            displayedArtwork = state.currentArtwork ?: state.artworkUri
            return@LaunchedEffect
        }
        if (currentEntryId == null) {
            displayedEntryId = null
            displayedArtwork = null
            offset.snapTo(0f)
            return@LaunchedEffect
        }

        val request = pendingSlide?.takeIf { it.sourceEntryId == displayedEntryId }
        val direction = request?.direction ?: when (state.skipDirection) {
            SkipDirection.Forward -> -1
            SkipDirection.Backward -> 1
        }
        pendingSlide = null
        slideInProgress = true
        try {
            // One image leaves completely before the single visible image changes.
            offset.animateTo(direction * widthPx.toFloat(), tween(ARTWORK_SLIDE_MS, easing = PlayerEasing))
            displayedArtwork = state.currentArtwork ?: state.artworkUri
            displayedEntryId = currentEntryId
            offset.snapTo(-direction * widthPx.toFloat())
            offset.animateTo(0f, tween(ARTWORK_SLIDE_MS, easing = PlayerEasing))
        } finally {
            slideInProgress = false
        }
    }

    fun flashBadge() {
        badgeShowsPlay = !state.isPlaying
        badgeJob?.cancel()
        badgeJob = scope.launch {
            badge.animateTo(1f, tween(BADGE_IN_MS, easing = PlayerEasing))
            delay(BADGE_HOLD_MS)
            badge.animateTo(0f, tween(BADGE_OUT_MS))
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .semantics { contentDescription = artworkLabel }
            .draggable(
                state = rememberDraggableState { delta ->
                    val interruptingSlide = slideInProgress
                    if (!dragActive) {
                        dragActive = true
                        dragStartOffset = offset.value
                    }
                    if (slideInProgress) {
                        // A fresh gesture takes over a settling cover at the current track.
                        displayedEntryId = currentEntryId
                        displayedArtwork = state.currentArtwork ?: state.artworkUri
                        pendingSlide = null
                        slideInProgress = false
                        dragStartOffset = 0f
                    }
                    val minimum = if (leftAction == none) 0f else -widthPx.toFloat()
                    val maximum = if (rightAction == none) 0f else widthPx.toFloat()
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        if (interruptingSlide) offset.snapTo(0f)
                        offset.snapTo((offset.value + delta).coerceIn(minimum, maximum))
                    }
                },
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val distance = offset.value - dragStartOffset
                    dragStartOffset = 0f
                    dragActive = false
                    val fling = abs(velocity) > flingVelocityPx
                    val swipeLeft = when {
                        distance < 0f -> true
                        distance > 0f -> false
                        else -> velocity < 0f
                    }
                    val action = if (swipeLeft) leftAction else rightAction
                    val commits = action != none && (fling || abs(distance) > SWIPE_DRAG_FRACTION * widthPx)
                    if (commits) {
                        val request = PendingArtworkSlide(displayedEntryId, if (swipeLeft) -1 else 1)
                        pendingSlide = request
                        onAction(action)
                        scope.launch {
                            delay(700)
                            if (pendingSlide == request) {
                                pendingSlide = null
                                offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    } else {
                        scope.launch {
                            offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                },
            )
            .tapGestures(
                onTap = gestures.artworkTap.takeIf { it != none }?.let { action ->
                    { if (action == PlayerGestureAction.PlayPause) flashBadge(); onAction(action) }
                },
                onDoubleTap = gestures.artworkDoubleTap.takeIf { it != none }?.let { action -> { onAction(action) } },
                onLongPress = gestures.artworkLongPress.takeIf { it != none }?.let { action ->
                    { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onAction(action) }
                },
            ),
    ) {
        Artwork(
            model = displayedArtwork,
            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = offset.value }.clip(RoundedCornerShape(16.dp)),
            contentDescription = null,
            crossfade = false,
        )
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
                imageVector = if (badgeShowsPlay) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(BADGE_SIZE / 2),
            )
        }
    }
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
    actions: PlayerActions,
    buttons: PlayerButtons,
    showTrackDetails: Boolean,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (showTrackDetails) {
            TrackInfo(title = state.title, artist = state.artist, skipDirection = state.skipDirection)
            Spacer(Modifier.size(16.dp))
        }
        SeekBar(state.positionMs, state.durationMs, actions::seekTo)
        Spacer(Modifier.size(8.dp))
        PlayerControlsRow(state, actions, buttons = buttons, onOpenQueue = onOpenQueue)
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
