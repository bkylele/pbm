package com.pbm.player.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.pbm.player.R
import com.pbm.player.data.Track

@Composable
internal fun LibrarySelectionTitle(count: Int) {
    Text(pluralStringResource(R.plurals.library_selection_count, count, count))
}

@Composable
internal fun LibrarySelectionActions(onQueue: () -> Unit, onPlay: () -> Unit, onClear: () -> Unit) {
    TextButton(onClick = onQueue) { Text(stringResource(R.string.library_queue_selected)) }
    TextButton(onClick = onPlay) { Text(stringResource(R.string.library_play_selected)) }
    IconButton(onClick = onClear) { Icon(Icons.Rounded.Close, stringResource(R.string.library_clear_selection)) }
}

/** Saves a set of selected ids as a list. */
internal val SelectedIdsSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * The songs selected on an album or artist page, by id; see [rememberDetailTrackSelection].
 * [applyToTracks] hands them over in the page's order.
 */
internal class DetailTrackSelection(selectedIds: Set<String> = emptySet()) {
    var selectedIds by mutableStateOf(selectedIds)
        private set

    /** The page's songs, in page order. */
    var tracks: List<Track> = emptyList()

    val isActive: Boolean get() = selectedIds.isNotEmpty()

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun clear() {
        selectedIds = emptySet()
    }

    /** Drops the songs that are no longer among [tracks] (e.g. after a rescan). */
    fun retainOnly(tracks: List<Track>) {
        if (selectedIds.isEmpty()) return
        val ids = tracks.mapTo(HashSet()) { it.id }
        if (!ids.containsAll(selectedIds)) selectedIds = selectedIds.filterTo(LinkedHashSet(), ids::contains)
    }

    fun applyToTracks(action: (List<Track>) -> Unit) {
        action(tracks.filter { it.id in selectedIds })
        clear()
    }

    companion object {
        val Saver = listSaver<DetailTrackSelection, String>(
            save = { it.selectedIds.toList() },
            restore = { DetailTrackSelection(it.toSet()) },
        )
    }
}

/**
 * The song selection of a page showing [tracks]. Saved, so it survives rotation, folding, and a
 * trip to Now Playing and back. Not reset when [tracks] change: they are null while the library
 * loads (after Android recreated the app), and a rescan only drops the songs that are gone.
 */
@Composable
internal fun rememberDetailTrackSelection(tracks: List<Track>?, loading: Boolean): DetailTrackSelection {
    val selection = rememberSaveable(saver = DetailTrackSelection.Saver) { DetailTrackSelection() }
    SideEffect { selection.tracks = tracks.orEmpty() }
    LaunchedEffect(tracks, loading) {
        if (!loading) selection.retainOnly(tracks.orEmpty())
    }
    return selection
}
