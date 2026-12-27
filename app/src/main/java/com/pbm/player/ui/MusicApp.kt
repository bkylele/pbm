package com.pbm.player.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.Track
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.sound.systemEffectsPanel
import com.pbm.player.ui.components.EmphasizedAccelerate
import com.pbm.player.ui.components.EmphasizedDecelerate
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.diagnostics.CrashReportDialog
import com.pbm.player.ui.diagnostics.CrashReportsMenu
import com.pbm.player.ui.diagnostics.CrashReportsViewModel
import com.pbm.player.ui.diagnostics.RefreshCrashReportsOnStart
import com.pbm.player.ui.library.AlbumScreen
import com.pbm.player.ui.library.ArtistScreen
import com.pbm.player.ui.library.LibraryScreen
import com.pbm.player.ui.library.LibraryTab
import com.pbm.player.ui.library.LibraryTabRow
import com.pbm.player.ui.library.LibraryUiState
import com.pbm.player.ui.library.LibraryViewModel
import com.pbm.player.ui.library.albumTitle
import com.pbm.player.ui.player.MINI_PLAYER_HEIGHT
import com.pbm.player.ui.player.MiniPlayer
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.PlayerButtons
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.QueueSheet
import com.pbm.player.ui.player.isSplitPlayerWindow
import com.pbm.player.ui.player.message
import com.pbm.player.ui.player.performPlayerGesture
import com.pbm.player.ui.player.rememberDisplayFeatures
import com.pbm.player.ui.player.rememberLyrics
import com.pbm.player.ui.player.rememberPlayerSplitState
import com.pbm.player.ui.player.tabletopFoldBounds
import com.pbm.player.ui.settings.AppearanceSettingsScreen
import com.pbm.player.ui.settings.Backup
import com.pbm.player.ui.settings.BackupViewModel
import com.pbm.player.ui.settings.EqualizerScreen
import com.pbm.player.ui.settings.GeneralSettingsScreen
import com.pbm.player.ui.settings.GestureSettingsScreen
import com.pbm.player.ui.settings.PlaybackSettingsScreen
import com.pbm.player.ui.settings.PlayerStyleSettingsScreen
import com.pbm.player.ui.settings.SettingsPreferences
import com.pbm.player.ui.settings.SettingsScreen
import com.pbm.player.ui.settings.SettingsState
import com.pbm.player.ui.settings.SoundSettingsScreen
import com.pbm.player.ui.settings.previewCovers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Navigation destinations. Extension point: new screens (settings, genres, ...) get a route here. */
object Routes {
    const val LIBRARY = "library"
    const val NOW_PLAYING = "now_playing"
    const val ALBUM = "album/{$ARG_ID}"
    const val ARTIST = "artist/{$ARG_ID}"
    const val SETTINGS = "settings"
    const val GENERAL_SETTINGS = "$SETTINGS/general"
    const val PLAYBACK_SETTINGS = "$SETTINGS/playback"
    const val SOUND_SETTINGS = "$SETTINGS/sound"
    const val EQUALIZER = "$SOUND_SETTINGS/equalizer"
    const val APPEARANCE_SETTINGS = "$SETTINGS/appearance"
    const val PLAYER_STYLE_SETTINGS = "$APPEARANCE_SETTINGS/player"
    const val GESTURE_SETTINGS = "$SETTINGS/gestures"

    /** Route of the album with [Album.id] [id]. Ids can hold any character, so they are encoded. */
    fun album(id: String) = "album/${Uri.encode(id)}"

    /** Route of the artist with [Artist.id] [id]. */
    fun artist(id: String) = "artist/${Uri.encode(id)}"
}

private const val ARG_ID = "id"

/** The route that leads to this page, with its id in place; see [Routes]. */
private val NavBackStackEntry.filledRoute: String?
    get() = destination.route?.replace("{$ARG_ID}", Uri.encode(arguments?.getString(ARG_ID)).orEmpty())

