package com.pbm.player.ui.library

import android.net.Uri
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.theme.PbmTheme

/**
 * One song in the library list.
 *
 * Extension points: [trailingContent] (e.g. a "more" menu button), [onLongClick] (e.g. a
 * context menu), and the leading [Artwork]
 * (pass real embedded art once the data layer provides it).
 */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    trailingContent: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isCurrent) {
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
    val unknownArtist = stringResource(R.string.library_unknown_artist)
    val subtitle = listOfNotNull(
        track.artist?.takeIf { it.isNotBlank() },
        track.album?.takeIf { it.isNotBlank() },
    ).joinToString(" • ").ifEmpty { unknownArtist }

    ListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        leadingContent = {
            Artwork(
                model = track.artwork,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
            )
        },
        supportingContent = {
            Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = trailingContent,
    ) {
        Text(
            text = track.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
        )
    }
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
