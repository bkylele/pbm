package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.RepeatMode
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.components.Emphasized
import com.pbm.player.ui.components.FavoriteButton
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.pressScale

/** Big circular play/pause button. Size it via [modifier]; defaults to 72dp. */
@Composable
fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(72.dp).pressScale(interaction),
        interactionSource = interaction,
    ) {
        AnimatedPlayPauseIcon(isPlaying, iconModifier = Modifier.size(40.dp))
    }
}

/**
 * Play/pause icon that morphs (crossfade + scale) between its two states. It is described as the
 * action a tap does ("Pause" while playing), once, even while both icons show during the morph.
 */
@Composable
internal fun AnimatedPlayPauseIcon(isPlaying: Boolean, modifier: Modifier = Modifier, iconModifier: Modifier = Modifier) {
    val description = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play)
    AnimatedContent(
        targetState = isPlaying,
        modifier = modifier.semantics { contentDescription = description },
        transitionSpec = {
            (fadeIn(tween(200, delayMillis = 60)) + scaleIn(tween(250, easing = Emphasized), initialScale = 0.6f))
                .togetherWith(fadeOut(tween(120)) + scaleOut(tween(200), targetScale = 0.6f))
        },
        label = "playPauseIcon",
    ) { playing ->
        Icon(
            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = iconModifier,
        )
    }
}

/**
 * Slides the old content out and the new content in, [fraction] of the container's width, in
 * [direction] (Forward: new comes from the right), with a crossfade.
 */
internal fun skipTransform(direction: SkipDirection, fraction: Float): ContentTransform {
    val sign = if (direction == SkipDirection.Forward) 1 else -1
    return (
        slideInHorizontally(tween(SKIP_ANIMATION_MS, easing = Emphasized)) { (it * fraction).toInt() * sign } +
            fadeIn(tween(SKIP_ANIMATION_MS, easing = Emphasized))
        ) togetherWith (
        slideOutHorizontally(tween(SKIP_ANIMATION_MS, easing = Emphasized)) { -(it * fraction).toInt() * sign } +
            fadeOut(tween(SKIP_ANIMATION_MS / 2, easing = Emphasized))
        )
}

private const val SKIP_ANIMATION_MS = 350

@Composable
fun SkipPreviousButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, modifier = modifier.pressScale(interaction), interactionSource = interaction) {
        Icon(
            Icons.Rounded.SkipPrevious,
            contentDescription = stringResource(R.string.player_previous),
            modifier = Modifier.size(36.dp),
        )
    }
}

@Composable
fun SkipNextButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, modifier = modifier.pressScale(interaction), interactionSource = interaction) {
        Icon(
            Icons.Rounded.SkipNext,
            contentDescription = stringResource(R.string.player_next),
            modifier = Modifier.size(36.dp),
        )
    }
}

/** Selected toggles use a filled circle so their state is clear at a glance. */
@Composable
private fun toggleBackground(on: Boolean) = animateColorAsState(
    targetValue = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    animationSpec = tween(MOTION_MEDIUM),
    label = "toggleBackground",
).value

@Composable
private fun toggleTint(on: Boolean) = animateColorAsState(
    targetValue = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    animationSpec = tween(MOTION_MEDIUM),
    label = "toggleTint",
).value

@Composable
private fun toggleEmphasis(on: Boolean) = animateFloatAsState(
    targetValue = if (on) 1.06f else 1f,
    animationSpec = tween(MOTION_MEDIUM),
    label = "toggleEmphasis",
).value

/** The heart of the current song. */
@Composable
internal fun CurrentSongFavoriteButton(state: PlayerUiState, actions: PlayerActions) {
    FavoriteButton(state.isFavorite, actions::toggleFavorite, subject = state.currentTrackId, iconSize = 28.dp)
}

