package com.pbm.player.ui.library

import com.pbm.player.data.ScanProgress
import com.pbm.player.data.Track

/**
 * What the library screen renders.
 *
 * Extension point: sorting, filtering or grouping would add fields here (for example a sort
 * order) and derive [tracks] in the view model; the screen keeps rendering a plain list.
 */
data class LibraryUiState(
    /** Display name of the chosen music folder; null until the user picks one. */
    val folderName: String? = null,
    val tracks: List<Track> = emptyList(),
    /** True while scanning with nothing to show yet. */
    val isLoading: Boolean = false,
    /** True while scanning again with [tracks] (possibly from the cache) still on screen. */
    val isRefreshing: Boolean = false,
    /** Progress of the running scan, once the number of files is known. */
    val scanProgress: ScanProgress? = null,
    /** Human-readable error from the last scan, if it failed. */
    val errorMessage: String? = null,
)
