package com.pbm.player.ui.player

import android.content.res.Configuration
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.theme.PbmTheme

/**
 * Full-screen now playing. Extension points: [topBarActions] (e.g. queue/overflow button),
 * and the sub-composables below which can be swapped out individually.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    topBarActions: @Composable RowScope.() -> Unit = {},
) {
    val surface = MaterialTheme.colorScheme.surface
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(surface)
            .background(
                Brush.verticalGradient(
                    listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), surface),
                ),
            )
            .safeDrawingPadding(),
    ) {
        NowPlayingTopBar(onCollapse = onCollapse, actions = topBarActions)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * WIDE_LAYOUT_RATIO) {
                // Landscape / wide windows: artwork on the left, details and controls on the right.
                // Each side gets half the width, so the controls always keep room.
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        NowPlayingArtwork(
                            model = state.artworkData ?: state.artworkUri,
                            modifier = Modifier.aspectRatio(1f),
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Scrolls instead of clipping in very short windows (e.g. split screen).
                        NowPlayingDetails(state, actions, Modifier.verticalScroll(rememberScrollState()))
                    }
                }
            } else {
                // Artwork just below the top bar and the details just below the artwork; the
                // height left over goes under the controls, keeping them clear of the bottom
                // edge (a natural place for future actions such as a queue button). On short
                // screens the artwork shrinks so the controls still fit.
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    Spacer(Modifier.size(16.dp))
                    Box(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        NowPlayingArtwork(
                            model = state.artworkData ?: state.artworkUri,
                            modifier = Modifier.padding(horizontal = 8.dp).aspectRatio(1f),
                        )
                    }
                    Spacer(Modifier.size(32.dp))
                    NowPlayingDetails(state, actions)
                    Spacer(Modifier.size(48.dp))
                }
            }
        }
    }
}

/** Width-to-height ratio above which the side-by-side layout is used. */
private const val WIDE_LAYOUT_RATIO = 1.2f

/** The large rounded cover. */
@Composable
private fun NowPlayingArtwork(model: Any?, modifier: Modifier = Modifier) {
    Artwork(
        model = model,
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        contentDescription = stringResource(R.string.player_artwork),
    )
}

/** Title/artist, seek bar and transport controls. */
@Composable
private fun NowPlayingDetails(state: PlayerUiState, actions: PlayerActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        TrackInfo(title = state.title, artist = state.artist)
        Spacer(Modifier.size(16.dp))
        SeekBar(state.positionMs, state.durationMs, actions::seekTo)
        Spacer(Modifier.size(8.dp))
        PlayerControlsRow(state, actions)
    }
}

/** Collapse button, centered label, and [actions] at the end. */
@Composable
fun NowPlayingTopBar(
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCollapse) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.player_collapse))
        }
        Text(
            text = stringResource(R.string.player_now_playing),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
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

/** Title and artist, with a [trailing] slot (e.g. a like button) at the end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackInfo(
    title: String?,
    artist: String?,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title ?: stringResource(R.string.player_unknown_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.basicMarquee(),
            )
            Text(
                text = artist ?: stringResource(R.string.player_unknown_artist),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
