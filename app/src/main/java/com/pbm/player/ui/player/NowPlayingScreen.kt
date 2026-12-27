package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Lyrics
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.player.style.PlayerBackdrop
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.rememberLiveWaveform
import com.pbm.player.ui.player.style.rememberSeekClock
import com.pbm.player.ui.player.style.rememberWaveform
import com.pbm.player.ui.theme.PbmTheme
import kotlinx.coroutines.launch

/**
 * How the player is set up, mostly by the user's settings: what stays the same while songs play.
 * One value for the layouts to hand on; it is compared by content, so an equal one recomposes nothing.
 */
internal data class PlayerSetup(
    val gestures: PlayerGestures,
    val buttons: PlayerButtons,
    val showArtwork: Boolean,
    val showTrackDetails: Boolean,
    val relativeSeeking: Boolean,
    val style: PlayerStyle,
)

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
    style: PlayerStyle = PlayerStyle.Default,
    tabletopFold: IntRect? = null,
    tabletopQueue: (@Composable () -> Unit)? = null,
    /** The queue beside the player on an unfolded phone; it shows the given actions in its header. */
    splitQueue: (@Composable (headerActions: @Composable RowScope.() -> Unit) -> Unit)? = null,
    splitState: PlayerSplitState? = null,
    /** The current song's lyrics, if it has any: a button then shows them in place of the artwork. */
    lyrics: Lyrics? = null,
) {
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
    val swipeDown = gestures.nowPlayingSwipeDown.takeIf {
        it != PlayerGestureAction.None && (tabletopFold == null || tabletopQueue == null)
    }
    val swipeModifier = modifier
        // Measure a swipe in the screen's own coordinates. Keep both panes anchored to the hinge.
        .verticalSwipe(
            offset = screenOffset,
            thresholdFraction = CLOSE_DRAG_FRACTION,
            onSwipeDown = swipeDown?.let { action -> { onAction(action) } },
            exitOnSwipeDown = closes,
        )
        .then(if (tabletopFold == null) Modifier.graphicsLayer { translationY = screenOffset.value } else Modifier)
        .fillMaxSize()
    // Unfolded phone: the player and the queue side by side.
    val split = if (splitQueue != null) splitState ?: rememberPlayerSplitState() else null
    val playerVisible by remember(split) { derivedStateOf { split?.isPlayerVisible != false } }
    var detailsBeside by remember { mutableStateOf(false) }
    // Kept from song to song: one without lyrics shows its cover in between.
    var showsLyrics by rememberSaveable { mutableStateOf(false) }
    val shownLyrics = lyrics.takeIf { showsLyrics }
    // Taps and swipes on the cover play, pause and skip. While it is away (lyrics are in its
    // place, or artwork is turned off), buttons do.
    val shownButtons = if (showArtwork && shownLyrics == null) buttons else {
        buttons.copy(nowPlayingPlayPause = true, nowPlayingSkipPrevious = true, nowPlayingSkipNext = true)
    }
    val setup = PlayerSetup(gestures, shownButtons, showArtwork, showTrackDetails, relativeSeeking, style)
    val barActions: @Composable RowScope.() -> Unit = {
        if (lyrics != null) LyricsButton(showsLyrics) { showsLyrics = it }
        topBarActions()
    }
    val content = @Composable content@{ screen: Modifier ->
        val screenModifier = screen.safeDrawingPadding()

        if (tabletopFold != null) {
            TabletopNowPlaying(
                fold = tabletopFold,
                state = state,
                positionMs = positionMs,
                actions = actions,
                setup = setup,
                onAction = onAction,
                onCollapse = onCollapse,
                onOpenQueue = onOpenQueue,
                topBarActions = barActions,
                queue = tabletopQueue,
                modifier = screenModifier,
                lyrics = shownLyrics,
            )
            return@content
        }

        if (splitQueue != null && split != null) {
            // Each side has its own system bar padding.
            val scope = rememberCoroutineScope()
            val showQueue: () -> Unit = { scope.launch { split.showQueue() } }
            val showBoth: () -> Unit = { scope.launch { split.showBoth() } }
            SplitPanes(
                state = split,
                modifier = screen,
                start = {
                    NowPlayingPlayer(
                        state, positionMs, actions, setup, onAction, onCollapse,
                        onOpenQueue = showQueue,
                        topBarActions = {
                            barActions()
                            SplitRestoreButton(split, queueReturns = true, onClick = showBoth)
                        },
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        lyrics = shownLyrics,
                        besideQueue = true,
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
                        splitQueue { SplitRestoreButton(split, queueReturns = false, onClick = showBoth) }
                    }
                },
            )
            return@content
        }

        NowPlayingPlayer(
            state, positionMs, actions, setup, onAction, onCollapse, onOpenQueue,
            topBarActions = barActions,
            modifier = screenModifier,
            lyrics = shownLyrics,
            onDetailsBeside = { detailsBeside = it },
        )
    }
    Box(swipeModifier) {
        PlayerBackdrop(
            // Behind a queue that covers the whole screen nothing needs to move.
            style.background, state.currentArtwork, state.isPlaying && playerVisible,
            // A layer of its own: when the background moves, nothing else is drawn again.
            Modifier.matchParentSize().graphicsLayer(),
            // Beside a queue or above and below a fold, the details aren't in their usual place.
            textEverywhere = !showArtwork || shownLyrics != null || splitQueue != null || tabletopFold != null,
            detailsBeside = { detailsBeside },
        )
        content(Modifier.fillMaxSize())
    }
}

