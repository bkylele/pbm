package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.QueueSection
import com.pbm.player.ui.components.EmphasizedAccelerate
import com.pbm.player.ui.components.EmphasizedDecelerate
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.MOTION_SHORT
import com.pbm.player.ui.components.pressScale

/** Where the queue's current song is, seen from the rows on screen. */
internal enum class CurrentSongPlace { OnScreen, Above, Below }

/**
 * Finds the row with [currentKey]. A row counts as on screen while at least half of it shows.
 * Only the rows on screen are looked at, so a long queue costs nothing: when the current song isn't
 * among them, it is below rows of [QueueSection.Played] and above all others.
 */
internal fun LazyListLayoutInfo.currentSongPlace(currentKey: Any): CurrentSongPlace {
    val first = visibleItemsInfo.firstOrNull() ?: return CurrentSongPlace.OnScreen // Not laid out yet.
    val current = visibleItemsInfo.firstOrNull { it.key == currentKey }
        ?: return if (first.contentType == QueueSection.Played) CurrentSongPlace.Below else CurrentSongPlace.Above
    val shown = minOf(current.offset + current.size, viewportEndOffset) - maxOf(current.offset, viewportStartOffset)
    return when {
        shown * 2 >= current.size -> CurrentSongPlace.OnScreen
        current.offset < viewportStartOffset -> CurrentSongPlace.Above
        else -> CurrentSongPlace.Below
    }
}

/**
 * Pops up from the bottom of the queue while the current song is scrolled off screen; [onClick]
 * scrolls back to it. The arrow points to where the song is.
 */
@Composable
internal fun QueueReturnButton(place: () -> CurrentSongPlace, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val now = place()
    // On its way out the button keeps the arrow it had.
    val arrow = remember { arrayOf(CurrentSongPlace.Above) }
    if (now != CurrentSongPlace.OnScreen) arrow[0] = now
    AnimatedVisibility(
        visible = now != CurrentSongPlace.OnScreen,
        modifier = modifier,
        enter = slideInVertically(tween(MOTION_MEDIUM, easing = EmphasizedDecelerate)) { it } + fadeIn(tween(MOTION_SHORT)),
        exit = slideOutVertically(tween(MOTION_SHORT, easing = EmphasizedAccelerate)) { it } + fadeOut(tween(MOTION_SHORT)),
    ) {
        val interactions = remember { MutableInteractionSource() }
        Button(
            onClick = onClick,
            // The padding is inside the animated part, so that the button's shadow isn't cut off.
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).pressScale(interactions, pressedScale = 0.95f),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp, pressedElevation = 3.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            interactionSource = interactions,
        ) {
            Icon(
                if (arrow[0] == CurrentSongPlace.Above) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.queue_back_to_current), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Room to leave at the end of the queue while the [QueueReturnButton] shows, so that the last rows
 * can be scrolled clear of it: its touch target and the space around it.
 *
 * The list doesn't jump when the room goes away again. The button only shows at the end of the queue
 * if the current song is off screen there, so the room is always scrolled away before the song is
 * back.
 */
internal val QUEUE_RETURN_BUTTON_ROOM = 72.dp
