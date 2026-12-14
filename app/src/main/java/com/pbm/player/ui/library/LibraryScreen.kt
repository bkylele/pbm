package com.pbm.player.ui.library

import android.net.Uri
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryMusic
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sectionLabel
import com.pbm.player.ui.components.FastScrollbar
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.rememberFastScrollTarget
import com.pbm.player.ui.theme.PbmTheme
import com.pbm.player.ui.player.PlayerGestureAction
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Library screen: top bar, then either a status (no folder, scanning, error, no songs) or the
 * Songs / Albums / Artists tabs. Stateless.
 *
 * Extension points: top bar actions, [LibraryTab] (new tabs such as Folders or Genres), each
 * tab's header row, and the row composables ([TrackRow], [AlbumCard], [ArtistRow]).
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
    onAlbumClick: (Album) -> Unit = {},
    onArtistClick: (Artist) -> Unit = {},
    onSongSortChange: (SortOrder<SongSortKey>) -> Unit = {},
    onAlbumSortChange: (SortOrder<AlbumSortKey>) -> Unit = {},
    onArtistSortChange: (SortOrder<ArtistSortKey>) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    topBarActions: @Composable RowScope.() -> Unit = {},
    onSettings: () -> Unit = {},
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit = { _, _ -> },
    trackSwipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    trackSwipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    onPlaySelected: (List<Track>) -> Unit = {},
    onQueueSelected: (List<Track>) -> Unit = {},
) {
    var topScrollRequest by remember { mutableIntStateOf(0) }
    var selectionTab by remember { mutableStateOf<LibraryTab?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectedTracks = when (selectionTab) {
        LibraryTab.Songs -> state.tracks.filter { it.id in selectedIds }
        LibraryTab.Albums -> state.albums.filter { it.id in selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
        LibraryTab.Artists -> state.artists.filter { it.id in selectedIds }.flatMap { it.tracks }.distinctBy { it.id }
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
    BackHandler(enabled = selectionActive, onBack = ::clearSelection)
    LaunchedEffect(state.library) { clearSelection() }
    // Side insets (navigation bar or camera cutout in landscape) for everything; the top bar
    // handles the status bar, and the parent passes the bottom inset in contentPadding.
    Column(modifier = modifier
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .observeTopEdgeTap { topScrollRequest++ }) {
        TopAppBar(
            title = {
                if (selectionActive) Text(pluralStringResource(R.plurals.library_selection_count, selectedIds.size, selectedIds.size))
                else Text(state.folderName ?: stringResource(R.string.library_default_title))
            },
            actions = {
                if (selectionActive) {
                    TextButton(onClick = { onQueueSelected(selectedTracks); clearSelection() }) { Text(stringResource(R.string.library_queue_selected)) }
                    TextButton(onClick = {
                        onPlaySelected(selectedTracks)
                        clearSelection()
                    }) { Text(stringResource(R.string.library_play_selected)) }
                    IconButton(onClick = ::clearSelection) { Icon(Icons.Rounded.Close, stringResource(R.string.library_clear_selection)) }
                } else {
                    IconButton(onClick = onChooseFolder) {
                        Icon(Icons.Rounded.FolderOpen, stringResource(R.string.library_action_choose_folder))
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
            visible = state.isRefreshing,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            val progress = state.scanProgress?.fraction()
            if (progress != null) {
                val shown by animateFloatAsState(progress, label = "refreshProgress")
                LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        val body = when {
            state.folderName == null && !state.isLoading -> LibraryBody.NoFolder
            state.isLoading -> LibraryBody.Loading
            state.errorMessage != null -> LibraryBody.Error
            state.tracks.isEmpty() -> LibraryBody.NoTracks
            else -> LibraryBody.Tabs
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
                LibraryBody.Loading -> LoadingState(state.scanProgress, fill, contentPadding)
                LibraryBody.Error ->
                    ErrorState(state.errorMessage.orEmpty(), onRescan, onChooseFolder, fill, contentPadding)
                LibraryBody.NoTracks -> NoTracksState(onChooseFolder, fill, contentPadding)
                LibraryBody.Tabs -> Column(fill) {
                    val pagerState = rememberPagerState { LibraryTab.entries.size }
                    val pagerScope = rememberCoroutineScope()
                    val showAlbumsFromSeparator: () -> Unit = remember(pagerState, pagerScope) {
                        {
                            pagerScope.launch { pagerState.animateScrollToPage(LibraryTab.Albums.ordinal) }
                            Unit
                        }
                    }
                    LaunchedEffect(pagerState.currentPage) {
                        if (selectionTab != null && LibraryTab.entries[pagerState.currentPage] != selectionTab) clearSelection()
                    }
                    LibraryTabRow(pagerState)
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        key = { LibraryTab.entries[it].name },
                    ) { page ->
                        when (LibraryTab.entries[page]) {
                            LibraryTab.Songs -> SongsTab(
                                state = state,
                                currentTrackId = currentTrackId,
                                onRescan = onRescan,
                                onTrackClick = onTrackClick,
                                onTrackSwipe = onTrackSwipe,
                                trackSwipeLeftAction = trackSwipeLeftAction,
                                trackSwipeRightAction = trackSwipeRightAction,
                                onShufflePlay = onShufflePlay,
                                onPlayAll = onPlayAll,
                                onSortChange = onSongSortChange,
                                contentPadding = contentPadding,
                                topScrollRequest = topScrollRequest,
                                onSeparatorSwipe = showAlbumsFromSeparator,
                                selectionMode = selectionTab == LibraryTab.Songs,
                                selectedIds = selectedIds,
                                onToggleSelection = { toggleSelection(LibraryTab.Songs, it) },
                            )
                            LibraryTab.Albums -> AlbumsTab(state, onAlbumClick, onAlbumSortChange, contentPadding, topScrollRequest, selectionTab == LibraryTab.Albums, selectedIds, { toggleSelection(LibraryTab.Albums, it) })
                            LibraryTab.Artists -> ArtistsTab(state, onArtistClick, onArtistSortChange, contentPadding, topScrollRequest, selectionTab == LibraryTab.Artists, selectedIds, { toggleSelection(LibraryTab.Artists, it) })
                        }
                    }
                }
            }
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

/** What the library screen's body shows; switching between them is animated. */
private enum class LibraryBody { NoFolder, Loading, Error, NoTracks, Tabs }

/** The library's tabs, in order. Extension point: a new tab is a new entry plus its page. */
enum class LibraryTab(@param:StringRes val title: Int) {
    Songs(R.string.library_tab_songs),
    Albums(R.string.library_tab_albums),
    Artists(R.string.library_tab_artists),
}

@Composable
private fun LibraryTabRow(pagerState: PagerState) {
    val scope = rememberCoroutineScope()
    PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
        LibraryTab.entries.forEachIndexed { index, tab ->
            Tab(
                selected = pagerState.currentPage == index,
                onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                text = { Text(stringResource(tab.title)) },
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
private fun SongsTab(
    state: LibraryUiState,
    currentTrackId: String?,
    onRescan: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit,
    trackSwipeLeftAction: PlayerGestureAction,
    trackSwipeRightAction: PlayerGestureAction,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    onSortChange: (SortOrder<SongSortKey>) -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    onSeparatorSwipe: () -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(topScrollRequest) { if (topScrollRequest > 0) listState.animateScrollToItem(0) }
    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRescan,
        modifier = Modifier.fillMaxSize(),
    ) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "header", contentType = "header") {
                LibraryHeader(
                    trackCount = state.tracks.size,
                    sortButton = {
                        SortButton(state.songSort, SongSortKey.entries, { sortLabel(it) }, onSortChange)
                    },
                )
            }
            stickyHeader(key = "play_buttons", contentType = "sticky_controls") {
                PlayButtons(
                    onShufflePlay = onShufflePlay,
                    onPlay = onPlayAll,
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface),
                )
            }
            itemsIndexed(state.tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                Column(
                    if (index < state.tracks.lastIndex) Modifier.separatorSwipe(onSeparatorSwipe) else Modifier,
                ) {
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        onClick = { if (selectionMode) onToggleSelection(track.id) else onTrackClick(index) },
                        onLongClick = { onToggleSelection(track.id) },
                        onSwipeLeft = if (selectionMode) null else trackSwipeLeftAction.takeUnless { it == PlayerGestureAction.None }?.let { action -> { onTrackSwipe(track, action) } },
                        onSwipeRight = if (selectionMode) null else trackSwipeRightAction.takeUnless { it == PlayerGestureAction.None }?.let { action -> { onTrackSwipe(track, action) } },
                        selected = track.id in selectedIds,
                        swipeLeftAction = trackSwipeLeftAction,
                        swipeRightAction = trackSwipeRightAction,
                        artwork = state.library.albumOf(track)?.artwork ?: track.artwork,
                        // Re-sorting moves rows to their new places instead of redrawing the list.
                        modifier = Modifier.animateItem(),
                    )
                    if (index < state.tracks.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp)
                    }
                }
            }
        }
        // The first song is item 2 after the count/sort header and sticky play controls.
        FastScrollbar(
            target = rememberFastScrollTarget(listState),
            modifier = Modifier.matchParentSize(),
            contentPadding = contentPadding,
            sectionLabel = { index ->
                state.tracks.getOrNull(index - 2)?.let {
                    sectionLabel(it, state.songSort.key, state.library.artistNames, state.library.titleSortPrefixes)
                }
            },
        )
    }
    }
}

@Composable
private fun AlbumsTab(
    state: LibraryUiState,
    onAlbumClick: (Album) -> Unit,
    onSortChange: (SortOrder<AlbumSortKey>) -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(topScrollRequest) { if (topScrollRequest > 0) gridState.animateScrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            item(key = "header", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
                CountAndSortRow(
                    count = pluralStringResource(R.plurals.library_album_count, state.albums.size, state.albums.size),
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    SortButton(state.albumSort, AlbumSortKey.entries, { sortLabel(it) }, onSortChange)
                }
            }
            items(state.albums, key = { it.id }, contentType = { "album" }) { album ->
                AlbumCard(
                    album = album,
                    selected = album.id in selectedIds,
                    onLongClick = { onToggleSelection(album.id) },
                    onClick = { if (selectionMode) onToggleSelection(album.id) else onAlbumClick(album) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        FastScrollbar(
            target = rememberFastScrollTarget(gridState),
            modifier = Modifier.matchParentSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            sectionLabel = { index ->
                state.albums.getOrNull(index - 1)?.let {
                    sectionLabel(it, state.albumSort.key, state.library.artistNames, state.library.titleSortPrefixes)
                }
            },
        )
    }
}

@Composable
private fun ArtistsTab(
    state: LibraryUiState,
    onArtistClick: (Artist) -> Unit,
    onSortChange: (SortOrder<ArtistSortKey>) -> Unit,
    contentPadding: PaddingValues,
    topScrollRequest: Int,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(topScrollRequest) { if (topScrollRequest > 0) listState.animateScrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "header", contentType = "header") {
                CountAndSortRow(
                    count = pluralStringResource(R.plurals.library_artist_count, state.artists.size, state.artists.size),
                    modifier = Modifier.padding(start = 16.dp),
                ) {
                    SortButton(state.artistSort, ArtistSortKey.entries, { sortLabel(it) }, onSortChange)
                }
            }
            items(state.artists, key = { it.id }, contentType = { "artist" }) { artist ->
                ArtistRow(
                    artist = artist,
                    selected = artist.id in selectedIds,
                    onLongClick = { onToggleSelection(artist.id) },
                    onClick = { if (selectionMode) onToggleSelection(artist.id) else onArtistClick(artist) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        FastScrollbar(
            target = rememberFastScrollTarget(listState),
            modifier = Modifier.matchParentSize(),
            contentPadding = contentPadding,
            sectionLabel = { index ->
                state.artists.getOrNull(index - 1)?.let { sectionLabel(it, state.artistSort.key, state.library.artistNames) }
            },
        )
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

/** Lets a horizontal swipe beginning beside a divider change tabs without expanding every row. */
private fun Modifier.separatorSwipe(onSwipe: () -> Unit): Modifier = pointerInput(onSwipe) {
    val zone = 16.dp.toPx()
    val dividerStart = 72.dp.toPx()
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
            if (down.position.y < size.height - zone || down.position.x < dividerStart) continue

            val pointerId = down.id
            var previous = down.position
            var distanceX = 0f
            var distanceY = 0f
            var horizontal = false
            while (true) {
                val next = awaitPointerEvent(PointerEventPass.Initial)
                val change = next.changes.firstOrNull { it.id == pointerId } ?: break
                if (!change.pressed) {
                    if (horizontal) onSwipe()
                    break
                }
                val delta = change.position - previous
                previous = change.position
                distanceX += delta.x
                distanceY += delta.y
                if (!horizontal) {
                    if (abs(distanceX) > viewConfiguration.touchSlop && abs(distanceX) > abs(distanceY)) {
                        horizontal = true
                    } else if (abs(distanceY) > viewConfiguration.touchSlop) {
                        break // Leave vertical movement to the song list.
                    }
                }
                if (horizontal) change.consume()
            }
        }
    }
}

/** Shuffle and Play side by side, for the library, an album or an artist. */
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
