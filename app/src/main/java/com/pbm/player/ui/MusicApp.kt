package com.pbm.player.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import com.pbm.player.ui.components.EmphasizedAccelerate
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.Track
import com.pbm.player.R
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.playback.QueueEntry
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
import com.pbm.player.ui.library.LibraryViewModel
import com.pbm.player.ui.library.albumTitle
import com.pbm.player.ui.library.artistName
import com.pbm.player.ui.player.MINI_PLAYER_HEIGHT
import com.pbm.player.ui.player.MiniPlayer
import com.pbm.player.ui.player.PlayerButtons
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.QueueSheet
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.performPlayerGesture
import com.pbm.player.ui.player.isSplitPlayerWindow
import com.pbm.player.ui.player.rememberDisplayFeatures
import com.pbm.player.ui.player.rememberPlayerSplitState
import com.pbm.player.ui.player.tabletopFoldBounds
import com.pbm.player.ui.settings.AppearanceSettingsScreen
import com.pbm.player.ui.settings.GeneralSettingsScreen
import com.pbm.player.ui.settings.GestureSettingsScreen
import com.pbm.player.ui.settings.PlaybackSettingsScreen
import com.pbm.player.ui.settings.SettingsPreferences
import com.pbm.player.ui.settings.SettingsScreen
import com.pbm.player.ui.settings.SettingsState
import kotlinx.coroutines.delay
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
    const val APPEARANCE_SETTINGS = "$SETTINGS/appearance"
    const val GESTURE_SETTINGS = "$SETTINGS/gestures"

    /** Route of the album with [Album.id] [id]. Ids can hold any character, so they are encoded. */
    fun album(id: String) = "album/${Uri.encode(id)}"

    /** Route of the artist with [Artist.id] [id]. */
    fun artist(id: String) = "artist/${Uri.encode(id)}"
}

private const val ARG_ID = "id"

/**
 * Root of the UI: wires view models to the stateless screens, hosts navigation and shows the
 * mini player above the library and its detail pages.
 */
