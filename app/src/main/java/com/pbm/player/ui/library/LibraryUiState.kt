package com.pbm.player.ui.library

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
    val isLoading: Boolean = false,
    /** Human-readable error from the last scan, if it failed. */
    val errorMessage: String? = null,
)