@Composable
fun ShuffleButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val emphasis = toggleEmphasis(enabled)
    val description = stringResource(R.string.player_shuffle)
    val stateText = stringResource(if (enabled) R.string.player_shuffle_enabled else R.string.player_shuffle_disabled)
    IconButton(
        onClick = onClick,
        modifier = modifier
            .background(toggleBackground(enabled), CircleShape)
            .pressScale(interaction)
            .semantics { contentDescription = description; stateDescription = stateText },
        interactionSource = interaction,
    ) {
        Icon(
            Icons.Rounded.Shuffle,
            contentDescription = null,
            modifier = Modifier.graphicsLayer { scaleX = emphasis; scaleY = emphasis },
            tint = toggleTint(enabled),
        )
    }
}

@Composable
fun RepeatButton(mode: RepeatMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val enabled = mode != RepeatMode.Off
    val description = stringResource(R.string.player_repeat)
    val stateText = stringResource(
        when (mode) {
            RepeatMode.Off -> R.string.player_repeat_off
            RepeatMode.All -> R.string.player_repeat_all
            RepeatMode.One -> R.string.player_repeat_one
        },
    )
    val tint = toggleTint(enabled)
    val emphasis = toggleEmphasis(enabled)
    IconButton(
        onClick = onClick,
        modifier = modifier
            .background(toggleBackground(enabled), CircleShape)
            .pressScale(interaction)
            .semantics { contentDescription = description; stateDescription = stateText },
        interactionSource = interaction,
    ) {
        Crossfade(targetState = mode == RepeatMode.One, label = "repeatIcon") { one ->
            Icon(
                imageVector = if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { scaleX = emphasis; scaleY = emphasis },
                tint = tint,
            )
        }
    }
}

/**
 * Queue preview and toggles above the transport controls selected in [buttons].
 * Extension point: add/replace buttons here.
 */
@Composable
fun PlayerControlsRow(
    state: PlayerUiState,
    actions: PlayerActions,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    buttons: PlayerButtons = PlayerButtons.Default,
    /** The heart, when it isn't beside the title. */
    favorite: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpNextLabel(state, Modifier.weight(1f), onOpenQueue)
            favorite()
            ShuffleButton(state.shuffleEnabled, actions::toggleShuffle)
            RepeatButton(state.repeatMode, actions::cycleRepeatMode)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (buttons.nowPlayingSkipPrevious) SkipPreviousButton(actions::skipToPrevious)
            if (buttons.nowPlayingPlayPause) PlayPauseButton(state.isPlaying, actions::togglePlayPause)
            if (buttons.nowPlayingSkipNext) SkipNextButton(actions::skipToNext)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UpNextLabel(state: PlayerUiState, modifier: Modifier = Modifier, onOpenQueue: (() -> Unit)? = null) {
    val next = when {
        state.repeatMode == RepeatMode.One -> state.title to state.artist
        state.next != null -> state.next.title to state.next.artist
        state.queued.isNotEmpty() -> state.queued.first().title to state.queued.first().artist
        state.upcomingContext.isNotEmpty() -> state.upcomingContext.first().title to state.upcomingContext.first().artist
        state.repeatMode == RepeatMode.All -> state.title to state.artist
        else -> null
    }
    val unknownArtist = stringResource(R.string.player_unknown_artist)
    val label = if (next == null) {
        stringResource(R.string.player_up_next_empty)
    } else {
        stringResource(R.string.player_up_next_track, next.first ?: stringResource(R.string.player_unknown_title), next.second ?: unknownArtist)
    }
    Text(
        text = label,
        modifier = modifier
            .then(if (onOpenQueue != null) Modifier.widthIn(min = 140.dp).clickable(onClick = onOpenQueue) else Modifier)
            .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 900, spacing = MarqueeSpacing(24.dp))
            .then(if (onOpenQueue != null) Modifier.padding(horizontal = 4.dp, vertical = 10.dp) else Modifier),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        textAlign = TextAlign.Start,
    )
}
