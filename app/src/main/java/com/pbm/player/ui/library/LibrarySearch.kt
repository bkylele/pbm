package com.pbm.player.ui.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.SearchText
import com.pbm.player.data.Track

/** Keeps the active sort order in every tab while filtering the library. */
internal data class LibraryEntries(
    val tracks: List<Track>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val favorites: List<Track> = emptyList(),
) {
    /**
     * The entries with [query] in their names, see [SearchText]. When nothing at all has the whole
     * text, songs with every one of its words somewhere, and their albums and artists.
     */
    fun search(query: String): LibraryEntries {
        val text = SearchText(query)
        val whole = matching(text, tracks.filter(text::matches))
        val nothing = whole.tracks.isEmpty() && whole.albums.isEmpty() && whole.artists.isEmpty()
        return if (nothing) matching(text, tracks.filter(text::matchesEveryWord)) else whole
    }

    /** [matchingTracks], the albums and artists that hold one of them or are named [text], and the favorites among them. */
    private fun matching(text: SearchText, matchingTracks: List<Track>): LibraryEntries {
        val trackIds = matchingTracks.mapTo(HashSet()) { it.id }
        val matchingAlbums = albums.filter { album ->
            text.isIn(album.title) || text.isIn(album.artist) || album.tracks.any { it.id in trackIds }
        }
        val matchingArtists = artists.filter { artist ->
            text.isIn(artist.name) || artist.tracks.any { it.id in trackIds }
        }
        return LibraryEntries(matchingTracks, matchingAlbums, matchingArtists, favorites.filter { it.id in trackIds })
    }
}

/** Shows and hides the search field, so that it takes no room from the lists until it is wanted. */
@Composable
internal fun LibrarySearchButton(isOpen: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onToggle,
        colors = if (isOpen) IconButtonDefaults.iconButtonColors(colors.secondaryContainer, colors.onSecondaryContainer) else IconButtonDefaults.iconButtonColors(),
    ) {
        Icon(Icons.Rounded.Search, stringResource(if (isOpen) R.string.library_close_search else R.string.library_open_search))
    }
}

/** With [takeFocus] the keyboard opens for it right away; [onFocusTaken] then ends the request. */
@Composable
internal fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    takeFocus: Boolean,
    onFocusTaken: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(takeFocus) {
        if (takeFocus) {
            requester.requestFocus()
            onFocusTaken()
        }
    }
    val label = stringResource(R.string.library_search)
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().focusRequester(requester).semantics { contentDescription = label },
        placeholder = { Text(label, maxLines = 1) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.library_clear_search))
                }
            }
        } else null,
        shape = MaterialTheme.shapes.large,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}
