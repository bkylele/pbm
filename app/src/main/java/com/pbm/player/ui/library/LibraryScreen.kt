package com.pbm.player.ui.library

import android.net.Uri
import androidx.annotation.StringRes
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.ui.components.AlphabetIndex
import com.pbm.player.ui.components.FastScrollbar
import com.pbm.player.ui.components.FastScrollTarget
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.rememberFastScrollTarget
import com.pbm.player.ui.theme.PbmTheme
import com.pbm.player.ui.player.PlayerGestureAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit = { _, _ -> },
    trackSwipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    trackSwipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    onPlaySelected: (List<Track>) -> Unit = {},
    onQueueSelected: (List<Track>) -> Unit = {},
    onFavoriteSortChange: (SortOrder<FavoriteSortKey>) -> Unit = {},
    /** Hearts the songs, or takes their hearts off. */
    onSetFavorite: (List<Track>, Boolean) -> Unit = { _, _ -> },
    /** Plays the Favorites tab's songs from one of them, and shuffled. */
    onFavoriteClick: (tracks: List<Track>, index: Int) -> Unit = onTrackClick,
    onShuffleFavorites: (List<Track>) -> Unit = onShufflePlay,
) {
    val currentState by rememberUpdatedState(state)
    // The parts of the state that each part of the screen shows, so each recomposes only when
    // its part changes.
    val body by remember { derivedStateOf { currentState().body() } }
    val isRefreshing by remember { derivedStateOf { currentState().isRefreshing } }
    val errorMessage by remember { derivedStateOf { currentState().errorMessage.orEmpty() } }
    val content by remember { derivedStateOf { LibraryContent(currentState()) } }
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
    var selectedIds by rememberSaveable(stateSaver = SelectedIdsSaver) { mutableStateOf(emptySet<String>()) }
    // Looked up when an action needs them, rather than on every recomposition.
    fun selectedTracks(): List<Track> = when (selectionTab) {
        LibraryTab.Songs -> content.tracks.filter { it.id in selectedIds }
        LibraryTab.Albums -> content.albums.filter { it.id in selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
        LibraryTab.Artists -> content.artists.filter { it.id in selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
        LibraryTab.Favorites -> content.favorites.filter { it.id in selectedIds }
        null -> emptyList()
    }
    val selectionActive = selectedIds.isNotEmpty()
    fun clearSelection() {
        selectedIds = emptySet()
        selectionTab = null
    }
    fun toggleSelection(tab: LibraryTab, id: String) {
        val current = if (selectionTab == tab) selectedIds else emptySet()
        val updated = if (id in current) current - id else current + id
        selectionTab = tab.takeIf { updated.isNotEmpty() }
        selectedIds = updated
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
    BackHandler(enabled = selectionActive, onBack = ::clearSelection)
    // After a rescan, drops what the library no longer has. Runs for the first library too, but
    // then (a restored selection) finds nothing to drop; nothing is dropped while still loading.
    LaunchedEffect(Unit) {
        snapshotFlow {
            currentState().takeUnless { it.isLoading }?.let { it.library to if (selectionTab == LibraryTab.Favorites) it.favorites else null }
        }.filterNotNull().distinctUntilChanged().collect { (library, favorites) ->
            if (selectedIds.isEmpty()) return@collect
            val inLibrary: (String) -> Boolean = when (selectionTab) {
                LibraryTab.Songs -> library.tracks.mapTo(HashSet()) { it.id }::contains
                LibraryTab.Albums -> { id -> library.album(id) != null }
                LibraryTab.Artists -> { id -> library.artist(id) != null }
                LibraryTab.Favorites -> favorites.orEmpty().mapTo(HashSet()) { it.id }::contains
                null -> { _ -> false }
            }
            val kept = selectedIds.filterTo(LinkedHashSet(), inLibrary)
            if (kept.size != selectedIds.size) {
                selectedIds = kept
                if (kept.isEmpty()) selectionTab = null
            }
        }
    }
    // Side insets (navigation bar or camera cutout in landscape) for everything; the top bar
    // handles the status bar, while the parent keeps the bottom stack outside this viewport.
    Column(modifier = modifier
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        TopAppBar(
            title = {
                if (selectionActive) LibrarySelectionTitle(selectedIds.size)
                else Text(
                    stringResource(R.string.app_name),
                    modifier = Modifier.clickable(onClickLabel = stringResource(R.string.library_scroll_to_top)) {
                        requestTopScroll(LibraryTab.entries[pagerState.currentPage])
                    },
                )
            },
            actions = {
                if (selectionActive) {
                    val allFavorites = remember(content, selectionTab, selectedIds) { content.favoriteSongs.containsAll(selectedTracks()) }
                    LibrarySelectionActions(
                        allFavorites = allFavorites,
                        onFavorite = { onSetFavorite(selectedTracks(), !allFavorites); clearSelection() },
                        onQueue = { onQueueSelected(selectedTracks()); clearSelection() },
                        onPlay = { onPlaySelected(selectedTracks()); clearSelection() },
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
                LibraryBody.Error -> ErrorState(errorMessage, onRescan, onChooseFolder, fill, contentPadding)
                LibraryBody.NoTracks -> NoTracksState(onChooseFolder, fill, contentPadding)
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
                    selectedIds = selectedIds,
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
                    onSetFavorite = onSetFavorite,
                    onFavoriteClick = onFavoriteClick,
                    onShuffleFavorites = onShuffleFavorites,
                    onTrackSwipe = onTrackSwipe,
                    trackSwipeLeftAction = trackSwipeLeftAction,
                    trackSwipeRightAction = trackSwipeRightAction,
                    contentPadding = contentPadding,
                    modifier = fill,
                )
            }
        }
    }
}

/** What the tabs list: everything in [LibraryUiState] but the scan's status and progress. */
private data class LibraryContent(
    val library: MusicLibrary,
    val tracks: List<Track>,
    val albums: List<Album>,
    val artists: List<Artist>,
    val songSort: SortOrder<SongSortKey>,
    val albumSort: SortOrder<AlbumSortKey>,
    val artistSort: SortOrder<ArtistSortKey>,
    val songSections: AlphabetSections<Track>,
    val albumSections: AlphabetSections<Album>,
    val artistSections: AlphabetSections<Artist>,
    val favorites: List<Track>,
    val favoriteSongs: FavoriteSongs,
    val favoriteSort: SortOrder<FavoriteSortKey>,
    val favoriteSections: AlphabetSections<Track>,
) {
    constructor(state: LibraryUiState) : this(
        state.library, state.tracks, state.albums, state.artists, state.songSort, state.albumSort, state.artistSort,
        state.songSections, state.albumSections, state.artistSections,
        state.favorites, state.favoriteSongs, state.favoriteSort, state.favoriteSections,
    )
}

private fun LibraryUiState.body() = when {
    folderName == null && !isLoading -> LibraryBody.NoFolder
    isLoading -> LibraryBody.Loading
    errorMessage != null -> LibraryBody.Error
    tracks.isEmpty() -> LibraryBody.NoTracks
    else -> LibraryBody.Tabs
}

/** The search field, the tabs and their pages. */
@Composable
private fun LibraryTabs(
    content: LibraryContent,
    isRefreshing: Boolean,
    currentTrackId: () -> String?,
    query: String,
    onQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    searchTakesFocus: Boolean,
    onSearchFocusTaken: () -> Unit,
    pagerState: PagerState,
    tabsAtBottom: Boolean,
    topScrollRequests: List<Int>,
    selectionTab: LibraryTab?,
    selectedIds: Set<String>,
    onToggleSelection: (LibraryTab, String) -> Unit,
    onClearSelection: () -> Unit,
    onRescan: () -> Unit,
    onTrackClick: (tracks: List<Track>, index: Int) -> Unit,
    onShufflePlay: (List<Track>) -> Unit,
    onShuffleAlbums: (List<Album>) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onSongSortChange: (SortOrder<SongSortKey>) -> Unit,
    onAlbumSortChange: (SortOrder<AlbumSortKey>) -> Unit,
    onArtistSortChange: (SortOrder<ArtistSortKey>) -> Unit,
    onFavoriteSortChange: (SortOrder<FavoriteSortKey>) -> Unit,
    onSetFavorite: (List<Track>, Boolean) -> Unit,
    onFavoriteClick: (tracks: List<Track>, index: Int) -> Unit,
    onShuffleFavorites: (List<Track>) -> Unit,
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit,
    trackSwipeLeftAction: PlayerGestureAction,
    trackSwipeRightAction: PlayerGestureAction,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    Column(modifier) {
        val entries = remember(content.tracks, content.albums, content.artists, content.favorites) {
            LibraryEntries(content.tracks, content.albums, content.artists, content.favorites)
        }
        val searchTerm = query.trim()
        val filtered by produceState(entries, entries, searchTerm) {
            value = if (searchTerm.isEmpty()) entries else withContext(Dispatchers.Default) {
                entries.search(searchTerm)
            }
        }
        val visible = if (searchTerm.isEmpty()) entries else filtered
        LaunchedEffect(pagerState.currentPage) {
            if (selectionTab != null && LibraryTab.entries[pagerState.currentPage] != selectionTab) onClearSelection()
        }
        AnimatedVisibility(
            visible = searchOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            LibrarySearchField(
                query = query,
                onQueryChange = onQueryChange,
                takeFocus = searchTakesFocus,
                onFocusTaken = onSearchFocusTaken,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (!tabsAtBottom) LibraryTabRow(pagerState)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            key = { LibraryTab.entries[it].name },
        ) { page ->
            when (LibraryTab.entries[page]) {
                LibraryTab.Songs -> SongsTab(
                    tracks = visible.tracks,
                    library = content.library,
                    sections = content.songSections,
                    preview = scrollPreview(content.songSort.key),
                    reversed = content.songSort.reversed,
                    sortButton = { SortButton(content.songSort, SongSortKey.entries, { sortLabel(it) }, onSongSortChange) },
                    isFavorite = { it.id in content.favoriteSongs },
                    isRefreshing = isRefreshing,
                    currentTrackId = currentTrackId,
                    onRescan = onRescan,
                    onTrackClick = { index ->
                        focus.clearFocus()
                        onTrackClick(visible.tracks, index)
                    },
                    onTrackSwipe = onTrackSwipe,
                    trackSwipeLeftAction = trackSwipeLeftAction,
                    trackSwipeRightAction = trackSwipeRightAction,
                    onShufflePlay = { focus.clearFocus(); onShufflePlay(visible.tracks) },
                    contentPadding = contentPadding,
                    topScrollRequest = topScrollRequests[LibraryTab.Songs.ordinal],
                    selectionMode = selectionTab == LibraryTab.Songs,
                    selectedIds = selectedIds,
                    onToggleSelection = { onToggleSelection(LibraryTab.Songs, it) },
                )
                LibraryTab.Albums -> AlbumsTab(
                    visible.albums, content.albumSections, content.albumSort, { focus.clearFocus(); onAlbumClick(it) },
                    { focus.clearFocus(); onShuffleAlbums(visible.albums) }, onAlbumSortChange,
                    contentPadding, topScrollRequests[LibraryTab.Albums.ordinal], selectionTab == LibraryTab.Albums, selectedIds,
                    { onToggleSelection(LibraryTab.Albums, it) },
                )
                LibraryTab.Artists -> ArtistsTab(
                    visible.artists, content.artistSections, content.artistSort, { focus.clearFocus(); onArtistClick(it) }, onArtistSortChange,
                    contentPadding, topScrollRequests[LibraryTab.Artists.ordinal], selectionTab == LibraryTab.Artists, selectedIds,
                    { onToggleSelection(LibraryTab.Artists, it) },
                )
                LibraryTab.Favorites -> if (content.favorites.isEmpty()) NoFavorites(Modifier.fillMaxSize(), contentPadding) else SongsTab(
                    tracks = visible.favorites,
                    library = content.library,
                    sections = content.favoriteSections,
                    preview = scrollPreview(content.favoriteSort.key, content.favoriteSongs),
                    reversed = content.favoriteSort.reversed,
                    sortButton = { SortButton(content.favoriteSort, FavoriteSortKey.entries, { sortLabel(it) }, onFavoriteSortChange) },
                    isFavorite = { it.id in content.favoriteSongs },
                    // Every song here has a heart: one to tap, rather than a mark.
                    onUnfavorite = { onSetFavorite(listOf(it), false) },
                    isRefreshing = isRefreshing,
                    currentTrackId = currentTrackId,
                    onRescan = onRescan,
                    onTrackClick = { index ->
                        focus.clearFocus()
                        onFavoriteClick(visible.favorites, index)
                    },
                    onTrackSwipe = onTrackSwipe,
                    trackSwipeLeftAction = trackSwipeLeftAction,
                    trackSwipeRightAction = trackSwipeRightAction,
                    onShufflePlay = { focus.clearFocus(); onShuffleFavorites(visible.favorites) },
                    contentPadding = contentPadding,
                    topScrollRequest = topScrollRequests[LibraryTab.Favorites.ordinal],
                    selectionMode = selectionTab == LibraryTab.Favorites,
                    selectedIds = selectedIds,
                    onToggleSelection = { onToggleSelection(LibraryTab.Favorites, it) },
                )
            }
        }
    }
}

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
private fun NoFavorites(modifier: Modifier, contentPadding: PaddingValues) {
    CenteredMessage(modifier, contentPadding) {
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

/** What the library screen's body shows; switching between them is animated. */
private enum class LibraryBody { NoFolder, Loading, Error, NoTracks, Tabs }

/** The library's tabs, in order. Extension point: a new tab is a new entry plus its page. */
enum class LibraryTab(@param:StringRes val title: Int, val icon: ImageVector) {
    Songs(R.string.library_tab_songs, Icons.Rounded.MusicNote),
    Albums(R.string.library_tab_albums, Icons.Rounded.Album),
    Artists(R.string.library_tab_artists, Icons.Rounded.Person),
    Favorites(R.string.library_tab_favorites, Icons.Rounded.Favorite),
}

@Composable
fun LibraryTabRow(pagerState: PagerState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    PrimaryTabRow(selectedTabIndex = pagerState.currentPage, modifier = modifier) {
        LibraryTab.entries.forEachIndexed { index, tab ->
            Tab(
                selected = pagerState.currentPage == index,
                onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                icon = { Icon(tab.icon, contentDescription = stringResource(tab.title)) },
            )
        }
    }
}

/** The Songs tab, and the Favorites tab: the same list, of fewer songs. */
@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
private fun SongsTab(
    tracks: List<Track>,
    library: MusicLibrary,
    /** The alphabet rail of all the tab's songs, in their order. */
    sections: AlphabetSections<Track>,
    /** What the fast scroller shows for a song, for an order that isn't by text. */
    preview: ((Track) -> String)?,
    /** Whether the order, and so the alphabet, goes backwards. */
    reversed: Boolean,
    sortButton: @Composable () -> Unit,
    isRefreshing: Boolean,
    /** Read by each row, so a song change recomposes only the rows, not the tab. */
    currentTrackId: () -> String?,
    onRescan: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit,
    trackSwipeLeftAction: PlayerGestureAction,
    trackSwipeRightAction: PlayerGestureAction,
    onShufflePlay: () -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
    /** Which rows have a heart mark. */
    isFavorite: (Track) -> Boolean = { false },
    /** Makes the hearts buttons that take them off. */
    onUnfavorite: ((Track) -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    ScrollToTopOnRequest(topScrollRequest) { listState.animateScrollToItem(0) }
    val layoutDirection = LocalLayoutDirection.current
    val showShuffle = tracks.isNotEmpty() && !selectionMode
    val listPadding = if (showShuffle) PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        end = contentPadding.calculateEndPadding(layoutDirection),
        top = contentPadding.calculateTopPadding(),
        bottom = contentPadding.calculateBottomPadding() + 64.dp,
    ) else contentPadding

    IndexedLibraryTab(
        entries = tracks,
        preview = preview,
        alphabetSections = sections,
        reverseAlphabet = reversed,
        onJump = { listState.scrollToItem(it) },
        target = rememberFastScrollTarget(listState),
        scrollbarPadding = listPadding,
        alphabetBottomPadding = contentPadding.calculateBottomPadding(),
    ) {
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRescan, modifier = Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
                item(key = "header", contentType = "header") {
                    LibraryHeader(trackCount = tracks.size, sortButton = sortButton)
                }
                itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                    Column(Modifier.animateItem()) {
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId(),
                            onClick = { if (selectionMode) onToggleSelection(track.id) else onTrackClick(index) },
                            onLongClick = { onToggleSelection(track.id) },
                            onSwipe = { action -> onTrackSwipe(track, action) },
                            swipeLeftAction = trackSwipeLeftAction,
                            swipeRightAction = trackSwipeRightAction,
                            selected = track.id in selectedIds,
                            selectionMode = selectionMode,
                            artwork = library.albumOf(track)?.artwork ?: track.artwork,
                            isFavorite = isFavorite(track),
                            onFavoriteClick = onUnfavorite?.takeIf { !selectionMode }?.let { remove -> { remove(track) } },
                        )
                        if (index < tracks.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp)
                        }
                    }
                }
            }
            if (showShuffle) {
                ShufflePlayButton(
                    onShufflePlay,
                    Modifier.align(Alignment.BottomEnd).padding(contentPadding).padding(end = 12.dp, bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AlbumsTab(
    albums: List<Album>,
    /** The alphabet rail of the whole library's albums, in [sort] order. */
    sections: AlphabetSections<Album>,
    sort: SortOrder<AlbumSortKey>,
    onAlbumClick: (Album) -> Unit,
    onShuffleAlbums: () -> Unit,
    onSortChange: (SortOrder<AlbumSortKey>) -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val gridState = rememberLazyGridState()
    ScrollToTopOnRequest(topScrollRequest) { gridState.animateScrollToItem(0) }
    val sortKey = sort.key
    val showShuffle = albums.isNotEmpty() && !selectionMode
    // Like the Songs tab: room below the last row for the shuffle button.
    val bottomPadding = contentPadding.calculateBottomPadding() + if (showShuffle) 64.dp else 0.dp
    IndexedLibraryTab(
        entries = albums,
        preview = scrollPreview(sortKey),
        alphabetSections = sections,
        reverseAlphabet = sort.reversed,
        onJump = { gridState.scrollToItem(it) },
        target = rememberFastScrollTarget(gridState),
        scrollbarPadding = PaddingValues(bottom = bottomPadding),
        alphabetBottomPadding = contentPadding.calculateBottomPadding(),
    ) {
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 8.dp,
                    end = 8.dp,
                    bottom = bottomPadding,
                ),
            ) {
                item(key = "header", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
                    CountAndSortRow(
                        count = pluralStringResource(R.plurals.library_album_count, albums.size, albums.size),
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        SortButton(sort, AlbumSortKey.entries, { sortLabel(it) }, onSortChange)
                    }
                }
                items(albums, key = { it.id }, contentType = { "album" }) { album ->
                    AlbumCard(
                        album = album,
                        selected = album.id in selectedIds,
                        onLongClick = { onToggleSelection(album.id) },
                        onClick = { if (selectionMode) onToggleSelection(album.id) else onAlbumClick(album) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (showShuffle) {
                ShufflePlayButton(
                    onShuffleAlbums,
                    Modifier.align(Alignment.BottomEnd).padding(contentPadding).padding(end = 12.dp, bottom = 8.dp),
                    description = stringResource(R.string.library_shuffle_albums),
                )
            }
        }
    }
}

@Composable
private fun ArtistsTab(
    artists: List<Artist>,
    /** The alphabet rail of the whole library's artists, in [sort] order. */
    sections: AlphabetSections<Artist>,
    sort: SortOrder<ArtistSortKey>,
    onArtistClick: (Artist) -> Unit,
    onSortChange: (SortOrder<ArtistSortKey>) -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    ScrollToTopOnRequest(topScrollRequest) { listState.animateScrollToItem(0) }
    val sortKey = sort.key
    IndexedLibraryTab(
        entries = artists,
        preview = scrollPreview(sortKey),
        alphabetSections = sections,
        reverseAlphabet = sort.reversed,
        onJump = { listState.scrollToItem(it) },
        target = rememberFastScrollTarget(listState),
        scrollbarPadding = contentPadding,
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "header", contentType = "header") {
                CountAndSortRow(
                    count = pluralStringResource(R.plurals.library_artist_count, artists.size, artists.size),
                    modifier = Modifier.padding(start = 16.dp),
                ) {
                    SortButton(sort, ArtistSortKey.entries, { sortLabel(it) }, onSortChange)
                }
            }
            items(artists, key = { it.id }, contentType = { "artist" }) { artist ->
                ArtistRow(
                    artist = artist,
                    selected = artist.id in selectedIds,
                    onLongClick = { onToggleSelection(artist.id) },
                    onClick = { if (selectionMode) onToggleSelection(artist.id) else onArtistClick(artist) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/**
 * Runs [scrollToTop] for each new [request]. The pager disposes the tabs it doesn't show and
 * restores them (with their scroll position) on return; the last request handled is saved with
 * the tab, so coming back doesn't replay an old request, while one made meanwhile (a search)
 * still applies.
 */
@Composable
private fun ScrollToTopOnRequest(request: Int, scrollToTop: suspend () -> Unit) {
    var handled by rememberSaveable { mutableIntStateOf(request) }
    val currentScrollToTop by rememberUpdatedState(scrollToTop)
    LaunchedEffect(request) {
        if (request > handled) {
            handled = request
            currentScrollToTop()
        }
    }
}

/**
 * Where the letters of [entries] start: [sections] when they are the rail of [entries] (worked
 * out with the sorted list, off the main thread); for search results, worked out in the
 * background, with the rail shown last staying up meanwhile.
 */
@Composable
private fun <T> rememberAlphabetStarts(entries: List<T>, sections: AlphabetSections<T>): Map<String, Int> {
    val ready = entries === sections.items
    val latest by produceState(if (ready) sections.starts else emptyMap(), entries, sections) {
        value = if (ready) sections.starts else withContext(Dispatchers.Default) { sections.of(entries).starts }
    }
    return if (ready) sections.starts else latest
}

@Composable
private fun <T> IndexedLibraryTab(
    entries: List<T>,
    preview: ((T) -> String)?,
    alphabetSections: AlphabetSections<T>,
    reverseAlphabet: Boolean,
    onJump: suspend (Int) -> Unit,
    target: FastScrollTarget,
    scrollbarPadding: PaddingValues,
    alphabetBottomPadding: Dp = scrollbarPadding.calculateBottomPadding(),
    content: @Composable () -> Unit,
) {
    // Always wrapped, so switching between a text sort and a scrollbar sort keeps the list in place.
    FastScrollbar(
        target = target,
        modifier = Modifier.fillMaxSize(),
        contentPadding = scrollbarPadding,
        sectionLabel = { index -> preview?.let { entries.getOrNull((index - 1).coerceAtLeast(0))?.let(it) } },
        showIdleThumb = true,
        enabled = preview != null && entries.isNotEmpty(),
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                content()
                if (entries.isEmpty()) {
                    Text(
                        stringResource(R.string.library_no_results),
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (preview == null) {
                AlphabetIndex(
                    rememberAlphabetStarts(entries, alphabetSections),
                    onJump,
                    Modifier.fillMaxHeight().padding(bottom = alphabetBottomPadding),
                    reversed = reverseAlphabet,
                )
            }
        }
    }
}

/** A count ("120 albums") on the left and a sort button on the right; the first row of each tab. */
@Composable
fun CountAndSortRow(
    count: String,
    modifier: Modifier = Modifier,
    sortButton: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            count,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        sortButton()
    }
}

/** The Songs tab's scrolling header: song count and sort button. */
@Composable
fun LibraryHeader(
    trackCount: Int,
    modifier: Modifier = Modifier,
    sortButton: @Composable () -> Unit = {},
) {
    CountAndSortRow(
        count = pluralStringResource(R.plurals.library_song_count, trackCount, trackCount),
        modifier = modifier.padding(start = 16.dp),
        sortButton = sortButton,
    )
}

@Composable
private fun ShufflePlayButton(
    onShufflePlay: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = stringResource(R.string.library_shuffle),
) {
    IconButton(
        onClick = onShufflePlay,
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Icon(
            Icons.Rounded.Shuffle,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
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
