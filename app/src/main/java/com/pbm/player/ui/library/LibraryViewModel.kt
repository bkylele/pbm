package com.pbm.player.ui.library

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pbm.player.data.FolderTrackSource
import com.pbm.player.data.LibraryPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Holds the music folder the user picked and the tracks scanned from it.
 *
 * Extension point: sorting/filtering would transform the scanned list before it reaches
 * [LibraryUiState.tracks]; another [com.pbm.player.data.TrackSource] can replace
 * [FolderTrackSource] in [scan].
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = LibraryPreferences(application)
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var scanJob: Job? = null

    init {
        preferences.folderUri?.let { scan(it) }
    }

    /** Called with the tree uri returned by the system folder picker. */
    fun onFolderSelected(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val previous = preferences.folderUri
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (previous != null && previous != uri) {
            try {
                resolver.releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The old grant is already gone; nothing to release.
            }
        }
        preferences.folderUri = uri
        scan(uri)
    }

    /** Scans the current folder again (for example after files were added). */
    fun rescan() {
        preferences.folderUri?.let { scan(it) }
    }

    private fun scan(folder: Uri) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val source = FolderTrackSource(getApplication(), folder)
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val name = source.folderName()
                _state.update { it.copy(folderName = name ?: folder.lastPathSegment) }
                val tracks = source.loadTracks()
                _state.update { it.copy(tracks = tracks, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        folderName = it.folderName ?: folder.lastPathSegment,
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: e.javaClass.simpleName,
                    )
                }
            }
        }
    }
}
