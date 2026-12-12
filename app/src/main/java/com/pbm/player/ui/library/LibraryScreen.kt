package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme

/**
 * Library screen: top bar plus one of the states below. Stateless.
 *
 * Extension points: top bar actions, [LibraryHeader] (sort/filter chips), the per-state
 * composables, and [TrackRow]'s trailing slot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    currentTrackId: String?,
    onChooseFolder: () -> Unit,
    onRescan: () -> Unit,
    onTrackClick: (index: Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Side insets (navigation bar or camera cutout in landscape) for everything; the top bar
    // handles the status bar, and the parent passes the bottom inset in contentPadding.
    Column(modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        TopAppBar(
            title = { Text(state.folderName ?: stringResource(R.string.library_default_title)) },
            actions = {
                if (state.folderName != null) {
                    IconButton(onClick = onRescan) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.library_action_rescan))
                    }
                }
                IconButton(onClick = onChooseFolder) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        stringResource(R.string.library_action_choose_folder),
                    )
                }
            },
        )
        if (state.isRefreshing) {
            val progress = state.scanProgress?.fraction()
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        val bodyModifier = Modifier.fillMaxWidth().weight(1f)
        when {
            state.folderName == null && !state.isLoading ->
                EmptyFolderState(onChooseFolder, bodyModifier, contentPadding)
            state.isLoading -> LoadingState(state.scanProgress, bodyModifier, contentPadding)
            state.errorMessage != null ->
                ErrorState(state.errorMessage, onRescan, onChooseFolder, bodyModifier, contentPadding)
            state.tracks.isEmpty() -> NoTracksState(onChooseFolder, bodyModifier, contentPadding)
            else -> TrackList(
                tracks = state.tracks,
                currentTrackId = currentTrackId,
                onTrackClick = onTrackClick,
                onShufflePlay = onShufflePlay,
                onPlayAll = onPlayAll,
                modifier = bodyModifier,
                contentPadding = contentPadding,
            )
        }
    }
}

@Composable
private fun CenteredMessage(
    modifier: Modifier,
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.padding(contentPadding).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) { content() }
}

@Composable
private fun EmptyFolderState(
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    CenteredMessage(modifier, contentPadding) {
        Icon(
            Icons.Rounded.LibraryMusic,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.library_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(4.dp))
        Button(onClick = onChooseFolder) {
            Text(stringResource(R.string.library_action_choose_folder))
        }
    }
}

@Composable
private fun LoadingState(
    progress: ScanProgress?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    CenteredMessage(modifier, contentPadding) {
        val fraction = progress?.fraction()
        if (fraction != null) {
            CircularProgressIndicator(progress = { fraction })
        } else {
            CircularProgressIndicator()
        }
        Text(
            text = if (progress != null && progress.total > 0) {
                pluralStringResource(R.plurals.library_loading_progress, progress.total, progress.done, progress.total)
            } else {
                stringResource(R.string.library_loading)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Share of the scan done, or null while the total is still unknown. */
private fun ScanProgress.fraction(): Float? =
    if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null

@Composable
private fun ErrorState(
    message: String,
    onRescan: () -> Unit,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    CenteredMessage(modifier, contentPadding) {
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRescan) { Text(stringResource(R.string.library_error_retry)) }
            FilledTonalButton(onClick = onChooseFolder) {
                Text(stringResource(R.string.library_action_choose_folder))
            }
        }
    }
}

@Composable
private fun NoTracksState(
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    CenteredMessage(modifier, contentPadding) {
        Text(
            stringResource(R.string.library_no_tracks),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onChooseFolder) {
            Text(stringResource(R.string.library_choose_another_folder))
        }
    }
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    currentTrackId: String?,
    onTrackClick: (Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyColumn(modifier = modifier, contentPadding = contentPadding) {
        item(key = "header", contentType = "header") {
            LibraryHeader(
                trackCount = tracks.size,
                onShufflePlay = onShufflePlay,
                onPlay = onPlayAll,
            )
        }
        itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(
                track = track,
                isCurrent = track.id == currentTrackId,
                onClick = { onTrackClick(index) },
            )
        }
    }
}

/**
 * Song count plus Shuffle / Play buttons. Extension point: sort and filter chips go here.
 */
@Composable
fun LibraryHeader(
    trackCount: Int,
    onShufflePlay: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.library_song_count, trackCount, trackCount),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onShufflePlay, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.library_shuffle))
            }
            FilledTonalButton(onClick = onPlay, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.library_play))
            }
        }
    }
}

private val previewTracks = listOf(
    Track("1", Uri.EMPTY, "First Song", "Sample Artist", "Sample Album", 200_000),
    Track("2", Uri.EMPTY, "A very long song title that should be truncated with an ellipsis", "Some Artist", null, 245_000),
    Track("3", Uri.EMPTY, "Untitled", null, null, 0),
)

private val previewState = LibraryUiState(
    folderName = "Music",
    tracks = previewTracks,
    isLoading = false,
    errorMessage = null,
)

@Composable
private fun PreviewLibrary(state: LibraryUiState) {
    PbmTheme {
        LibraryScreen(state, "2", {}, {}, {}, {}, {}, Modifier.fillMaxSize())
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryLightPreview() = PreviewLibrary(previewState)

@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LibraryDarkPreview() = PreviewLibrary(previewState)

@Preview(showBackground = true)
@Composable
private fun LibraryEmptyPreview() =
    PreviewLibrary(LibraryUiState())