/**
 * The top bar, artwork, details and controls: the whole player on a phone, one pane when unfolded.
 * [onDetailsBeside] hears whether the details are beside the artwork or below it.
 */
@Composable
private fun NowPlayingPlayer(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    setup: PlayerSetup,
    onAction: (PlayerGestureAction) -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    topBarActions: @Composable RowScope.() -> Unit,
    modifier: Modifier,
    /** Shown instead of the artwork. */
    lyrics: Lyrics? = null,
    besideQueue: Boolean = false,
    onDetailsBeside: (Boolean) -> Unit = {},
) {
    Column(modifier = modifier) {
        NowPlayingTopBar(
            onCollapse = onCollapse,
            showClose = setup.buttons.nowPlayingClose,
            hiddenButtonActions = hiddenButtonActions(state, actions, onCollapse, setup.buttons),
            actions = topBarActions,
        )
        // Lyrics take the artwork's place, and have it even when artwork is turned off.
        val showsArtworkOrLyrics = setup.showArtwork || lyrics != null
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > maxHeight * WIDE_LAYOUT_RATIO
            SideEffect { onDetailsBeside(wide) }
            if (wide) {
                // Landscape / wide windows: artwork on the left, details and controls on the right.
                // Each side gets half the width, so the controls always keep room.
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showsArtworkOrLyrics) {
                        LyricsOrArtwork(lyrics, positionMs, state.isPlaying, actions, Modifier.weight(1f).fillMaxHeight(), Modifier.fillMaxSize()) {
                            NowPlayingArtwork(
                                state, setup.gestures, onAction,
                                modifier = Modifier.fillMaxSize(),
                                coverModifier = Modifier.fillMaxHeight().aspectRatio(1f),
                                positionMs = positionMs,
                                style = setup.style,
                                fadeSides = true,
                            )
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Scrolls instead of clipping in very short windows (e.g. split screen).
                        NowPlayingDetails(state, positionMs, actions, setup, onOpenQueue, Modifier.verticalScroll(rememberScrollState()))
                    }
                }
            } else {
                // Artwork just below the top bar and the details just below the artwork; the
                // height left over goes under the controls, keeping them clear of the bottom
                // edge. On short screens the artwork shrinks so the controls still fit.
                Column(modifier = Modifier.fillMaxSize()) {
                    Spacer(Modifier.size(16.dp))
                    if (showsArtworkOrLyrics) LyricsOrArtwork(
                        lyrics, positionMs, state.isPlaying, actions,
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        lyricsModifier = Modifier.asHighAsTheCover(COVER_MARGIN).padding(horizontal = 12.dp),
                    ) {
                        NowPlayingArtwork(
                            state, setup.gestures, onAction,
                            modifier = Modifier.fillMaxWidth(),
                            coverModifier = Modifier.padding(horizontal = COVER_MARGIN).aspectRatio(1f),
                            positionMs = positionMs,
                            style = setup.style,
                            fadeSides = besideQueue,
                        )
                    }
                    if (showsArtworkOrLyrics) Spacer(Modifier.size(32.dp))
                    NowPlayingDetails(state, positionMs, actions, setup, onOpenQueue, Modifier.padding(horizontal = 24.dp))
                    Spacer(Modifier.size(48.dp))
                }
            }
        }
    }
}

/** The [artwork], or the [lyrics] in its place, so that the controls below stay where they are. */
@Composable
private fun LyricsOrArtwork(
    lyrics: Lyrics?,
    positionMs: () -> Long,
    isPlaying: Boolean,
    actions: PlayerActions,
    modifier: Modifier,
    lyricsModifier: Modifier,
    artwork: @Composable () -> Unit,
) {
    AnimatedContent(
        targetState = lyrics,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(LYRICS_SWITCH_MS)) togetherWith fadeOut(tween(LYRICS_SWITCH_MS))).using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.TopCenter,
        label = "lyrics",
    ) { shown ->
        if (shown != null) LyricsView(shown, positionMs, isPlaying, actions::seekTo, lyricsModifier) else artwork()
    }
}