@Composable
fun MusicApp(
    libraryViewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    playerViewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory),
    crashReportsViewModel: CrashReportsViewModel = viewModel(factory = CrashReportsViewModel.Factory),
    navController: NavHostController = rememberNavController(),
    /** What swipes and taps on the player do. Extension point: a settings screen supplies these. */
    playerGestures: PlayerGestures? = null,
    /** Optional player buttons (hidden by default; the gestures do their jobs). */
    playerButtons: PlayerButtons? = null,
) {
    val context = LocalContext.current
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
    val selectionContextName = stringResource(R.string.library_selection_context)
    var settings by remember { mutableStateOf(settingsPreferences.read()) }
    var queueOpen by remember { mutableStateOf(false) }
    val library by libraryViewModel.state.collectAsStateWithLifecycle()
    val activeGestures = playerGestures ?: settings.gestures
    val activeButtons = playerButtons ?: settings.appearance.toPlayerButtons()
    fun updateSettings(value: SettingsState) {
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
        if (route != Routes.NOW_PLAYING) queueOpen = false
    }
    val inSettings = route == Routes.SETTINGS || route?.startsWith("${Routes.SETTINGS}/") == true
    val showMiniPlayer = hasPlayback && route != Routes.NOW_PLAYING && !inSettings
    val libraryPagerState = rememberPagerState { LibraryTab.entries.size }
    val showLibraryTabs = route == Routes.LIBRARY &&
        library.folderName != null && !library.isLoading && library.errorMessage == null && library.tracks.isNotEmpty()
    val miniPlayerClearance = if (showMiniPlayer) MINI_PLAYER_HEIGHT + MiniPlayerSpacing else 0.dp
    val listPadding = PaddingValues(bottom = miniPlayerClearance)

    // After Android recreates the app, the back stack can reopen on Now Playing before the saved
    // queue is back, or with none at all: return to the library if no song shows up soon.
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
    val openNowPlaying = { navController.navigate(Routes.NOW_PLAYING) { launchSingleTop = true } }
    val openAlbum = { album: Album -> navController.navigate(Routes.album(album.id)) }
    val openArtist = { artist: Artist -> navController.navigate(Routes.artist(artist.id)) }
    val openGeneralSettings: () -> Unit = { navController.navigate(Routes.GENERAL_SETTINGS) }
    val navigateUp: () -> Unit = { if (navController.previousBackStackEntry != null) navController.popBackStack() }
    // Back from a page acts only while it is the top page: a second tap on its arrow while it
    // slides away (or a quick double tap) must not also close the page below, or the library.
    fun backFrom(entry: NavBackStackEntry): () -> Unit = {
        if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack()
    }
    fun showQueueFeedback(message: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        snackbarScope.launch { snackbarHostState.showSnackbar(message) }
    }
    fun queueCollection(tracks: List<Track>, message: String) {
        if (tracks.isEmpty()) return
        playerViewModel.enqueueAll(tracks)
        showQueueFeedback(message)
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
            else -> performPlayerGesture(
                action, playerViewModel,
                onOpenPlayer = openNowPlaying,
                // Song rows are never on Now Playing: there is no player to close.
                onClosePlayer = {},
                onShowAlbum = { library.library.albumOf(track)?.let(openAlbum) },
                onShowArtist = { library.library.artistNamed(track.artist)?.let(openArtist) },
            )
        }
    }
    // From the player to a page: the player slides away as the page comes in, and Back then
    // returns to where the player was opened from.
    val replacePlayerWith = { route: String ->
        navController.navigate(route) { popUpTo(Routes.NOW_PLAYING) { inclusive = true } }
    }
    val queueGesture: (QueueEntry, PlayerGestureAction) -> Unit = { entry, action ->
        performPlayerGesture(
            action, playerViewModel,
            onOpenPlayer = {
                queueOpen = false
                openNowPlaying()
            },
            onClosePlayer = {
                queueOpen = false
                if (route == Routes.NOW_PLAYING) navigateUp()
            },
            onShowAlbum = {
                library.library.albumOf(entry.trackId)?.let {
                    queueOpen = false
                    replacePlayerWith(Routes.album(it.id))
                }
            },
            onShowArtist = {
                library.library.artistNamed(entry.artist)?.let {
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
    val queuePane: @Composable () -> Unit = {
        QueueSheet(
            playerState.value, playerViewModel, activeGestures, embedded = true, queueGesture,
            containerColor = Color.Transparent, onDismiss = null,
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
                    state = library,
                    currentTrackId = currentTrackId,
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
                    contentPadding = listPadding,
                    pagerState = libraryPagerState,
                    tabsAtBottom = true,
                    topBarActions = { CrashReportsMenu(crashReportsViewModel) },
                    onSettings = { navController.navigate(Routes.SETTINGS) },
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                )
                CrashReportDialog(crashReportsViewModel)
            }
            page(Routes.ALBUM) { entry ->
                val album = entry.arguments?.getString(ARG_ID)?.let(library.library::album)
                val albumContextName = album?.let { albumTitle(it) }
                val artist = album?.takeUnless { it.hasVariousArtists }?.let { library.library.artistNamed(it.artist) }
                val tracks = album?.tracks.orEmpty()
                AlbumScreen(
                    album = album,
                    loading = library.isLoading || library.library.tracks.isEmpty(),
                    currentTrackId = currentTrackId,
                    onBack = backFrom(entry),
                    onTrackClick = { index -> albumContextName?.let(playerViewModel::setPlaybackContextName); playerViewModel.playTracks(tracks, index) },
                    onShufflePlay = {
                        albumContextName?.let(playerViewModel::setPlaybackContextName)
                        playerViewModel.shufflePlay(tracks, clearQueue = settings.clearQueueOnShufflePlay)
                    },
                    onPlayAll = { albumContextName?.let(playerViewModel::setPlaybackContextName); playerViewModel.playAll(tracks) },
                    onArtistClick = artist?.let { { openArtist(it) } },
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    onQueueAlbum = { queueCollection(tracks, queuedAlbumMessage) },
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                    contentPadding = listPadding,
                )
            }
            page(Routes.ARTIST) { entry ->
                val artist = entry.arguments?.getString(ARG_ID)?.let(library.library::artist)
                val artistContextName = artist?.let { artistName(it) }
                val tracks = artist?.tracks.orEmpty()
                ArtistScreen(
                    artist = artist,
                    loading = library.isLoading || library.library.tracks.isEmpty(),
                    currentTrackId = currentTrackId,
                    onBack = backFrom(entry),
                    onAlbumClick = openAlbum,
                    onTrackClick = { index -> artistContextName?.let(playerViewModel::setPlaybackContextName); playerViewModel.playTracks(tracks, index) },
                    onShufflePlay = {
                        artistContextName?.let(playerViewModel::setPlaybackContextName)
                        playerViewModel.shufflePlay(tracks, clearQueue = settings.clearQueueOnShufflePlay)
                    },
                    onPlayAll = { artistContextName?.let(playerViewModel::setPlaybackContextName); playerViewModel.playAll(tracks) },
                    onQueueArtist = { queueCollection(tracks, queuedArtistMessage) },
                    onPlaySelected = playSelection,
                    onQueueSelected = queueSelection,
                    onTrackSwipe = trackSwipe,
                    trackSwipeLeftAction = activeGestures.listSwipeLeft,
                    trackSwipeRightAction = activeGestures.listSwipeRight,
                    contentPadding = listPadding,
                )
            }
            composable(Routes.NOW_PLAYING) { entry ->
                NowPlayingScreen(
                    state = playerState.value,
                    positionMs = { playerPosition.value },
                    actions = playerViewModel,
                    onCollapse = backFrom(entry),
                    gestures = activeGestures,
                    buttons = activeButtons,
                    showArtwork = settings.appearance.showArtwork,
                    showTrackDetails = settings.appearance.showTrackDetails,
                    relativeSeeking = settings.relativeSeeking,
                    onOpenQueue = { queueOpen = true },
                    tabletopFold = tabletopFold,
                    tabletopQueue = if (queueOpen && tabletopFold != null) { { queue(true) } } else null,
                    splitQueue = if (splitPlayer) queuePane else null,
                    splitState = playerSplit,
                    // Songs from outside the library (e.g. a queue from another folder) have no page: nothing happens.
                    onShowAlbum = {
                        playerState.value.currentTrackId?.let(library.library::albumOf)
                            ?.let { replacePlayerWith(Routes.album(it.id)) }
                    },
                    onShowArtist = {
                        library.library.artistNamed(playerState.value.artist)
                            ?.let { replacePlayerWith(Routes.artist(it.id)) }
                    },
                )
            }
            page(Routes.SETTINGS) { entry ->
                SettingsScreen(
                    onBack = backFrom(entry),
                    onGeneral = openGeneralSettings,
                    onPlayback = { navController.navigate(Routes.PLAYBACK_SETTINGS) },
                    onAppearance = { navController.navigate(Routes.APPEARANCE_SETTINGS) },
                    onGestures = { navController.navigate(Routes.GESTURE_SETTINGS) },
                )
            }
            page(Routes.GENERAL_SETTINGS) { entry ->
                GeneralSettingsScreen(
                    folderName = library.folderName,
                    onChooseFolder = { folderPicker.launch(libraryViewModel.folderPickerStart()) },
                    onBack = backFrom(entry),
                )
            }
            page(Routes.PLAYBACK_SETTINGS) { entry ->
                PlaybackSettingsScreen(settings, ::updateSettings, backFrom(entry))
            }
            page(Routes.APPEARANCE_SETTINGS) { entry ->
                AppearanceSettingsScreen(settings.appearance, { updateSettings(settings.copy(appearance = it)) }, backFrom(entry))
            }
            page(Routes.GESTURE_SETTINGS) { entry ->
                GestureSettingsScreen(settings.gestures, { updateSettings(settings.copy(gestures = it)) }, backFrom(entry))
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

private const val EMPTY_NOW_PLAYING_GRACE_MS = 1_500L
private val MiniPlayerSpacing = 8.dp
