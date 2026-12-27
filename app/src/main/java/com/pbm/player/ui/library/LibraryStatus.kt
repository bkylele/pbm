package com.pbm.player.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.ScanProgress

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
internal fun EmptyFolderState(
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
internal fun LoadingState(
    scanProgress: () -> ScanProgress?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    CenteredMessage(modifier, contentPadding) {
        val progress = scanProgress()
        val fraction = progress?.fraction()
        if (fraction != null) {
            val shown by animateFloatAsState(fraction, label = "scanProgress")
            CircularProgressIndicator(progress = { shown })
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
internal fun ScanProgress.fraction(): Float? =
    if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null

@Composable
internal fun ErrorState(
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
internal fun NoTracksState(
    onRescan: () -> Unit,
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
        // The files may come back, say when a memory card is in again.
        TextButton(onClick = onRescan) { Text(stringResource(R.string.library_error_retry)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoFavorites(isRefreshing: Boolean, onRescan: () -> Unit, modifier: Modifier, contentPadding: PaddingValues) {
    // Pull to refresh like the tabs with songs: a scan can bring a favorite's file back.
    PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRescan, modifier = modifier) {
        // Scrollable only so that the pull reaches the box.
        CenteredMessage(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentPadding) {
            Icon(
                Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(R.string.favorites_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.favorites_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