/** The full width, and the height of a square cover with a [margin] on either side. */
private fun Modifier.asHighAsTheCover(margin: Dp) = layout { measurable, constraints ->
    val height = (constraints.maxWidth - 2 * margin.roundToPx()).coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private val COVER_MARGIN = 32.dp
private const val LYRICS_SWITCH_MS = 300

/** How far the artwork's color reaches into the unfolded queue before fading into the queue's color. */
private val SPLIT_TINT_BLEND = 96.dp

/** Player share of the width from which the color carries over the divider in full. */
private const val SPLIT_TINT_FULL_FRACTION = 0.25f

/** Width-to-height ratio above which the side-by-side layout is used. */
private const val WIDE_LAYOUT_RATIO = 1.2f

/** Fraction of the screen height a downward drag must pass to close it. */
private const val CLOSE_DRAG_FRACTION = 0.25f

/** Title/artist, seek bar and transport controls. */
@Composable
private fun NowPlayingDetails(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    setup: PlayerSetup,
    onOpenQueue: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        val favorite = @Composable { if (setup.buttons.nowPlayingFavorite) CurrentSongFavoriteButton(state, actions) }
        if (setup.showTrackDetails) {
            TrackInfo(title = state.title, artist = state.artist, skipDirection = state.skipDirection, trailing = favorite)
            Spacer(Modifier.size(16.dp))
        }
        NowPlayingSeekBar(state, positionMs, actions, setup.relativeSeeking, setup.style.seekBar)
        Spacer(Modifier.size(8.dp))
        PlayerControlsRow(
            state, actions, buttons = setup.buttons, onOpenQueue = onOpenQueue,
            favorite = { if (!setup.showTrackDetails) favorite() },
        )
    }
}

@Composable
internal fun NowPlayingSeekBar(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    relativeSeeking: Boolean,
    style: SeekBarStyle = SeekBarStyle.Standard,
) {
    // These outlive the song, so the waves roll on and one song's shape flows into the next one's.
    val clock = rememberSeekClock(style, state.isPlaying)
    val waveform = if (style == SeekBarStyle.Waveform) rememberLiveWaveform(rememberWaveform(state.currentTrackId, state.durationMs)) else null
    key(state.currentEntryId ?: state.currentTrackId) {
        SeekBar(
            positionMs, state.durationMs, actions::seekTo,
            relativeSeeking = relativeSeeking,
            style = style,
            playing = state.isPlaying,
            clock = clock,
            waveform = waveform,
        )
    }
}

/**
 * Screen-reader actions for the buttons [buttons] hides, so a TalkBack user can still close the
 * player, play/pause and skip (the gestures that replace them are hard to do with TalkBack on).
 */
@Composable
internal fun hiddenButtonActions(
    state: PlayerUiState,
    actions: PlayerActions,
    onCollapse: () -> Unit,
    buttons: PlayerButtons,
): List<CustomAccessibilityAction> {
    val close = stringResource(R.string.player_collapse)
    val playPause = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play)
    val previous = stringResource(R.string.player_previous)
    val next = stringResource(R.string.player_next)
    val favorite = stringResource(if (state.isFavorite) R.string.favorite_remove else R.string.favorite_add)
    return buildList {
        if (!buttons.nowPlayingClose) add(CustomAccessibilityAction(close) { onCollapse(); true })
        if (!buttons.nowPlayingPlayPause) add(CustomAccessibilityAction(playPause) { actions.togglePlayPause(); true })
        if (!buttons.nowPlayingSkipPrevious) add(CustomAccessibilityAction(previous) { actions.skipToPrevious(); true })
        if (!buttons.nowPlayingSkipNext) add(CustomAccessibilityAction(next) { actions.skipToNext(); true })
        if (!buttons.nowPlayingFavorite) add(CustomAccessibilityAction(favorite) { actions.toggleFavorite(); true })
    }
}

/** Collapse button, centered label, and [actions] at the end. */
@Composable
fun NowPlayingTopBar(
    onCollapse: () -> Unit,
    /** Show the close arrow; without it, closing is a swipe, Back, or the title's screen-reader action. */
    showClose: Boolean = true,
    /** Screen-reader actions offered on the title, standing in for hidden buttons. */
    hiddenButtonActions: List<CustomAccessibilityAction> = emptyList(),
    actions: @Composable RowScope.() -> Unit = {},
) {
    val closeLabel = stringResource(R.string.player_collapse)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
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
 * Title and artist, with a [trailing] slot (the heart) at the end. A different song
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
