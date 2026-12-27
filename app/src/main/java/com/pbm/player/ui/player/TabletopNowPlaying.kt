package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.DisplayFeature
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.pbm.player.R
import com.pbm.player.data.Lyrics
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.player.style.PlayerStyle

/** The window's folds and hinges (empty on a phone that doesn't fold, or outside an activity). */
@Composable
internal fun rememberDisplayFeatures(): List<DisplayFeature> {
    val activity = LocalActivity.current ?: return emptyList()
    val layoutChanges = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val layout by layoutChanges.collectAsStateWithLifecycle(initialValue = null)
    return layout?.displayFeatures.orEmpty()
}

/** The fold or hinge in activity window pixels, present only in landscape tabletop posture. */
internal fun tabletopFoldBounds(orientation: Int, features: List<DisplayFeature>): IntRect? {
    if (orientation != Configuration.ORIENTATION_LANDSCAPE) return null
    return features.filterIsInstance<FoldingFeature>().firstOrNull {
        it.state == FoldingFeature.State.HALF_OPENED && it.orientation == FoldingFeature.Orientation.HORIZONTAL
    }?.bounds?.let { IntRect(it.left, it.top, it.right, it.bottom) }
}

@Composable
internal fun TabletopNowPlaying(
    fold: IntRect,
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    setup: PlayerSetup,
    onAction: (PlayerGestureAction) -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    topBarActions: @Composable RowScope.() -> Unit,
    queue: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    /** Shown instead of the artwork. */
    lyrics: Lyrics? = null,
) {
    val showFavorite = setup.buttons.nowPlayingFavorite
    // All the other buttons are always here, so the heart is the only one that can be missing. Its
    // screen-reader action goes on the song's title, or without one on play/pause.
    val hiddenActions = hiddenButtonActions(state, actions, onCollapse, PlayerButtons.All.copy(nowPlayingFavorite = showFavorite))
    TabletopPanes(
        fold = fold,
        modifier = modifier,
        upper = {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (lyrics != null) {
                    LyricsView(lyrics, positionMs, state.isPlaying, actions::seekTo, Modifier.weight(1.6f).fillMaxHeight())
                } else if (setup.showArtwork) {
                    NowPlayingArtwork(
                        state, setup.gestures, onAction,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        coverModifier = Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true),
                        positionMs = positionMs,
                        style = setup.style,
                        fadeSides = true,
                    )
                }
                Column(Modifier.weight(1.3f).verticalScroll(rememberScrollState())) {
                    if (setup.showTrackDetails) {
                        TrackInfo(
                            state.title, state.artist,
                            modifier = if (hiddenActions.isEmpty()) Modifier else {
                                Modifier.semantics(mergeDescendants = true) { customActions = hiddenActions }
                            },
                            skipDirection = state.skipDirection,
                        ) {
                            if (showFavorite) CurrentSongFavoriteButton(state, actions)
                        }
                        Spacer(Modifier.size(12.dp))
                    }
                    UpNextLabel(state)
                }
            }
        },
        lower = {
            Box(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (queue != null) {
                    queue()
                } else {
                    TabletopControls(
                        state, positionMs, actions, onAction, onCollapse, onOpenQueue, setup.relativeSeeking, setup.style, topBarActions,
                        favoriteHere = showFavorite && !setup.showTrackDetails,
                        playPauseActions = if (setup.showTrackDetails) emptyList() else hiddenActions,
                    )
                }
            }
        },
    )
}

/**
 * The upper and lower panes, split at the [fold] (in window pixels). They sit inside the safe
 * drawing padding of a screen that fills the window, so at rest their top is the window's top
 * inset. That resting place is used rather than where the screen is drawn, which moves while Now
 * Playing slides in or out and would resize both panes on every frame of the slide.
 */
@Composable
private fun TabletopPanes(
    fold: IntRect,
    modifier: Modifier,
    upper: @Composable () -> Unit,
    lower: @Composable () -> Unit,
) {
    val insets = WindowInsets.safeDrawing
    Layout(
        content = {
            Box(Modifier.clipToBounds()) { upper() }
            Box(Modifier.clipToBounds()) { lower() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val top = insets.getTop(this)
        val upperHeight = (fold.top - top).coerceIn(0, height)
        val lowerTop = (fold.bottom - top).coerceIn(upperHeight, height)
        val upperPane = measurables[0].measure(Constraints.fixed(width, upperHeight))
        val lowerPane = measurables[1].measure(Constraints.fixed(width, height - lowerTop))
        layout(width, height) {
            upperPane.place(0, 0)
            lowerPane.place(0, lowerTop)
        }
    }
}

@Composable
private fun TabletopControls(
    state: PlayerUiState,
    positionMs: () -> Long,
    actions: PlayerActions,
    onAction: (PlayerGestureAction) -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    relativeSeeking: Boolean,
    style: PlayerStyle,
    topBarActions: @Composable RowScope.() -> Unit,
    /** Shows the heart here, since there is no title for it to sit beside. */
    favoriteHere: Boolean,
    /** Screen-reader actions play/pause offers besides its own. */
    playPauseActions: List<CustomAccessibilityAction>,
) {
    Column(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NowPlayingSeekBar(state, positionMs, actions, relativeSeeking, style.seekBar)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkipPreviousButton(actions::skipToPrevious)
            IconButton(onClick = { onAction(PlayerGestureAction.SeekBackTenSeconds) }) {
                Icon(Icons.Rounded.Replay10, contentDescription = stringResource(R.string.player_seek_back_ten_seconds))
            }
            PlayPauseButton(
                state.isPlaying, actions::togglePlayPause,
                Modifier.size(56.dp).semantics { if (playPauseActions.isNotEmpty()) customActions = playPauseActions },
            )
            IconButton(onClick = { onAction(PlayerGestureAction.SeekForwardTenSeconds) }) {
                Icon(Icons.Rounded.Forward10, contentDescription = stringResource(R.string.player_seek_forward_ten_seconds))
            }
            SkipNextButton(actions::skipToNext)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCollapse) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.player_collapse))
            }
            Spacer(Modifier.weight(1f))
            if (favoriteHere) CurrentSongFavoriteButton(state, actions)
            ShuffleButton(state.shuffleEnabled, actions::toggleShuffle)
            RepeatButton(state.repeatMode, actions::cycleRepeatMode)
            IconButton(onClick = onOpenQueue) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = stringResource(R.string.queue_title))
            }
            topBarActions()
        }
    }
}
