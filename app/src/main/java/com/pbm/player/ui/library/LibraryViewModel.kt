package com.pbm.player.ui.library

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistRules
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.Favorite
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.FolderTrackSource
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortPrefixes
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.data.TrackSource
import com.pbm.player.data.sortAlbums
import com.pbm.player.data.sortArtists
import com.pbm.player.data.sortFavorites
import com.pbm.player.data.sortSongs
import com.pbm.player.data.withDatesAddedFrom
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.NonCancellable

/**
 * Holds the music folder the user picked, the songs scanned from it, and how the library tabs
 * are sorted. Grouping into albums and artists, sorting and the alphabet rails run off the main
 * thread, and only when the songs or a sort order change.
 *
 * Extension points: filters would narrow the lists in [derive]; another [TrackSource] can replace
 * [FolderTrackSource] through [sourceFor].
 */
class LibraryViewModel(
    application: Application,
    /** Asks to keep reading a picked folder after the app closes; false when the provider refuses. */
    private val keepAccess: (folder: Uri) -> Boolean = { folder -> keepReadAccess(application, folder) },
    /** Creates the [TrackSource] for a picked folder. Swap it to read music from elsewhere. */
    private val sourceFor: (folder: Uri) -> TrackSource,
) : AndroidViewModel(application) {

    /** The constructor Android's default view model factory uses: folders on the device. */
    constructor(application: Application) : this(application, sourceFor = { folder -> FolderTrackSource(application, folder) })

    private val preferences = LibraryPreferences(application)
    private val favorites = (application as PbmApplication).favorites
    private val sharedLibrary = (application as PbmApplication).library
    private val cache = TrackCache(application)

    /**
     * Everything [state] is derived from. The scan updates it often (progress); [derive] turns
     * it into the screen state and redoes the expensive parts only when the songs or the sort
     * orders change.
     */
    private data class Input(
        val folderName: String? = null,
        /** Songs as scanned, before sorting. */
        val tracks: List<Track> = emptyList(),
        val songSort: SortOrder<SongSortKey>,
        val albumSort: SortOrder<AlbumSortKey>,
        val artistSort: SortOrder<ArtistSortKey>,
        val favoriteSort: SortOrder<FavoriteSortKey>,
        /** How artist tags are grouped and sorted. Extension point: a future setting sets this. */
        val artistRules: ArtistRules = ArtistRules.Default,
        /** What is skipped at the start of titles when sorting. Extension point: a future setting. */
        val titleSortPrefixes: SortPrefixes = SortPrefixes.Default,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val scanProgress: ScanProgress? = null,
        val error: ScanError? = null,
    )

    private val input = MutableStateFlow(
        Input(
            songSort = preferences.songSort,
            albumSort = preferences.albumSort,
            artistSort = preferences.artistSort,
            favoriteSort = preferences.favoriteSort,
            // With a saved folder, show "loading" right away instead of the no-folder screen
            // while the cache is read.
            isLoading = preferences.folderUri != null,
        ),
    )

    // Results of the expensive steps of [derive], reused while their inputs stay the same; the
    // sorted lists are kept with their alphabet rails ([AlphabetSections.items]). Only touched
    // from [derive], which runs on the main thread one call at a time. Declared before [state],
    // which starts deriving as soon as it is initialized.
    private val libraryMemo = Memo<Triple<List<Track>, ArtistRules, SortPrefixes>, MusicLibrary>()
    private val songsMemo = Memo<Pair<MusicLibrary, SortOrder<SongSortKey>>, AlphabetSections<Track>>()
    private val albumsMemo = Memo<Pair<MusicLibrary, SortOrder<AlbumSortKey>>, AlphabetSections<Album>>()
    private val artistsMemo = Memo<Pair<MusicLibrary, SortOrder<ArtistSortKey>>, AlphabetSections<Artist>>()
    private val favoritesMemo = Memo<Triple<MusicLibrary, FavoriteSongs, SortOrder<FavoriteSortKey>>, AlphabetSections<Track>>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<LibraryUiState> = combine(input, favorites.state) { input, hearted -> input to (hearted ?: FavoriteSongs()) }
        .mapLatest { (input, hearted) -> derive(input, hearted) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = derivedWithoutSongs(input.value))

    private var scanJob: Job? = null

    /** The folder whose tracks [state] currently shows. */
    private var shownFolder: Uri? = null

    /** What [shownFolder] is read from. One for all its scans, as it knows what to watch. */
    private val shownSource = MutableStateFlow<TrackSource?>(null)

    private val onScreen = MutableStateFlow(false)
    private var hasFollowed = false

    init {
        preferences.folderUri?.let(::scan)
        viewModelScope.launch { followFolderOnScreen() }
    }

    fun setSongSort(order: SortOrder<SongSortKey>) {
        preferences.songSort = order
        input.update { it.copy(songSort = order) }
    }

    fun setAlbumSort(order: SortOrder<AlbumSortKey>) {
        preferences.albumSort = order
        input.update { it.copy(albumSort = order) }
    }

    fun setArtistSort(order: SortOrder<ArtistSortKey>) {
        preferences.artistSort = order
        input.update { it.copy(artistSort = order) }
    }

    fun setFavoriteSort(order: SortOrder<FavoriteSortKey>) {
        preferences.favoriteSort = order
        input.update { it.copy(favoriteSort = order) }
    }

    /** Reads the sort orders again, after a backup has changed them. */
    fun reloadSorting() = input.update {
        it.copy(
            songSort = preferences.songSort, albumSort = preferences.albumSort,
            artistSort = preferences.artistSort, favoriteSort = preferences.favoriteSort,
        )
    }

    /** Hearts all [tracks], or takes the heart off all of them. */
    fun setFavorite(tracks: List<Track>, favorite: Boolean) = favorites.set(tracks, favorite)

    /** Puts favorites back that were just taken off, where they were. */
    fun restoreFavorites(removed: List<Favorite>) = favorites.add(removed)

    /** Called with the tree uri returned by the system folder picker. */
    fun onFolderSelected(uri: Uri) {
        // Some providers don't offer lasting access; the folder still works until the app closes.
        val persisted = keepAccess(uri)
        // The previous folder's grant is deliberately kept: the player's queue may still hold
        // songs from it. Android prunes the oldest grants itself once an app holds too many.
        if (persisted) preferences.folderUri = uri
        scan(uri)
    }

    /**
     * Where the system folder picker should open: the current music folder, or the device's
     * "Music" folder the first time. Only a hint; the picker ignores what it can't show.
     */
    fun folderPickerStart(): Uri = shownFolder ?: preferences.folderUri ?: DEFAULT_PICKER_START

    /** Scans the current folder again (for example after files were added). */
    fun rescan() {
        (shownFolder ?: preferences.folderUri)?.let { scan(it) }
    }

    /** The user was told about the [LibraryUiState.error] over the lists. */
    fun errorShown() = input.update { if (it.tracks.isEmpty()) it else it.copy(error = null) }

    /** Only while the app [isOnScreen], the folder is watched for new songs (see [followFolder]). */
    fun setOnScreen(isOnScreen: Boolean) {
        onScreen.value = isOnScreen
    }

    /**
     * Scans [folder]. A list that is already on screen stays visible while the scan runs
     * ([LibraryUiState.isRefreshing]); a folder shown for the first time starts from its cached
     * scan when there is one, so large libraries appear instantly on launch.
     */
    private fun scan(folder: Uri) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val shown = if (folder == shownFolder) null else cache.load(folder)
            input.update { old ->
                // In one step: in between, the screen would have no songs and not be loading them.
                val songs = if (folder == shownFolder) old else old.copy(folderName = shown?.folderName, tracks = shown?.tracks.orEmpty())
                songs.copy(
                    isLoading = songs.tracks.isEmpty(),
                    isRefreshing = songs.tracks.isNotEmpty(),
                    scanProgress = null,
                    error = null,
                )
            }
            val source = shownSource.value.takeIf { folder == shownFolder } ?: sourceFor(folder)
            shownFolder = folder
            shownSource.value = source
            val thisScan = coroutineContext.job
            try {
                readSongs(folder, source) { progress ->
                    // Reported from worker threads, possibly late or out of order: ignore a
                    // cancelled scan and never move the progress backwards.
                    if (thisScan.isActive) {
                        input.update { it.copy(scanProgress = it.scanProgress.coerceAtLeastDone(progress)) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A worker may fail while this scan is being cancelled; don't overwrite the new scan's state.
                ensureActive()
                Log.w(TAG, "Scanning $folder failed", e)
                input.update {
                    it.copy(
                        folderName = it.folderName ?: folder.lastPathSegment,
                        isLoading = false,
                        isRefreshing = false,
                        scanProgress = null,
                        error = if (e is SecurityException) ScanError.NoAccess else ScanError.Failed,
                    )
                }
            }
        }
    }

    /**
     * Reads the songs in [folder] and shows them. Returns false if they are the same as before.
     *
     * Without [onProgress], it is a look that nobody asked for. Then the songs on screen stay if
     * none are found, as the memory card may just be out.
     */
    private suspend fun readSongs(folder: Uri, source: TrackSource, onProgress: ((ScanProgress) -> Unit)? = null): Boolean {
        // What is on screen now (the cache, or the last scan): unchanged songs are reused
        // from it, and if nothing changed at all the cache isn't rewritten. After a scan that
        // found nothing (say a sync app was rewriting the folder), the cache still has the
        // songs: start from it, so their tags aren't all read again and they keep their dates.
        val previous = input.value
        val previousTracks = previous.tracks.ifEmpty { cache.load(folder)?.tracks.orEmpty() }
        val name = source.name() ?: folder.lastPathSegment
        input.update { it.copy(folderName = name) }
        val scanned = if (onProgress != null) source.loadTracks(previousTracks, onProgress) else source.updateTracks(previousTracks)
        // Thousands of songs at each launch: off the main thread.
        val tracks = withContext(Dispatchers.Default) {
            // Ids must be unique (they key the list and the queue); a provider can list one
            // document in several folders (e.g. cloud drives), so keep the first of each.
            val found = scanned.distinctBy { it.id }
                // Songs seen before keep the date they joined the library.
                .withDatesAddedFrom(previous = previousTracks, nowMs = System.currentTimeMillis())
            // The very same list if nothing changed: then nothing is derived from it again.
            if (found == previous.tracks) previous.tracks else found
        }
        if (onProgress == null && tracks.isEmpty() && previous.tracks.isNotEmpty()) return false
        input.update { it.copy(tracks = tracks, isLoading = false, isRefreshing = false, scanProgress = null, error = null) }
        // An empty result (e.g. an unmounted SD card) must not replace a good cache, and
        // an unchanged library needn't be written again. The cache holds the saved folder
        // only: a folder whose access couldn't be kept mustn't replace it.
        if (tracks.isNotEmpty()) favorites.relink(tracks)
        val savedFolder = folder == preferences.folderUri
        if (savedFolder && tracks.isNotEmpty() && (tracks != previousTracks || name != previous.folderName)) {
            cache.save(folder, name, tracks)
        }
        return tracks !== previous.tracks
    }

    /** Turning the phone takes the app off the screen for a moment, which doesn't count. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followFolderOnScreen() = onScreen
        .mapLatest { isOnScreen -> isOnScreen.also { if (!it) delay(AWAY_MS) } }
        .distinctUntilChanged()
        .collectLatest { if (it) followFolder() }

    /**
     * Keeps the library up to date with its folder, as long as it runs: looks at the folder again
     * shortly after something changed in it, without a sign of it until there are new songs.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followFolder() = coroutineScope {
        val changes = Channel<Unit>(Channel.CONFLATED)
        launch { shownSource.flatMapLatest { it?.changes() ?: emptyFlow() }.collect { changes.trySend(Unit) } }
        // Nobody has watched the folder since the app left the screen. (At launch there is a scan anyway.)
        if (hasFollowed) changes.trySend(Unit)
        hasFollowed = true
        var restMs = 0L
        for (change in changes) {
            // An album arrives file by file, and each file is announced more than once. Wait for a
            // quiet moment, but not for the end of a long copy.
            withTimeoutOrNull(MAX_WAIT_MS) {
                do { val isQuiet = withTimeoutOrNull(QUIET_MS) { changes.receive() } == null } while (!isQuiet)
            }
            // Some changes mean nothing to PBM, such as a voice message that came in. And a cloud
            // drive may announce a change because it was asked: without growing pauses, that never ends.
            restMs = if (checkFolder()) 0L else (restMs * 2).coerceIn(MIN_REST_MS, MAX_REST_MS)
            delay(restMs)
        }
    }

    /**
     * Scans the shown folder without showing that, and returns whether anything was different.
     * If it fails, everything stays as it is: songs that are really gone are skipped when they
     * play, and the next scan that someone asks for says what is wrong.
     */
    private suspend fun checkFolder(): Boolean {
        scanJob?.join()
        val folder = shownFolder ?: return false
        val source = shownSource.value ?: return false
        var isDifferent = false
        // Like any scan, so that one the user asks for replaces it.
        val check = viewModelScope.launch {
            try {
                isDifferent = readSongs(folder, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Log.w(TAG, "Looking for changes in $folder failed", e)
            }
        }
        scanJob = check
        check.join()
        return isDifferent
    }

    /**
     * The screen state for [input]: groups and sorts the songs, and works out the alphabet rails,
     * on a background thread.
     */
    private suspend fun derive(input: Input, hearted: FavoriteSongs): LibraryUiState {
        val library = libraryMemo.get(Triple(input.tracks, input.artistRules, input.titleSortPrefixes)) {
            MusicLibrary(input.tracks, input.artistRules, input.titleSortPrefixes)
        }
        // Not while the first songs are being read: others can show the last scan until then.
        if (input.tracks.isNotEmpty() || !input.isLoading) sharedLibrary.show(library)
        val names = library.artistNames
        val titles = library.titleSortPrefixes
        val songs = songsMemo.get(library to input.songSort) {
            songSections(library, sortSongs(library.tracks, input.songSort, names, titles), input.songSort.key)
        }
        val albums = albumsMemo.get(library to input.albumSort) {
            albumSections(library, sortAlbums(library.albums, input.albumSort, names, titles), input.albumSort.key)
        }
        val artists = artistsMemo.get(library to input.artistSort) {
            artistSections(library, sortArtists(library.artists, input.artistSort, names), input.artistSort.key)
        }
        val favorites = favoritesMemo.get(Triple(library, hearted, input.favoriteSort)) {
            favoriteSections(library, sortFavorites(library.tracks, hearted, input.favoriteSort, names, titles), input.favoriteSort.key)
        }
        return derivedWithoutSongs(input).copy(
            library = library,
            tracks = songs.items,
            albums = albums.items,
            artists = artists.items,
            favorites = favorites.items,
            favoriteSongs = hearted,
            songSections = songs,
            albumSections = albums,
            artistSections = artists,
            favoriteSections = favorites,
        )
    }

    /**
     * Remembers the last value [compute] returned and returns it again while the key is equal
     * (lists and libraries compare by identity first, so unchanged inputs are cheap to check).
     *
     * A newer input cancels [derive] (a scan reports progress many times a second), but sorting
     * can't stop halfway. So a computation that started always finishes and is remembered: the
     * next [derive] reuses it instead of starting over, and a sort chosen mid-scan still shows.
     */
    private class Memo<K, V> {
        // Written on a background thread; [derive] runs one call at a time ([mapLatest] waits for
        // a cancelled call to finish), so reads always see the latest write.
        @Volatile private var last: Pair<K, V>? = null

        suspend fun get(key: K, compute: () -> V): V {
            last?.let { (lastKey, value) -> if (key == lastKey) return value }
            currentCoroutineContext().ensureActive()
            return withContext(Dispatchers.Default + NonCancellable) {
                compute().also { last = key to it }
            }
        }
    }

    companion object {
        /**
         * Creates the view model from the [Application] in its creation extras. Extension point:
         * a dependency-injection setup would provide `sourceFor` (and more) here.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { LibraryViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }

        private const val TAG = "LibraryViewModel"

        /** How long the app must be off the screen to count as gone. */
        private const val AWAY_MS = 5_000L

        /** How long nothing may change in the folder before it is looked at, and the longest wait for that. */
        private const val QUIET_MS = 1_500L
        private const val MAX_WAIT_MS = 10_000L

        /** The pause after looking at the folder for nothing. It doubles each time, up to the second one. */
        private const val MIN_REST_MS = 2_000L
        private const val MAX_REST_MS = 60_000L

        private fun keepReadAccess(application: Application, folder: Uri): Boolean = try {
            application.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "No persistable access to $folder", e)
            false
        }

        /** The "Music" folder on the device's primary shared storage. */
        private val DEFAULT_PICKER_START: Uri =
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")

        /** [input]'s scan status and sort orders, with no songs yet. */
        private fun derivedWithoutSongs(input: Input) = LibraryUiState(
            folderName = input.folderName,
            songSort = input.songSort,
            albumSort = input.albumSort,
            artistSort = input.artistSort,
            favoriteSort = input.favoriteSort,
            isLoading = input.isLoading,
            isRefreshing = input.isRefreshing,
            scanProgress = input.scanProgress,
            error = input.error,
        )

        private fun ScanProgress?.coerceAtLeastDone(next: ScanProgress): ScanProgress =
            if (this != null && total == next.total && done > next.done) this else next
    }
}