/**
 * Root of the UI: wires view models to the stateless screens, hosts navigation and shows the
 * mini player above the library and its detail pages.
 *
 * The library state changes once per file read during a scan, and the player state with every
 * song; both are read through states inside the destinations (or derived), never by the app shell
 * itself. So neither recomposes this function, and the navigation graph's builder captures only
 * states and remembered callbacks: it stays the same instance, and the graph is built once.
 */
@Composable
fun MusicApp(
    libraryViewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    playerViewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory),
    crashReportsViewModel: CrashReportsViewModel = viewModel(factory = CrashReportsViewModel.Factory),
    backupViewModel: BackupViewModel = viewModel(factory = BackupViewModel.Factory),
    navController: NavHostController = rememberNavController(),
    /** What swipes and taps on the player do. Extension point: a settings screen supplies these. */
    playerGestures: PlayerGestures? = null,
    /** Optional player buttons (hidden by default; the gestures do their jobs). */
    playerButtons: PlayerButtons? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settingsPreferences = remember(context) { SettingsPreferences(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val queuedNextMessage = stringResource(R.string.queue_added_next)
    val queuedEndMessage = stringResource(R.string.queue_added_end)
    val queuedAlbumMessage = stringResource(R.string.queue_album_added)
    val queuedArtistMessage = stringResource(R.string.queue_artist_added)
    val queuedSelectionMessage = stringResource(R.string.queue_selection_added)
    val songsContextName = stringResource(R.string.library_tab_songs)
    val albumsContextName = stringResource(R.string.library_tab_albums)
    val favoritesContextName = stringResource(R.string.library_tab_favorites)
    val undoLabel = stringResource(R.string.favorite_undo)
    val selectionContextName = stringResource(R.string.library_selection_context)
    var settings by remember { mutableStateOf(settingsPreferences.read()) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    val libraryState = libraryViewModel.state.collectAsStateWithLifecycle()
    // What the app shell and the album and artist pages need from the library state; they change
    // when the songs do, not with each step of a scan.
    val libraryHasSongs by remember { derivedStateOf { libraryState.value.hasSongs() } }
    val musicLibrary by remember { derivedStateOf { libraryState.value.library } }
    val favoriteSongs by remember { derivedStateOf { libraryState.value.favoriteSongs } }
    val libraryLoading by remember { derivedStateOf { libraryState.value.run { isLoading || library.tracks.isEmpty() } } }
    val activeGestures by remember(playerGestures) { derivedStateOf { playerGestures ?: settings.gestures } }
    val activeButtons by remember(playerButtons) { derivedStateOf { playerButtons ?: settings.appearance.toPlayerButtons() } }
    val updateSettings: (SettingsState) -> Unit = { value ->
        settings = value
        settingsPreferences.write(value)
    }
    // Read the player state only where it is shown, and derive the rest, so the library doesn't
    // recompose on every player change.
    val playerState = playerViewModel.state.collectAsStateWithLifecycle()
    // Changes twice a second while playing: read only inside the lambdas handed to the screens
    // (the seek bar and progress line read them while drawing), never while composing here.
    val playerPosition = playerViewModel.position.collectAsStateWithLifecycle()
    val hasTrack by remember { derivedStateOf { playerState.value.hasTrack } }
    val hasPlayback by remember { derivedStateOf { playerState.value.hasPlayback } }
    val currentTrackId by remember { derivedStateOf { playerState.value.currentTrackId } }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val configuration = LocalConfiguration.current
    val displayFeatures = rememberDisplayFeatures()
    val tabletopFold = if (route == Routes.NOW_PLAYING) tabletopFoldBounds(configuration.orientation, displayFeatures) else null
    // Unfolded (or a large portrait window): the player and the queue side by side. Not tied to the
    // route, so the layout doesn't change while the player is sliding away.
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    val splitPlayer = tabletopFold == null &&
        isSplitPlayerWindow(window.width.value.toInt(), window.height.value.toInt(), displayFeatures)
    // Kept here (and across rotation and folding) so the divider stays where the user left it.
    val playerSplit = rememberPlayerSplitState()
    LaunchedEffect(route) {
        // Null for a moment when the app starts or the phone is turned.
        if (route != null && route != Routes.NOW_PLAYING) queueOpen = false
    }
    val inSettings = route == Routes.SETTINGS || route?.startsWith("${Routes.SETTINGS}/") == true
    val showMiniPlayer = hasPlayback && route != Routes.NOW_PLAYING && !inSettings
    val libraryPagerState = rememberPagerState { LibraryTab.entries.size }
    val showLibraryTabs = route == Routes.LIBRARY && libraryHasSongs
    val miniPlayerClearance = if (showMiniPlayer) MINI_PLAYER_HEIGHT + MiniPlayerSpacing else 0.dp
    // The navigation graph reads these through states, so it isn't rebuilt when they change.
    val listPadding by rememberUpdatedState(PaddingValues(bottom = miniPlayerClearance))
    val nowPlayingFold by rememberUpdatedState(tabletopFold)
    val nowPlayingSplit by rememberUpdatedState(splitPlayer)

    // After Android recreates the app, the back stack can reopen on Now Playing before the saved
    // queue is back, or with none at all: return to the library if no song shows up soon.
    val playbackFailures = (context.applicationContext as PbmApplication).playbackFailures
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playbackFailures, lifecycle) {
        // Only while the app is on screen: what failed before that is still there when it returns.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playbackFailures.state.collectLatest { failure ->
                if (failure == null) return@collectLatest
                delay(FAILURE_SETTLE_MS) // Several songs can fail at once: say it once.
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(failure.message(resources), duration = SnackbarDuration.Long)
                playbackFailures.seen(failure)
            }
        }
    }
    LaunchedEffect(playerViewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playerViewModel.notFound.filterNotNull().collect { query ->
                playerViewModel.notFoundShown(query)
                val message = if (query.isBlank()) resources.getString(R.string.search_no_music) else resources.getString(R.string.search_not_found, query)
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Long)
            }
        }
    }
    LaunchedEffect(backupViewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            backupViewModel.result.filterNotNull().collect { result ->
                backupViewModel.handled(result)
                if (result is Backup.Restored) {
                    settings = settingsPreferences.read()
                    libraryViewModel.reloadSorting()
                }
                snackbarHostState.showSnackbar(result.message(resources))
            }
        }
    }
    LaunchedEffect(hasTrack) {
        if (!hasTrack) {
            delay(EMPTY_NOW_PLAYING_GRACE_MS)
            if (navController.currentDestination?.route == Routes.NOW_PLAYING) navController.popBackStack()
        }
    }

    RefreshCrashReportsOnStart(crashReportsViewModel)

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(libraryViewModel::onFolderSelected)
    }
    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME_TYPE)) { file ->
        file?.let(backupViewModel::save)
    }
    val backupReader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        file?.let(backupViewModel::restore)
    }
    // Not a second time over itself: after a quick double tap, or a swipe that opens the album on
    // the album's own page.
    val open = { route: String -> if (navController.currentBackStackEntry?.filledRoute != route) navController.navigate(route) }
    val openNowPlaying = { open(Routes.NOW_PLAYING) }
    val openAlbum = { album: Album -> open(Routes.album(album.id)) }
    val openArtist = { artist: Artist -> open(Routes.artist(artist.id)) }
    val openGeneralSettings = { open(Routes.GENERAL_SETTINGS) }
    val navigateUp: () -> Unit = { if (navController.previousBackStackEntry != null) navController.popBackStack() }
    // Back from a page acts only while it is the top page: a second tap on its arrow while it
    // slides away (or a quick double tap) must not also close the page below, or the library.
    val closePage: (NavBackStackEntry) -> Unit = { entry ->
        if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack()
    }
    val showQueueFeedback: (String) -> Unit = { message ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        snackbarScope.launch { snackbarHostState.showSnackbar(message) }
    }
    val queueCollection: (List<Track>, String) -> Unit = { tracks, message ->
        if (tracks.isNotEmpty()) {
            playerViewModel.enqueueAll(tracks)
            showQueueFeedback(message)
        }
    }
    // An album or artist page plays its songs under the page's name, and queues them all.
    val pagePlayback: (contextName: String?, tracks: List<Track>, queuedMessage: String) -> PagePlayback =
        { contextName, tracks, queuedMessage ->
            fun named(play: () -> Unit) {
                contextName?.let(playerViewModel::setPlaybackContextName)
                play()
            }
            PagePlayback(
                playFrom = { index -> named { playerViewModel.playTracks(tracks, index) } },
                shuffle = { named { playerViewModel.shufflePlay(tracks, clearQueue = settings.clearQueueOnShufflePlay) } },
                playAll = { named { playerViewModel.playAll(tracks) } },
                queue = { queueCollection(tracks, queuedMessage) },
            )
        }
    // Hearts songs, or takes their hearts off. Says how many it was, since an album or a selection
    // may hold songs that had theirs already, and offers to undo exactly that.
    val setFavorite: (List<Track>, Boolean) -> Unit = { tracks, favorite ->
        val favorites = libraryState.value.favoriteSongs
        val changed = tracks.filter { (it.id in favorites) != favorite }
        if (changed.isNotEmpty()) {
            val removed = favorites.of(changed)
            libraryViewModel.setFavorite(changed, favorite)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val message = if (favorite) R.plurals.favorites_added else R.plurals.favorites_removed
                val result = snackbarHostState.showSnackbar(
                    resources.getQuantityString(message, changed.size, changed.size),
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    if (favorite) libraryViewModel.setFavorite(changed, false) else libraryViewModel.restoreFavorites(removed)
                }
            }
        }
    }
    val playSelection: (List<Track>) -> Unit = { tracks ->
        playerViewModel.setPlaybackContextName(selectionContextName)
        playerViewModel.playAll(tracks)
    }
    val queueSelection: (List<Track>) -> Unit = { tracks -> queueCollection(tracks, queuedSelectionMessage) }
    val trackSwipe: (Track, PlayerGestureAction) -> Unit = { track, action ->
        when (action) {
            PlayerGestureAction.QueueBack -> {
                playerViewModel.enqueue(track, atFront = false)
                showQueueFeedback(queuedEndMessage.format(track.title))
            }
            PlayerGestureAction.QueueFront -> {
                playerViewModel.enqueue(track, atFront = true)
                showQueueFeedback(queuedNextMessage.format(track.title))
            }
            PlayerGestureAction.Favorite -> setFavorite(listOf(track), track.id !in libraryState.value.favoriteSongs)
            else -> performPlayerGesture(
                action, playerViewModel,
                onOpenPlayer = openNowPlaying,
                // Song rows are never on Now Playing: there is no player to close.
                onClosePlayer = {},
                onShowAlbum = { libraryState.value.library.albumOf(track)?.let(openAlbum) },
                onShowArtist = { libraryState.value.library.artistNamed(track.artist)?.let(openArtist) },
            )
        }
    }
    // From the player to a page: the player slides away as the page comes in, and Back then
    // returns to where the player was opened from. That can be the very page.
    val replacePlayerWith: (String) -> Unit = { route ->
        if (navController.previousBackStackEntry?.filledRoute == route) navController.popBackStack()
        else navController.navigate(route) { popUpTo(Routes.NOW_PLAYING) { inclusive = true } }
    }
    val queueGesture: (QueueEntry, PlayerGestureAction) -> Unit = { entry, action ->
        if (action == PlayerGestureAction.Favorite) {
            // The row's song, not the current one.
            val library = libraryState.value.library
            library.albumOf(entry.trackId)?.tracks?.firstOrNull { it.id == entry.trackId }
                ?.let { setFavorite(listOf(it), it.id !in libraryState.value.favoriteSongs) }
        } else performPlayerGesture(
            action, playerViewModel,
            onOpenPlayer = {
                queueOpen = false
                openNowPlaying()
            },
            onClosePlayer = {
                queueOpen = false
                if (navController.currentDestination?.route == Routes.NOW_PLAYING) navigateUp()
            },
            onShowAlbum = {
                libraryState.value.library.albumOf(entry.trackId)?.let {
                    queueOpen = false
                    replacePlayerWith(Routes.album(it.id))
                }
            },
            onShowArtist = {
                libraryState.value.library.artistNamed(entry.artist)?.let {
                    queueOpen = false
                    replacePlayerWith(Routes.artist(it.id))
                }
            },
        )
    }
    val queue: @Composable (Boolean) -> Unit = { embedded ->
        QueueSheet(playerState.value, playerViewModel, activeGestures, embedded, queueGesture) {
            queueOpen = false
        }
    }
    val queuePane: @Composable (@Composable RowScope.() -> Unit) -> Unit = { headerActions ->
        QueueSheet(
            playerState.value, playerViewModel, activeGestures, embedded = true, queueGesture,
            containerColor = Color.Transparent, headerActions = headerActions, onDismiss = null,
        )
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        // When there are no tabs, keep the floating mini player above the system navigation area.
        contentWindowInsets = if (showMiniPlayer) WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) else WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = miniPlayerClearance)) },
        bottomBar = {
            // The tabs grow and shrink with the page transition, so the mini player above them
            // glides to its new place instead of jumping when a page opens or closes.
            AnimatedVisibility(
                visible = showLibraryTabs,
                enter = expandVertically(tween(MOTION_MEDIUM, easing = EmphasizedDecelerate), expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate), shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                    LibraryTabRow(libraryPagerState)
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.LIBRARY,
            modifier = Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding()).clipToBounds(),
            enterTransition = Transitions.enter,
            exitTransition = Transitions.exit,
            popEnterTransition = Transitions.popEnter,
            popExitTransition = Transitions.popExit,
            predictivePopEnterTransition = Transitions.predictivePopEnter,
            predictivePopExitTransition = Transitions.predictivePopExit,
        ) {
            page(Routes.LIBRARY) {
                LibraryScreen(
                    state = { libraryState.value },
                    currentTrackId = { currentTrackId },
                    onChooseFolder = openGeneralSettings,
                    onRescan = libraryViewModel::rescan,
                    onTrackClick = { tracks, index ->
                        playerViewModel.setPlaybackContextName(songsContextName)
                        playerViewModel.playTracks(tracks, index)
                    },
                    onShufflePlay = { tracks ->
                        playerViewModel.setPlaybackContextName(songsContextName)
                        playerViewModel.shufflePlay(tracks, clearQueue = settings.clearQueueOnShufflePlay)
                    },
                    onShuffleAlbums = { albums ->
                        playerViewModel.setPlaybackContextName(albumsContextName)
                        playerViewModel.shuffleAlbums(albums, clearQueue = settings.clearQueueOnShufflePlay)
                    },
                    onAlbumClick = openAlbum,
                    onArtistClick = openArtist,
                    onSongSortChange = libraryViewModel::setSongSort,
                    onAlbumSortChange = libraryViewModel::setAlbumSort,
                    onArtistSortChange = libraryViewModel::setArtistSort,
                    onFavoriteSortChange = libraryViewModel::setFavoriteSort,
                    onSetFavorite = setFavorite,
                    onFavoriteClick = { tracks, index ->
                        playerViewModel.setPlaybackContextName(favoritesContextName)
                        playerViewModel.playTracks(tracks, index)
                    },
                    onShuffleFavorites = { tracks ->
                        playerViewModel.setPlaybackContextName(favoritesContextName)
                        playerViewModel.shufflePlay(tracks, clearQueue = settings.clearQueueOnShufflePlay)
                    },
                    contentPadding = listPadding,
                    pagerState = libraryPagerState,
                    tabsAtBottom = true,
                    topBarActions = { CrashReportsMenu(crashReportsViewModel) },
                    onSettings = { open(Routes.SETTINGS) },
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                )
                CrashReportDialog(crashReportsViewModel)
            }
            page(Routes.ALBUM) { entry ->
                val id = entry.arguments?.getString(ARG_ID)
                val album by remember(id) { derivedStateOf { id?.let(musicLibrary::album) } }
                val artist by remember(id) {
                    derivedStateOf { album?.takeUnless { it.hasVariousArtists }?.let { musicLibrary.artistNamed(it.artist) } }
                }
                val contextName = album?.let { albumTitle(it) }
                val playback = remember(contextName, album) { pagePlayback(contextName, album?.tracks.orEmpty(), queuedAlbumMessage) }
                AlbumScreen(
                    album = album,
                    loading = libraryLoading,
                    currentTrackId = currentTrackId,
                    onBack = { closePage(entry) },
                    onTrackClick = playback.playFrom,
                    onShufflePlay = playback.shuffle,
                    onPlayAll = playback.playAll,
                    onArtistClick = artist?.let { { openArtist(it) } },
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    onQueueAlbum = playback.queue,
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                    favorites = favoriteSongs,
                    onSetFavorite = setFavorite,
                    contentPadding = listPadding,
                )
            }
            page(Routes.ARTIST) { entry ->
                val id = entry.arguments?.getString(ARG_ID)
                val artist by remember(id) { derivedStateOf { id?.let(musicLibrary::artist) } }
                val contextName = artist?.name
                val playback = remember(contextName, artist) { pagePlayback(contextName, artist?.tracks.orEmpty(), queuedArtistMessage) }
                ArtistScreen(
                    artist = artist,
                    loading = libraryLoading,
                    currentTrackId = currentTrackId,
                    onBack = { closePage(entry) },
                    onAlbumClick = openAlbum,
                    onTrackClick = playback.playFrom,
                    onShufflePlay = playback.shuffle,
                    onPlayAll = playback.playAll,
                    library = musicLibrary,
                    onQueueArtist = playback.queue,
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    favorites = favoriteSongs,
                    onSetFavorite = setFavorite,
                    contentPadding = listPadding,
                )
            }
            composable(Routes.NOW_PLAYING) { entry ->
                val fold = nowPlayingFold
                NowPlayingScreen(
                    state = playerState.value,
                    positionMs = { playerPosition.value },
                    actions = playerViewModel,
                    onCollapse = { closePage(entry) },
                    gestures = activeGestures,
                    buttons = activeButtons,
                    showArtwork = settings.appearance.showArtwork,
                    showTrackDetails = settings.appearance.showTrackDetails,
                    relativeSeeking = settings.relativeSeeking,
                    style = settings.appearance.playerStyle,
                    onOpenQueue = { queueOpen = true },
                    tabletopFold = fold,
                    tabletopQueue = if (queueOpen && fold != null) { { queue(true) } } else null,
                    splitQueue = if (nowPlayingSplit) queuePane else null,
                    splitState = playerSplit,
                    lyrics = rememberLyrics(currentTrackId, musicLibrary),
                    // Songs from outside the library (e.g. a queue from another folder) have no page: nothing happens.
                    onShowAlbum = {
                        playerState.value.currentTrackId?.let(libraryState.value.library::albumOf)
                            ?.let { replacePlayerWith(Routes.album(it.id)) }
                    },
                    onShowArtist = {
                        libraryState.value.library.artistNamed(playerState.value.artist)
                            ?.let { replacePlayerWith(Routes.artist(it.id)) }
                    },
                )
            }
            page(Routes.SETTINGS) { entry ->
                SettingsScreen(
                    onBack = { closePage(entry) },
                    onGeneral = openGeneralSettings,
                    onPlayback = { open(Routes.PLAYBACK_SETTINGS) },
                    onSound = { open(Routes.SOUND_SETTINGS) },
                    onAppearance = { open(Routes.APPEARANCE_SETTINGS) },
                    onGestures = { open(Routes.GESTURE_SETTINGS) },
                )
            }
            page(Routes.GENERAL_SETTINGS) { entry ->
                val folderName by remember { derivedStateOf { libraryState.value.folderName } }
                GeneralSettingsScreen(
                    folderName = folderName,
                    onChooseFolder = { folderPicker.launch(libraryViewModel.folderPickerStart()) },
                    onSaveBackup = { backupSaver.launch(Backup.fileName()) },
                    // Many file apps don't know the type of a backup, so all files are shown.
                    onRestoreBackup = { backupReader.launch(arrayOf("*/*")) },
                    onBack = { closePage(entry) },
                )
            }
            page(Routes.PLAYBACK_SETTINGS) { entry ->
                PlaybackSettingsScreen(settings, updateSettings, { closePage(entry) })
            }
            page(Routes.SOUND_SETTINGS) { entry ->
                SoundSettingsScreen(
                    settings.sound, { updateSettings(settings.copy(sound = it)) },
                    onEqualizer = { open(Routes.EQUALIZER) },
                    onBack = { closePage(entry) },
                )
            }
            page(Routes.EQUALIZER) { entry ->
                val panel = remember(context) { context.systemEffectsPanel((context.applicationContext as PbmApplication).audioSessionId) }
                val opener = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
                EqualizerScreen(
                    settings.sound.equalizer,
                    { updateSettings(settings.copy(sound = settings.sound.copy(equalizer = it))) },
                    onBack = { closePage(entry) },
                    onSystemEffects = panel?.let { { opener.launch(it) } },
                )
            }
            page(Routes.APPEARANCE_SETTINGS) { entry ->
                AppearanceSettingsScreen(
                    settings.appearance, { updateSettings(settings.copy(appearance = it)) }, { closePage(entry) },
                    onPlayerStyle = { open(Routes.PLAYER_STYLE_SETTINGS) },
                )
            }
            page(Routes.PLAYER_STYLE_SETTINGS) { entry ->
                val library by remember { derivedStateOf { libraryState.value.library } }
                PlayerStyleSettingsScreen(
                    style = settings.appearance.playerStyle,
                    onChange = { updateSettings(settings.copy(appearance = settings.appearance.copy(playerStyle = it))) },
                    onBack = { closePage(entry) },
                    // The preview shows the user's own covers: what is playing, then some albums.
                    samples = remember(library) { previewCovers(playerState.value, library) },
                )
            }
            page(Routes.GESTURE_SETTINGS) { entry ->
                GestureSettingsScreen(settings.gestures, { updateSettings(settings.copy(gestures = it)) }, { closePage(entry) })
            }
        }
        if (showMiniPlayer) {
            // The card sits over the viewport. Only the scrollable content gets bottom clearance.
            Box(
                Modifier.fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(
                    visibleState = visibility,
                    enter = slideInVertically(tween(MOTION_MEDIUM, easing = EmphasizedDecelerate)) { it } + fadeIn(),
                ) {
                    MiniPlayer(
                        state = playerState.value,
                        positionMs = { playerPosition.value },
                        actions = playerViewModel,
                        onClick = openNowPlaying,
                        gestures = activeGestures,
                        buttons = activeButtons,
                        modifier = Modifier.padding(bottom = MiniPlayerSpacing),
                    )
                }
            }
        }
        if (queueOpen && route == Routes.NOW_PLAYING && tabletopFold == null && !splitPlayer) queue(false)
    }
}

/** Whether the library is ready and has songs: the library tabs are shown. */
private fun LibraryUiState.hasSongs() = folderName != null && !isLoading && errorMessage == null && tracks.isNotEmpty()

/** What an album or artist page's buttons and song rows do with the page's songs; see `pagePlayback` in [MusicApp]. */
private class PagePlayback(
    val playFrom: (index: Int) -> Unit,
    val shuffle: () -> Unit,
    val playAll: () -> Unit,
    /** Adds every song to the queue, with a confirmation. */
    val queue: () -> Unit,
)

private const val EMPTY_NOW_PLAYING_GRACE_MS = 1_500L

/** How long songs may go on failing one after the other before the message about them shows. */
private const val FAILURE_SETTLE_MS = 400L
private val MiniPlayerSpacing = 8.dp
