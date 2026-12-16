package com.pbm.player.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

internal class DetailTrackSelection(private val tracks: List<Track>) {
    var selectedIds by mutableStateOf(emptySet<String>())
        private set

    val isActive: Boolean get() = selectedIds.isNotEmpty()

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun clear() {
        selectedIds = emptySet()
    }

    fun applyToTracks(action: (List<Track>) -> Unit) {
        action(tracks.filter { it.id in selectedIds })
        clear()
    }
}
