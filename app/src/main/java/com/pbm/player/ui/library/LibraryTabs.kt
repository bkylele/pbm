package com.pbm.player.ui.library

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.rounded.Favorite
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.components.AlphabetIndex
import com.pbm.player.ui.components.FastScrollbar
import com.pbm.player.ui.components.FastScrollTarget
import com.pbm.player.ui.components.rememberFastScrollTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The search field, the tabs and their pages. */
@Composable
internal fun LibraryTabs(
    content: LibraryUiState,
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
    onFavoriteClick: (tracks: List<Track>, index: Int) -> Unit,
    onShuffleFavorites: (List<Track>) -> Unit,
    trackActions: TrackActions,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    Column(modifier) {
        val entries = remember(content.tracks, content.albums, content.artists, content.favorites) {
            LibraryEntries(content.tracks, content.albums, content.artists, content.favorites)
        }
        val searchTerm = query.trim()
        // A restored search (say on return from an album) starts with nothing, not with the whole
        // library: composing that is slow, and the lists' restored positions are among the results.
        val filtered by produceState(entries.takeIf { searchTerm.isEmpty() }, entries, searchTerm) {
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
            val shown = visible ?: return@HorizontalPager
            when (LibraryTab.entries[page]) {
                LibraryTab.Songs -> SongsTab(
                    tracks = shown.tracks,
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
                        onTrackClick(shown.tracks, index)
                    },
                    trackActions = trackActions,
                    onShufflePlay = { focus.clearFocus(); onShufflePlay(shown.tracks) },
                    contentPadding = contentPadding,
                    topScrollRequest = topScrollRequests[LibraryTab.Songs.ordinal],
                    selectionMode = selectionTab == LibraryTab.Songs,
                    selectedIds = selectedIds,
                    onToggleSelection = { onToggleSelection(LibraryTab.Songs, it) },
                )
                LibraryTab.Albums -> AlbumsTab(
                    shown.albums, content.albumSections, content.albumSort, { focus.clearFocus(); onAlbumClick(it) },
                    { focus.clearFocus(); onShuffleAlbums(shown.albums) }, onAlbumSortChange, isRefreshing, onRescan,
                    contentPadding, topScrollRequests[LibraryTab.Albums.ordinal], selectionTab == LibraryTab.Albums, selectedIds,
                    { onToggleSelection(LibraryTab.Albums, it) },
                )
                LibraryTab.Artists -> ArtistsTab(
                    shown.artists, content.artistSections, content.artistSort, { focus.clearFocus(); onArtistClick(it) },
                    onArtistSortChange, isRefreshing, onRescan,
                    contentPadding, topScrollRequests[LibraryTab.Artists.ordinal], selectionTab == LibraryTab.Artists, selectedIds,
                    { onToggleSelection(LibraryTab.Artists, it) },
                )
                LibraryTab.Favorites -> if (content.favorites.isEmpty()) {
                    NoFavorites(isRefreshing, onRescan, Modifier.fillMaxSize(), contentPadding)
                } else SongsTab(
                    tracks = shown.favorites,
                    library = content.library,
                    sections = content.favoriteSections,
                    preview = scrollPreview(content.favoriteSort.key, content.favoriteSongs),
                    reversed = content.favoriteSort.reversed,
                    sortButton = { SortButton(content.favoriteSort, FavoriteSortKey.entries, { sortLabel(it) }, onFavoriteSortChange) },
                    isFavorite = { it.id in content.favoriteSongs },
                    // Every song here has a heart: one to tap, rather than a mark.
                    onUnfavorite = { trackActions.setFavorite(listOf(it), false) },
                    isRefreshing = isRefreshing,
                    currentTrackId = currentTrackId,
                    onRescan = onRescan,
                    onTrackClick = { index ->
                        focus.clearFocus()
                        onFavoriteClick(shown.favorites, index)
                    },
                    trackActions = trackActions,
                    onShufflePlay = { focus.clearFocus(); onShuffleFavorites(shown.favorites) },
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
    trackActions: TrackActions,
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

    IndexedLibraryTab(
        entries = tracks,
        preview = preview,
        alphabetSections = sections,
        reverseAlphabet = reversed,
        onJump = { listState.scrollToItem(it) },
        target = rememberFastScrollTarget(listState),
        isRefreshing = isRefreshing,
        onRefresh = onRescan,
        contentPadding = contentPadding,
        onShuffle = onShufflePlay.takeUnless { selectionMode },
    ) { listPadding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
            item(key = "header", contentType = "header") {
                CountAndSortRow(
                    count = pluralStringResource(R.plurals.library_song_count, tracks.size, tracks.size),
                    modifier = Modifier.padding(start = 16.dp),
                    sortButton = sortButton,
                )
            }
            itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                Column(Modifier.animateItem()) {
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId(),
                        onClick = { if (selectionMode) onToggleSelection(track.id) else onTrackClick(index) },
                        onLongClick = { onToggleSelection(track.id) },
                        onSwipe = { action -> trackActions.onSwipe(track, action) },
                        swipeLeftAction = trackActions.swipeLeft,
                        swipeRightAction = trackActions.swipeRight,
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
    isRefreshing: Boolean,
    onRescan: () -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val gridState = rememberLazyGridState()
    ScrollToTopOnRequest(topScrollRequest) { gridState.animateScrollToItem(0) }
    IndexedLibraryTab(
        entries = albums,
        preview = scrollPreview(sort.key),
        alphabetSections = sections,
        reverseAlphabet = sort.reversed,
        onJump = { gridState.scrollToItem(it) },
        target = rememberFastScrollTarget(gridState),
        isRefreshing = isRefreshing,
        onRefresh = onRescan,
        contentPadding = contentPadding,
        onShuffle = onShuffleAlbums.takeUnless { selectionMode },
        shuffleDescription = stringResource(R.string.library_shuffle_albums),
    ) { listPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = listPadding.calculateBottomPadding()),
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
    isRefreshing: Boolean,
    onRescan: () -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    ScrollToTopOnRequest(topScrollRequest) { listState.animateScrollToItem(0) }
    IndexedLibraryTab(
        entries = artists,
        preview = scrollPreview(sort.key),
        alphabetSections = sections,
        reverseAlphabet = sort.reversed,
        onJump = { listState.scrollToItem(it) },
        target = rememberFastScrollTarget(listState),
        isRefreshing = isRefreshing,
        onRefresh = onRescan,
        contentPadding = contentPadding,
    ) { listPadding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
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

/**
 * What the tabs share: pull to refresh, the shuffle button with room for it below the last row, the
 * fast scrollbar, and beside the list its alphabet rail or, for an order that isn't by text ([preview]
 * then names the scroll position), nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> IndexedLibraryTab(
    entries: List<T>,
    preview: ((T) -> String)?,
    alphabetSections: AlphabetSections<T>,
    reverseAlphabet: Boolean,
    onJump: suspend (Int) -> Unit,
    target: FastScrollTarget,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    contentPadding: PaddingValues,
    /** The shuffle button, shown while there is something to shuffle; null for none. */
    onShuffle: (() -> Unit)? = null,
    shuffleDescription: String = stringResource(R.string.library_shuffle),
    /** The list, with the padding it needs. */
    list: @Composable (PaddingValues) -> Unit,
) {
    val showShuffle = onShuffle != null && entries.isNotEmpty()
    val layoutDirection = LocalLayoutDirection.current
    val listPadding = if (showShuffle) PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        end = contentPadding.calculateEndPadding(layoutDirection),
        top = contentPadding.calculateTopPadding(),
        bottom = contentPadding.calculateBottomPadding() + 64.dp,
    ) else contentPadding
    // Always wrapped, so switching between a text sort and a scrollbar sort keeps the list in place.
    FastScrollbar(
        target = target,
        modifier = Modifier.fillMaxSize(),
        contentPadding = listPadding,
        sectionLabel = { index -> preview?.let { entries.getOrNull((index - 1).coerceAtLeast(0))?.let(it) } },
        showIdleThumb = true,
        enabled = preview != null && entries.isNotEmpty(),
    ) {
        Row(Modifier.fillMaxSize()) {
            PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.weight(1f).fillMaxHeight()) {
                list(listPadding)
                if (entries.isEmpty()) {
                    Text(
                        stringResource(R.string.library_no_results),
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showShuffle) {
                    ShufflePlayButton(
                        onShuffle,
                        shuffleDescription,
                        Modifier.align(Alignment.BottomEnd).padding(contentPadding).padding(end = 12.dp, bottom = 8.dp),
                    )
                }
            }
            if (preview == null) {
                AlphabetIndex(
                    rememberAlphabetStarts(entries, alphabetSections),
                    onJump,
                    Modifier.fillMaxHeight().padding(bottom = contentPadding.calculateBottomPadding()),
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

@Composable
private fun ShufflePlayButton(onShufflePlay: () -> Unit, description: String, modifier: Modifier = Modifier) {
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
