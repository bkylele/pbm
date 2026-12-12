package com.pbm.player.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.MOTION_SHORT

/**
 * Frame shared by the album and artist screens: a top bar with a back button and [title], then
 * [content]. When the item is missing ([content] null) it shows a spinner while the library is
 * still [loading] (e.g. right after the app was restarted on this screen), else a short message
 * (e.g. the album disappeared in a rescan).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailScaffold(
    title: String,
    loading: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    content: (@Composable () -> Unit)?,
) {
    Column(modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.library_navigate_back))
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

private enum class DetailBody { Content, Loading, Missing }
