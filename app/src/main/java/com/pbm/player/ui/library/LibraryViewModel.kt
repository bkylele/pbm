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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        val errorMessage: String? = null,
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

    init {
        preferences.folderUri?.let(::scan)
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
        // Newest hearts first, but titles from A to Z: another key starts in its usual direction.
        val changed = order.key != input.value.favoriteSort.key
        val usual = if (changed) order.copy(reversed = order.key == FavoriteSortKey.DateHearted) else order
        preferences.favoriteSort = usual
        input.update { it.copy(favoriteSort = usual) }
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
                    errorMessage = null,
                )
            }
            shownFolder = folder
            val source = sourceFor(folder)
            val thisScan = coroutineContext.job
            // What is on screen now (the cache, or the last scan): unchanged songs are reused
            // from it, and if nothing changed at all the cache isn't rewritten. After a scan that
            // found nothing (say a sync app was rewriting the folder), the cache still has the
            // songs: start from it, so their tags aren't all read again and they keep their dates.
            val previous = input.value
            val previousTracks = previous.tracks.ifEmpty { cache.load(folder)?.tracks.orEmpty() }
            try {
                val name = source.name() ?: folder.lastPathSegment
                input.update { it.copy(folderName = name) }
                val scanned = source.loadTracks(previousTracks) { progress ->
                    // Reported from worker threads, possibly late or out of order: ignore a
                    // cancelled scan and never move the progress backwards.
                    if (thisScan.isActive) {
                        input.update { it.copy(scanProgress = it.scanProgress.coerceAtLeastDone(progress)) }
                    }
                }
                // Thousands of songs at each launch: off the main thread.
                val tracks = withContext(Dispatchers.Default) {
                    // Ids must be unique (they key the list and the queue); a provider can list one
                    // document in several folders (e.g. cloud drives), so keep the first of each.
                    scanned.distinctBy { it.id }
                        // Songs seen before keep the date they joined the library.
                        .withDatesAddedFrom(previous = previousTracks, nowMs = System.currentTimeMillis())
                }
                input.update { it.copy(tracks = tracks, isLoading = false, isRefreshing = false, scanProgress = null) }
                // An empty result (e.g. an unmounted SD card) must not replace a good cache, and
                // an unchanged library needn't be written again. The cache holds the saved folder
                // only: a folder whose access couldn't be kept mustn't replace it.
                if (tracks.isNotEmpty()) favorites.relink(tracks)
                val savedFolder = folder == preferences.folderUri
                if (savedFolder && tracks.isNotEmpty() && (tracks != previousTracks || name != previous.folderName)) {
                    cache.save(folder, name, tracks)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A worker may fail while this scan is being cancelled; don't overwrite the new scan's state.
                ensureActive()
                Log.w(TAG, "Scanning $folder failed", e)
                // Readable messages for the screen; the details are in the log above.
                val message = getApplication<Application>().getString(
                    if (e is SecurityException) R.string.library_error_no_access else R.string.library_error_scan_failed,
                )
                input.update {
                    it.copy(
                        folderName = it.folderName ?: folder.lastPathSegment,
                        isLoading = false,
                        isRefreshing = false,
                        scanProgress = null,
                        errorMessage = message,
                    )
                }
            }
        }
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
    private class Memo<K, V : Any> {
        // Written on a background thread; [derive] runs one call at a time ([mapLatest] waits for
        // a cancelled call to finish), so reads always see the latest write.
        @Volatile private var key: Any? = NONE
        @Volatile private var value: V? = null

        suspend fun get(key: K, compute: () -> V): V {
            value?.let { if (key == this.key) return it }
            currentCoroutineContext().ensureActive()
            return withContext(Dispatchers.Default + NonCancellable) {
                compute().also {
                    this@Memo.key = key
                    value = it
                }
            }
        }

        private companion object {
            val NONE = Any()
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
            errorMessage = input.errorMessage,
        )

        private fun ScanProgress?.coerceAtLeastDone(next: ScanProgress): ScanProgress =
            if (this != null && total == next.total && done > next.done) this else next
    }
}
