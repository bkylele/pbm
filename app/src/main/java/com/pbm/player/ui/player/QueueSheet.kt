package com.pbm.player.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun QueueSheet(state: PlayerUiState, actions: PlayerActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            item { Text(stringResource(R.string.queue_title), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.headlineSmall) }
            item { Text(stringResource(R.string.queue_up_next), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            if (state.queued.isEmpty()) item { Text(stringResource(R.string.queue_empty), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(state.queued, key = { _, entry -> entry.entryId }) { index, entry ->
                QueueRow(entry, canMoveUp = index > 0, canMoveDown = index < state.queued.lastIndex,
                    onMoveUp = { actions.moveQueued(entry.entryId, state.queued[index - 1].entryId) },
                    onMoveDown = { actions.moveQueued(entry.entryId, state.queued[index + 1].entryId) },
                    onRemove = { actions.removeQueued(entry.entryId) })
            }
            if (state.upcomingContext.isNotEmpty()) {
                item { Text(stringResource(R.string.queue_from_context), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                itemsIndexed(state.upcomingContext, key = { _, entry -> entry.entryId }) { index, entry ->
                    QueueRow(
                        entry,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.upcomingContext.lastIndex,
                        onMoveUp = { actions.moveContext(entry.entryId, state.upcomingContext[index - 1].entryId) },
                        onMoveDown = { actions.moveContext(entry.entryId, state.upcomingContext[index + 1].entryId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onRemove: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            entry.artist?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (canMoveUp || canMoveDown) {
            IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.queue_move_up)) }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.queue_move_down)) }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, stringResource(R.string.queue_remove)) }
        }
    }
}
