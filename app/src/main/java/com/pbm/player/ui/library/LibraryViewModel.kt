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
import com.pbm.player.R
import com.pbm.player.data.FolderTrackSource
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.TrackCache
import com.pbm.player.data.TrackSource
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Holds the music folder the user picked and the tracks scanned from it.
 *
 * Extension point: sorting/filtering would transform the scanned list before it reaches
 * [LibraryUiState.tracks]; another [TrackSource] can replace [FolderTrackSource] through
 * [sourceFor].
 */
class LibraryViewModel(
    application: Application,
    /** Creates the [TrackSource] for a picked folder. Swap it to read music from elsewhere. */
    private val sourceFor: (folder: Uri) -> TrackSource,
) : AndroidViewModel(application) {

    /** The constructor Android's default view model factory uses: folders on the device. */
    constructor(application: Application) : this(application, { folder -> FolderTrackSource(application, folder) })

    private val preferences = LibraryPreferences(application)
    private val cache = TrackCache(application)
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var scanJob: Job? = null

    /** The folder whose tracks [state] currently shows. */
    private var shownFolder: Uri? = null

    init {
        preferences.folderUri?.let { folder ->
            // Show "loading" right away instead of the no-folder screen while the cache is read.
            _state.value = LibraryUiState(isLoading = true)
            scan(folder)
        }
    }

    /** Called with the tree uri returned by the system folder picker. */
    fun onFolderSelected(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val persisted = try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (e: SecurityException) {
            // Some providers don't offer lasting access; the folder still works until the app closes.
            Log.w(TAG, "No persistable access to $uri", e)
            false
        }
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
            if (folder != shownFolder) {
                val cached = cache.load(folder)
                shownFolder = folder
                _state.value = LibraryUiState(folderName = cached?.folderName, tracks = cached?.tracks.orEmpty())
            }
            _state.update {
                it.copy(
                    isLoading = it.tracks.isEmpty(),
                    isRefreshing = it.tracks.isNotEmpty(),
                    scanProgress = null,
                    errorMessage = null,
                )
            }
            val source = sourceFor(folder)
            val thisScan = coroutineContext.job
            try {
                val name = source.name() ?: folder.lastPathSegment
                _state.update { it.copy(folderName = name) }
                // Ids must be unique (they key the list and the queue); a provider can list one
                // document in several folders (e.g. cloud drives), so keep the first of each.
                val tracks = source.loadTracks { progress ->
                    // Reported from worker threads, possibly late or out of order: ignore a
                    // cancelled scan and never move the progress backwards.
                    if (thisScan.isActive) {
                        _state.update { it.copy(scanProgress = it.scanProgress.coerceAtLeastDone(progress)) }
                    }
                }.distinctBy { it.id }
                _state.update { it.copy(tracks = tracks, isLoading = false, isRefreshing = false, scanProgress = null) }
                // An empty result (e.g. an unmounted SD card) must not replace a good cache.
                if (tracks.isNotEmpty()) cache.save(folder, name, tracks)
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
                _state.update {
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

    companion object {
        /**
         * Creates the view model from the [Application] in its creation extras. Extension point:
         * a dependency-injection setup would provide `sourceFor` (and more) here.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { LibraryViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }

        private const val TAG = "LibraryViewModel"

        /** The "Music" folder on the device's primary shared storage. */
        private val DEFAULT_PICKER_START: Uri =
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")

        private fun ScanProgress?.coerceAtLeastDone(next: ScanProgress): ScanProgress =
            if (this != null && total == next.total && done > next.done) this else next
    }
}
