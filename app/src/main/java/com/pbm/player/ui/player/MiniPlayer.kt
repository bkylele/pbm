package com.pbm.player.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.rememberSmoothPosition
import com.pbm.player.ui.theme.PbmTheme

/** Test tag of the mini player card. */
internal const val MINI_PLAYER_TAG = "miniPlayer"
internal val MINI_PLAYER_HEIGHT = 64.dp

/** What the mini player shows for a song; [id] decides when it counts as a different song. */
private data class MiniFace(val id: String?, val model: Any?, val title: String?, val artist: String?)

/**
 * Floating mini player card. Its parent positions it above the navigation-bar insets.
 *
 * Gestures (see [PlayerGestures]): horizontal swipes skip (the content follows the finger a
 * little, then springs back), a swipe up opens Now Playing, and a swipe down dismisses playback.
 * A new song slides in from the side it was skipped towards, and the play/pause icon morphs.
 *
 * Screen readers can't swipe the card: they are offered what the swipes do, and dismissing.
 * Without the skip button they can always skip.
 *
 * The progress line shows [positionMs] (by default [PlayerUiState.positionMs]); only drawing it
 * reads the position, so a position update doesn't recompose the card.
 *
 * Extension point: extra buttons in the Row.
 */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    actions: PlayerActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    positionMs: () -> Long = { state.positionMs },
    gestures: PlayerGestures = PlayerGestures.Default,
    buttons: PlayerButtons = PlayerButtons.Default,
    onShowAlbum: () -> Unit = {},
    onShowArtist: () -> Unit = {},
) {
    val none = PlayerGestureAction.None
    val dismissLabel = stringResource(R.string.player_dismiss)
    val onAction = remember(actions, onClick, onShowAlbum, onShowArtist) {
        { action: PlayerGestureAction ->
            performPlayerGesture(action, actions, onOpenPlayer = onClick, onShowAlbum = onShowAlbum, onShowArtist = onShowArtist)
        }
    }
    val swipeActions = gestureAccessibilityActions(
        GesturePlace.MiniPlayer,
        gestures.miniPlayerSwipeLeft, gestures.miniPlayerSwipeRight, gestures.miniPlayerSwipeUp,
        if (buttons.miniPlayerSkipNext) none else PlayerGestureAction.Next,
        onAction = onAction,
    )
    val horizontal = rememberDragOffset()
    val vertical = rememberDragOffset()
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .testTag(MINI_PLAYER_TAG)
            .semantics {
                customActions = swipeActions + CustomAccessibilityAction(dismissLabel) { actions.dismissPlayback(); true }
            }
            .horizontalSwipe(
                offset = horizontal,
                canSwipeLeft = gestures.miniPlayerSwipeLeft != none,
                canSwipeRight = gestures.miniPlayerSwipeRight != none,
                thresholdFraction = SWIPE_DRAG_FRACTION,
                onSwipeLeft = { onAction(gestures.miniPlayerSwipeLeft) },
                onSwipeRight = { onAction(gestures.miniPlayerSwipeRight) },
            )
            .verticalSwipe(
                offset = vertical,
                thresholdFraction = VERTICAL_SWIPE_FRACTION,
                onSwipeUp = if (gestures.miniPlayerSwipeUp == none) null else {
                    { onAction(gestures.miniPlayerSwipeUp) }
                },
                onSwipeDown = actions::dismissPlayback,
                exitOnSwipeDown = true,
            )
            .graphicsLayer { translationY = vertical.value.coerceAtLeast(0f) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Box(
            Modifier.graphicsLayer {
                // Skip and open gestures move the content a little inside the card.
                translationX = horizontal.value * FOLLOW
                translationY = vertical.value.coerceAtMost(0f) * FOLLOW
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(MINI_PLAYER_HEIGHT).padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AnimatedContent(
                    targetState = MiniFace(state.currentTrackId, state.currentArtwork, state.title, state.artist),
                    modifier = Modifier.weight(1f),
                    transitionSpec = { skipTransform(state.skipDirection, fraction = 0.4f) },
                    contentKey = { it.id },
                    label = "miniTrack",
                ) { face ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Artwork(
                            model = face.model,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                            contentDescription = stringResource(R.string.player_artwork),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = face.title ?: stringResource(R.string.player_unknown_title),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = face.artist ?: stringResource(R.string.player_unknown_artist),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(onClick = actions::togglePlayPause) {
                    AnimatedPlayPauseIcon(state.isPlaying, iconModifier = Modifier.size(32.dp))
                }
                if (buttons.miniPlayerSkipNext) SkipNextButton(actions::skipToNext)
            }
            // Glides between the player's position updates instead of stepping.
            val position = rememberSmoothPosition(positionMs)
            val duration = state.durationMs
            LinearProgressIndicator(
                progress = { if (duration > 0) (position.value / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.BottomCenter),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
    }
}

/** Share of the finger's movement the mini player's content follows. */
private const val FOLLOW = 0.4f

/** Fraction of the card's width a horizontal drag must pass to skip. */
private const val SWIPE_DRAG_FRACTION = 0.25f

/** Fraction of the card's height a vertical drag must pass to open or dismiss the player. */
private const val VERTICAL_SWIPE_FRACTION = 0.4f

private val sampleState = PlayerUiState(
    currentTrackId = "1",
    title = "Sample Song",
    artist = "Sample Artist",
    isPlaying = true,
    positionMs = 61_000,
    durationMs = 215_000,
)

@Preview(showBackground = true)
@Composable
private fun MiniPlayerPreview() {
    PbmTheme { MiniPlayer(sampleState, NoOpPlayerActions, onClick = {}) }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MiniPlayerDarkPreview() {
    PbmTheme { MiniPlayer(sampleState, NoOpPlayerActions, onClick = {}) }
}
