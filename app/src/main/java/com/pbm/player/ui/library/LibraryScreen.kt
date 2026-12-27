package com.pbm.player.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.theme.PbmTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/**
 * Library screen: top bar, then either a status (no folder, scanning, error, no songs) or the
 * Songs / Albums / Artists / Favorites tabs, which share a search field (opened by a button in the top bar)
 * and keep their own scroll states.
 *
 * [state] and [currentTrackId] are read where they are shown: a scan updates the state up to
 * once per frame, and only the progress bar recomposes for that; the tabs recompose when what
 * they list changes, and a song change recomposes the rows that show it.
 *
 * Extension points: top bar actions, [LibraryTab] (new tabs such as Folders or Genres), each
 * tab's header row, and the row composables ([TrackRow], [AlbumCard], [ArtistRow]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: () -> LibraryUiState,
    currentTrackId: () -> String?,
    onChooseFolder: () -> Unit,
    onRescan: () -> Unit,
    onTrackClick: (tracks: List<Track>, index: Int) -> Unit,
    onShufflePlay: (List<Track>) -> Unit,
    modifier: Modifier = Modifier,
    onShuffleAlbums: (List<Album>) -> Unit = {},
    onAlbumClick: (Album) -> Unit = {},
    onArtistClick: (Artist) -> Unit = {},
    onSongSortChange: (SortOrder<SongSortKey>) -> Unit = {},
    onAlbumSortChange: (SortOrder<AlbumSortKey>) -> Unit = {},
    onArtistSortChange: (SortOrder<ArtistSortKey>) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    topBarActions: @Composable RowScope.() -> Unit = {},
    onSettings: () -> Unit = {},
    pagerState: PagerState = rememberPagerState { LibraryTab.entries.size },
    tabsAtBottom: Boolean = false,
    trackActions: TrackActions = TrackActions.None,
    onFavoriteSortChange: (SortOrder<FavoriteSortKey>) -> Unit = {},
    /** Plays the Favorites tab's songs from one of them, and shuffled. */
    onFavoriteClick: (tracks: List<Track>, index: Int) -> Unit = onTrackClick,
    onShuffleFavorites: (List<Track>) -> Unit = onShufflePlay,
) {
    val currentState by rememberUpdatedState(state)
    // The parts of the state that each part of the screen shows, so each recomposes only when
    // its part changes.
    val body by remember { derivedStateOf { currentState().body() } }
    val isRefreshing by remember { derivedStateOf { currentState().isRefreshing } }
    val error by remember { derivedStateOf { currentState().error } }
    val content by remember { derivedStateOf { currentState().listed() } }
    var query by rememberSaveable { mutableStateOf("") }
    // Scroll-to-top requests per tab: a title tap scrolls the tab on screen, a search every tab.
    // Saved, like the tabs' own record of the last request they handled (see [ScrollToTopOnRequest]).
    var topScrollRequests by rememberSaveable { mutableStateOf(List(LibraryTab.entries.size) { 0 }) }
    fun requestTopScroll(tab: LibraryTab?) {
        topScrollRequests = topScrollRequests.mapIndexed { index, count ->
            if (tab == null || tab.ordinal == index) count + 1 else count
        }
    }
    // Saved, so a selection survives rotation, folding, and a trip to Now Playing and back.
    var selectionTab by rememberSaveable { mutableStateOf<LibraryTab?>(null) }
    val selection = rememberIdSelection()
    // Looked up when an action needs them, rather than on every recomposition.
    fun selectedTracks(): List<Track> = when (selectionTab) {
        LibraryTab.Songs -> content.tracks.filter { it.id in selection.selectedIds }
        LibraryTab.Albums -> content.albums.filter { it.id in selection.selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
        LibraryTab.Artists -> content.artists.filter { it.id in selection.selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
        LibraryTab.Favorites -> content.favorites.filter { it.id in selection.selectedIds }
        null -> emptyList()
    }
    fun clearSelection() {
        selection.clear()
        selectionTab = null
    }
    fun toggleSelection(tab: LibraryTab, id: String) {
        if (selectionTab != tab) selection.clear()
        selection.toggle(id)
        selectionTab = tab.takeIf { selection.isActive }
    }
    fun search(text: String) {
        query = text
        clearSelection()
        requestTopScroll(null)
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // Only a tap on the button opens the keyboard, not rotating or coming back to an open search.
    var searchTakesFocus by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun closeSearch() {
        focus.clearFocus()
        searchTakesFocus = false
        searchOpen = false
        // A search nobody can see must not go on hiding songs.
        if (query.isNotEmpty()) search("")
    }
    BackHandler(enabled = searchOpen && body == LibraryBody.Tabs, onBack = ::closeSearch)
    // After the search's, so that Back ends a selection among the results first.
    BackHandler(enabled = selection.isActive, onBack = ::clearSelection)
    // After a rescan, drops what the library no longer has. Runs for the first library too, but
    // then (a restored selection) finds nothing to drop; nothing is dropped while still loading.
    LaunchedEffect(Unit) {
        snapshotFlow {
            currentState().takeUnless { it.isLoading }?.let { it.library to if (selectionTab == LibraryTab.Favorites) it.favorites else null }
        }.filterNotNull().distinctUntilChanged().collect { (library, favorites) ->
            selection.retain {
                when (selectionTab) {
                    LibraryTab.Songs -> library.tracks.mapTo(HashSet()) { it.id }
                    LibraryTab.Albums -> library.albums.mapTo(HashSet()) { it.id }
                    LibraryTab.Artists -> library.artists.mapTo(HashSet()) { it.id }
                    LibraryTab.Favorites -> favorites.orEmpty().mapTo(HashSet()) { it.id }
                    null -> emptySet()
                }
            }
            if (!selection.isActive) selectionTab = null
        }
    }
    // Side insets (navigation bar or camera cutout in landscape) for everything; the top bar
    // handles the status bar, while the parent keeps the bottom stack outside this viewport.
    Column(modifier = modifier
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        TopAppBar(
            title = {
                if (selection.isActive) LibrarySelectionTitle(selection.selectedIds.size)
                else AppName(
                    Modifier.clickable(onClickLabel = stringResource(R.string.library_scroll_to_top)) {
                        requestTopScroll(LibraryTab.entries[pagerState.currentPage])
                    },
                )
            },
            actions = {
                if (selection.isActive) {
                    val allFavorites = remember(content, selectionTab, selection.selectedIds) {
                        content.favoriteSongs.containsAll(selectedTracks())
                    }
                    LibrarySelectionActions(
                        allFavorites = allFavorites,
                        onFavorite = { trackActions.setFavorite(selectedTracks(), !allFavorites); clearSelection() },
                        onQueue = { trackActions.queueSelected(selectedTracks()); clearSelection() },
                        onPlay = { trackActions.playSelected(selectedTracks()); clearSelection() },
                        onClear = ::clearSelection,
                    )
                } else {
                    if (body == LibraryBody.Tabs) {
                        LibrarySearchButton(
                            isOpen = searchOpen,
                            onToggle = {
                                if (searchOpen) closeSearch() else {
                                    searchOpen = true
                                    searchTakesFocus = true
                                }
                            },
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.settings_title))
                    }
                    topBarActions()
                }
            },
        )
        // A rescan's progress bar slides in under the top bar and away again when done.
        AnimatedVisibility(
            visible = isRefreshing,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            RefreshProgress { currentState().scanProgress }
        }
        // Switching between "loading", the tabs, errors... fades instead of cutting.
        AnimatedContent(
            targetState = body,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = { fadeIn(tween(MOTION_MEDIUM, delayMillis = 90)) togetherWith fadeOut(tween(90)) },
            label = "libraryBody",
        ) { shownBody ->
            val fill = Modifier.fillMaxSize()
            when (shownBody) {
                LibraryBody.NoFolder -> EmptyFolderState(onChooseFolder, fill, contentPadding)
                LibraryBody.Loading -> LoadingState({ currentState().scanProgress }, fill, contentPadding)
                LibraryBody.Error -> ErrorState(error?.let { stringResource(it.explanation) }.orEmpty(), onRescan, onChooseFolder, fill, contentPadding)
                LibraryBody.NoTracks -> NoTracksState(onRescan, onChooseFolder, fill, contentPadding)
                LibraryBody.Tabs -> LibraryTabs(
                    content = content,
                    isRefreshing = isRefreshing,
                    currentTrackId = currentTrackId,
                    query = query,
                    onQueryChange = ::search,
                    searchOpen = searchOpen,
                    searchTakesFocus = searchTakesFocus,
                    onSearchFocusTaken = { searchTakesFocus = false },
                    pagerState = pagerState,
                    tabsAtBottom = tabsAtBottom,
                    topScrollRequests = topScrollRequests,
                    selectionTab = selectionTab,
                    selectedIds = selection.selectedIds,
                    onToggleSelection = ::toggleSelection,
                    onClearSelection = ::clearSelection,
                    onRescan = onRescan,
                    onTrackClick = onTrackClick,
                    onShufflePlay = onShufflePlay,
                    onShuffleAlbums = onShuffleAlbums,
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    onSongSortChange = onSongSortChange,
                    onAlbumSortChange = onAlbumSortChange,
                    onArtistSortChange = onArtistSortChange,
                    onFavoriteSortChange = onFavoriteSortChange,
                    onFavoriteClick = onFavoriteClick,
                    onShuffleFavorites = onShuffleFavorites,
                    trackActions = trackActions,
                    contentPadding = contentPadding,
                    modifier = fill,
                )
            }
        }
    }
}

/** The mascot of the app's icon in the theme's color, and the name. */
@Composable
private fun AppName(modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_mascot),
            contentDescription = null, // The name is beside it.
            modifier = Modifier.testTag(MASCOT_TAG).height(28.dp).aspectRatio(MASCOT_ASPECT_RATIO),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(stringResource(R.string.app_name))
    }
}

