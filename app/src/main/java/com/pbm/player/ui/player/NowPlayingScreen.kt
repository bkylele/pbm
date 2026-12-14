package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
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
import com.pbm.player.ui.components.rememberArtworkColor
import com.pbm.player.ui.theme.PbmTheme
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

/** Fraction of the cover's width a horizontal drag must pass to skip. */
private const val SWIPE_DRAG_FRACTION = 0.3f

/** What the cover shows; [id] decides when it counts as a different song worth animating. */
/**
 * The large rounded cover. The gestures live on a fixed outer box so they keep working while
 * the artwork inside slides to the next song; the artwork follows the finger while swiping and
 * a tap flashes a round play/pause badge in the middle.
 */
@Composable
private fun NowPlayingArtwork(
    state: PlayerUiState,
    gestures: PlayerGestures,
    onAction: (PlayerGestureAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offset = rememberDragOffset()
    val badge = remember { Animatable(0f) }
    var badgeShowsPlay by remember { mutableStateOf(false) }
    var badgeJob by remember { mutableStateOf<Job?>(null) }
    var widthPx by remember { mutableIntStateOf(1) }
    var dragStartOffset by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableIntStateOf(0) }
    var activeDrag by remember { mutableStateOf(false) }
    val none = PlayerGestureAction.None
    val isPlaying = state.isPlaying
    // Like Apple Music: the artwork settles back a little while paused and springs forward,
    // with a deeper shadow, when the music plays.
    val playing = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow),
        label = "artworkPlaying",
    )
    val artworkShape = RoundedCornerShape(16.dp)
    val leftAction by rememberUpdatedState(gestures.artworkSwipeLeft)
    val rightAction by rememberUpdatedState(gestures.artworkSwipeRight)
    var cardTransition by remember { mutableStateOf(false) }
    var promotingPreview by remember { mutableStateOf(false) }
    var outgoingArtwork by remember { mutableStateOf<Any?>(null) }
    var pinnedPreview by remember { mutableStateOf<com.pbm.player.playback.QueueEntry?>(null) }
    var transitionJob by remember { mutableStateOf<Job?>(null) }
    val isRepeatOne = state.repeatMode == RepeatMode.One
    val nextEntry = if (isRepeatOne) null else state.queued.firstOrNull() ?: state.upcomingContext.firstOrNull()
    val previousEntry = if (isRepeatOne) null else state.previous
    val flingPx = with(LocalDensity.current) { 800.dp.toPx() }
    val currentId = state.currentTrackId
    val latestCurrentId by rememberUpdatedState(currentId)

    fun flashBadge() {
        badgeShowsPlay = !isPlaying // The icon of what the tap is about to do.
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
            .draggable(
                state = rememberDraggableState { delta ->
                    if (!activeDrag) {
                        activeDrag = true
                        dragStartOffset = offset.value
                        dragDirection = 0
                    }
                    if (transitionJob?.isActive == true) {
                        // A new gesture takes over the same card motion. Cancel the prior settle
                        // before applying this finger's movement so successive skips don't race.
                        transitionJob?.cancel()
                        transitionJob = null
                        cardTransition = false
                        promotingPreview = false
                        outgoingArtwork = null
                        pinnedPreview = null
                        offset.snapTo(0f)
                        dragStartOffset = 0f
                    }
                    offset.dragBy(
                        delta,
                        min = if (gestures.artworkSwipeLeft != none) -widthPx.toFloat() else 0f,
                        max = if (gestures.artworkSwipeRight != none) widthPx.toFloat() else 0f,
                    )
                    dragDirection = when {
                        offset.value < dragStartOffset -> -1
                        offset.value > dragStartOffset -> 1
                        else -> dragDirection
                    }
                },
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val gestureDistance = offset.value - dragStartOffset
                    activeDrag = false
                    val fling = abs(velocity) > flingPx
                    val towardLeft = if (fling) velocity < 0f else gestureDistance < 0f
                    val action = if (towardLeft) leftAction else rightAction
                    val commits = action != none && (fling || abs(gestureDistance) > SWIPE_DRAG_FRACTION * widthPx)
                    // Previous restarts the current track after three seconds; keep its art centered.
                    val restartsCurrent = action == PlayerGestureAction.Previous && state.positionMs > PREVIOUS_RESTART_THRESHOLD_MS
                    val targetEntry = when (action) {
                        PlayerGestureAction.Next -> nextEntry
                        PlayerGestureAction.Previous -> previousEntry
                        else -> null
                    }
                    if (commits && !restartsCurrent && targetEntry != null && targetEntry.trackId != currentId) {
                        cardTransition = true
                        promotingPreview = false
                        outgoingArtwork = state.currentArtwork ?: state.artworkUri
                        pinnedPreview = targetEntry
                        transitionJob = scope.launch {
                            onAction(action)
                            offset.animateTo(if (towardLeft) -widthPx.toFloat() else widthPx.toFloat())
                            withTimeoutOrNull(1_200) {
                                while (latestCurrentId == currentId) delay(16)
                            }
                            if (latestCurrentId != currentId) {
                                cardTransition = false
                                promotingPreview = true
                            }
                            // Settle the replacement card and its rotation together instead of
                            // snapping the swipe offset after the media item changes.
                            offset.animateTo(0f)
                            pinnedPreview = null
                            outgoingArtwork = null
                            cardTransition = false
                            promotingPreview = false
                            transitionJob = null
                        }
                    } else {
                        offset.springBack()
                        if (commits) onAction(action)
                    }
                },
            )
            .tapGestures(
                onTap = gestures.artworkTap.takeIf { it != none }?.let { action ->
                    {
                        if (action == PlayerGestureAction.PlayPause) flashBadge()
                        onAction(action)
                    }
                },
                onDoubleTap = gestures.artworkDoubleTap.takeIf { it != none }?.let { action -> { onAction(action) } },
                onLongPress = gestures.artworkLongPress.takeIf { it != none }?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onAction(action)
                    }
                },
            ),
    ) {
        val previewDirection = when {
            activeDrag && dragDirection != 0 -> dragDirection
            offset.value < 0f -> -1
            offset.value > 0f -> 1
            else -> 0
        }
        val preview = if (cardTransition || promotingPreview) pinnedPreview else if (previewDirection == 0) {
            nextEntry
        } else if (previewDirection < 0) {
            if (leftAction == PlayerGestureAction.Next) nextEntry else previousEntry
        } else {
            if (rightAction == PlayerGestureAction.Next) nextEntry else previousEntry
        }
        val playScale = PAUSED_SCALE + (1f - PAUSED_SCALE) * playing.value
        if (preview?.artwork != null) {
            Box(
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // The next cover is already loaded directly under the current one. It becomes
                    // visible only as the front card moves away from the finger.
                    val dragProgress = (abs(offset.value) / widthPx).coerceIn(0f, 1f)
                    val enteringFrom = if (offset.value < 0f) -1f else 1f
                    translationX = enteringFrom * size.width * 0.035f * dragProgress
                    scaleX = playScale * (1f - 0.06f * dragProgress)
                    scaleY = scaleX
                    rotationZ = enteringFrom * CARD_STACK_TILT * dragProgress
                },
            ) {
                Artwork(
                    model = preview.artwork,
                    modifier = Modifier.matchParentSize().clip(artworkShape),
                    contentDescription = null,
                    crossfade = false,
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                // Follows the finger and shrinks slightly; springs back after release.
                val progress = (abs(offset.value) / widthPx).coerceIn(0f, 1f)
                translationX = offset.value
                scaleX = playScale * (1f - SWIPE_SHRINK * progress)
                scaleY = scaleX
                rotationZ = (if (offset.value < 0f) -1f else 1f) * CARD_STACK_TILT * progress
                shape = artworkShape
                shadowElevation = (PAUSED_SHADOW + (PLAYING_SHADOW - PAUSED_SHADOW) * playing.value).dp.toPx()
            },
        ) {
            Artwork(
                model = if (cardTransition) outgoingArtwork else state.currentArtwork ?: state.artworkUri,
                modifier = Modifier.fillMaxSize().clip(artworkShape),
                contentDescription = stringResource(R.string.player_artwork),
                crossfade = false,
            )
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
                imageVector = if (badgeShowsPlay) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = null, // Decorative: the real buttons carry the labels.
                tint = Color.White,
                modifier = Modifier.size(BADGE_SIZE / 2),
            )
        }
    }
}

private const val CARD_STACK_TILT = 5f

private val BADGE_SIZE = 72.dp
private const val BADGE_MIN_SCALE = 0.6f
private const val BADGE_IN_MS = 180
private const val BADGE_HOLD_MS = 250L
private const val BADGE_OUT_MS = 350
private const val SWIPE_SHRINK = 0.08f
private const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L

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

/** Artwork size while paused, relative to playing. */
private const val PAUSED_SCALE = 0.86f

/** Artwork shadow (dp) while paused and while playing. */
private const val PAUSED_SHADOW = 2f
private const val PLAYING_SHADOW = 16f
