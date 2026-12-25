package com.pbm.player.ui.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.Track
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.MOTION_SHORT

/**
 * Frame shared by the album and artist screens: a top bar that shows [title] and a back button
 * or the selection controls, then [content]. When [content] is null, this shows a spinner while
 * [loading] (e.g. after an app restart) or a message (e.g. if the album disappeared in a rescan).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailScaffold(
    title: String,
    loading: Boolean,
    onBack: () -> Unit,
    selection: DetailTrackSelection,
    onPlaySelected: (List<Track>) -> Unit,
    onQueueSelected: (List<Track>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    favorites: FavoriteSongs = FavoriteSongs(),
    onSetFavorite: (List<Track>, Boolean) -> Unit = { _, _ -> },
    /** In the top bar while nothing is selected. */
    actions: @Composable RowScope.() -> Unit = {},
    content: (@Composable () -> Unit)?,
) {
    BackHandler(enabled = selection.isActive, onBack = selection::clear)
    Column(modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        TopAppBar(
            title = {
                if (selection.isActive) LibrarySelectionTitle(selection.selectedIds.size)
                else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = {
                if (!selection.isActive) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.library_navigate_back))
                    }
                }
            },
            actions = {
                if (selection.isActive) {
                    val allFavorites = selection.isAllIn(favorites)
                    LibrarySelectionActions(
                        allFavorites = allFavorites,
                        onFavorite = { selection.applyToTracks { onSetFavorite(it, !allFavorites) } },
                        onQueue = { selection.applyToTracks(onQueueSelected) },
                        onPlay = { selection.applyToTracks(onPlaySelected) },
                        onClear = selection::clear,
                    )
                } else {
                    actions()
                }
            },
        )
        // Loading → content (e.g. after the app restarted on this page) fades instead of popping.
        val shown = when {
            content != null -> DetailBody.Content
            loading -> DetailBody.Loading
            else -> DetailBody.Missing
        }
        AnimatedContent(
            targetState = shown,
            transitionSpec = { fadeIn(tween(MOTION_MEDIUM)) togetherWith fadeOut(tween(MOTION_SHORT)) },
            label = "detailBody",
        ) { body ->
            when (body) {
                DetailBody.Content -> content?.invoke()
                DetailBody.Loading -> CircularProgressIndicator(Modifier.fillMaxSize().wrapContentSize())
                DetailBody.Missing -> Text(
                    stringResource(R.string.album_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(contentPadding).padding(32.dp),
                )
            }
        }
    }
}

@Composable
internal fun DetailQueueButton(@StringRes label: Int, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}

private enum class DetailBody { Content, Loading, Missing }