internal const val MASCOT_TAG = "mascot"
/** Width to height of `ic_mascot`. */
private const val MASCOT_ASPECT_RATIO = 1172f / 992f

/** The state without a scan's status and progress: what the tabs list, which stays equal while a scan only moves on. */
private fun LibraryUiState.listed() =
    copy(folderName = null, isLoading = false, isRefreshing = false, scanProgress = null, error = null)

/** The determinate progress of a rescan once its size is known; the only part a scan's progress recomposes. */
@Composable
private fun RefreshProgress(progress: () -> ScanProgress?) {
    val fraction = progress()?.fraction()
    if (fraction != null) {
        val shown by animateFloatAsState(fraction, label = "refreshProgress")
        LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/** Shuffle and Play side by side for an album or artist. */
@Composable
fun PlayButtons(onShufflePlay: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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

private val previewTracks = listOf(
    Track("1", Uri.EMPTY, "First Song", "Sample Artist", "Sample Album", 200_000),
    Track("2", Uri.EMPTY, "A very long song title that should be truncated with an ellipsis", "Some Artist", null, 245_000),
    Track("3", Uri.EMPTY, "Untitled", null, null, 0),
)

private val previewState = MusicLibrary(previewTracks).let { library ->
    LibraryUiState(
        folderName = "Music",
        library = library,
        tracks = previewTracks,
        albums = library.albums,
        artists = library.artists,
    )
}

@Composable
private fun PreviewLibrary(state: LibraryUiState) {
    PbmTheme {
        LibraryScreen({ state }, { "2" }, {}, {}, { _, _ -> }, {}, Modifier.fillMaxSize())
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
