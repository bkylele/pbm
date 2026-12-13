package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.theme.PbmTheme

/**
 * One song in a list: artwork, title, "artist • album" and duration.
 *
 * Extension points: [leadingContent] (the album screen shows track numbers there),
 * [subtitle], [trailingContent] (e.g. a "more" menu button) and [onLongClick] (e.g. a context
 * menu).
 */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    subtitle: String = defaultSubtitle(track),
    /** What [Artwork] shows. Lists pass the album's artwork so one album's songs share one image. */
    artwork: Any? = track.artwork,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    leadingContent: @Composable () -> Unit = {
        Artwork(
            model = artwork,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        )
    },
    trailingContent: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // The "now playing" mark grows in and out rather than popping.
            AnimatedVisibility(
                visible = isCurrent,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.library_now_playing),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (track.durationMs > 0) {
                Text(
                    text = formatDuration(track.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    },
) {
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(MOTION_MEDIUM),
        label = "titleColor",
    )
    val swipeLeft by rememberUpdatedState(onSwipeLeft)
    val swipeRight by rememberUpdatedState(onSwipeRight)
    val swipeThreshold = with(LocalDensity.current) { 64.dp.toPx() }
    ListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.then(
            if (onSwipeLeft == null && onSwipeRight == null) Modifier else Modifier.pointerInput(onSwipeLeft != null, onSwipeRight != null) {
                var distance = 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, drag -> change.consume(); distance += drag },
                    onDragEnd = {
                        when {
                            distance < -swipeThreshold -> swipeLeft?.invoke()
                            distance > swipeThreshold -> swipeRight?.invoke()
                        }
                        distance = 0f
                    },
                    onDragCancel = { distance = 0f },
                )
            }
        ),
        leadingContent = leadingContent,
        supportingContent = {
            Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = trailingContent,
    ) {
        Text(
            text = track.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = titleColor,
        )
    }
}

/** "Artist • Album", or "Unknown artist" when the song has neither tag. */
@Composable
private fun defaultSubtitle(track: Track): String {
    val unknownArtist = stringResource(R.string.library_unknown_artist)
    return listOfNotNull(track.artist, track.album).joinToString(" • ").ifEmpty { unknownArtist }
}

@Preview(showBackground = true)
@Composable
private fun TrackRowPreview() {
    PbmTheme {
        TrackRow(
            track = Track("1", Uri.EMPTY, "Some Song", "Artist", "Album", 215_000),
            isCurrent = true,
            onClick = {},
        )
    }
}
