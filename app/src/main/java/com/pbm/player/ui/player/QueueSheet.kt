package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pbm.player.R
import com.pbm.player.data.ArtworkSource
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.components.Artwork
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class QueueGroup(val key: String) {
    History("history"), Manual("manual"), Context("context");

    fun entries(state: PlayerUiState): List<QueueEntry> = when (this) {
        History -> state.playbackHistory
        Manual -> state.queued
        Context -> state.upcomingContext
    }

    fun rowKey(entryId: String) = "$key:$entryId"
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun QueueSheet(state: PlayerUiState, actions: PlayerActions, onDismiss: () -> Unit) {
    val currentIndex = if (state.playbackHistory.isEmpty()) 0 else state.playbackHistory.size + 1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (state.hasTrack) currentIndex else 0)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var draggingId by remember { mutableStateOf<String?>(null) }
    var draggingGroup by remember { mutableStateOf<QueueGroup?>(null) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var grabOffset by remember { mutableFloatStateOf(0f) }
    var lastTarget by remember { mutableStateOf<String?>(null) }
    var dragStartRows by remember { mutableStateOf(emptyList<QueueEntry>()) }
    val optimisticRows = remember { mutableStateMapOf<QueueGroup, List<QueueEntry>>() }
    var removingIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var requestedEntry by remember { mutableStateOf<QueueEntry?>(null) }

    fun clickEntry(entry: QueueEntry) {
        if (selectedIds.isEmpty()) {
            requestedEntry = entry
            actions.skipToQueueEntry(entry.entryId)
        } else {
            selectedIds = if (entry.entryId in selectedIds) selectedIds - entry.entryId else selectedIds + entry.entryId
        }
    }

    fun removeWithAnimation(ids: Set<String>, remove: () -> Unit) {
        removingIds = removingIds + ids
        selectedIds = emptySet()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(QUEUE_REMOVE_ANIMATION_MS)
            } finally {
                remove()
            }
        }
    }

    fun updateDragTarget() {
        val group = draggingGroup ?: return
        val id = draggingId ?: return
        val prefix = "${group.key}:"
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.key.toString().startsWith(prefix) &&
                pointerY >= item.offset && pointerY < item.offset + item.size
        }?.key?.toString()?.removePrefix(prefix)
        if (target == null || target == id) {
            lastTarget = null
        } else if (target != lastTarget) {
            lastTarget = target
            optimisticRows[group]?.let { optimisticRows[group] = it.moveEntry(id, target) }
        }
    }
    val onDragStart: (QueueGroup, String, Float) -> Unit = { group, id, localY ->
        val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == group.rowKey(id) }
        if (row != null) {
            draggingId = id
            draggingGroup = group
            dragStartRows = optimisticRows[group] ?: group.entries(state)
            optimisticRows[group] = dragStartRows
            pointerY = row.offset + localY
            grabOffset = localY
            lastTarget = null
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val onDrag: (QueueGroup, String, Float) -> Unit = { group, id, delta ->
        if (draggingId == id && draggingGroup == group) {
            pointerY += delta
            updateDragTarget()
        }
    }
    val onDragEnd: (Boolean) -> Unit = { commit ->
        val group = draggingGroup
        val source = draggingId
        if (group != null && source != null) {
            val destinationIndex = optimisticRows[group]?.indexOfFirst { it.entryId == source } ?: -1
            val destination = dragStartRows.getOrNull(destinationIndex)?.entryId
            if (commit && destination != null && source != destination) {
                when (group) {
                    QueueGroup.History -> actions.moveHistory(source, destination)
                    QueueGroup.Manual -> actions.moveQueued(source, destination)
                    QueueGroup.Context -> actions.moveContext(source, destination)
                }
            } else {
                optimisticRows[group] = dragStartRows
            }
        }
        draggingId = null
        draggingGroup = null
        dragStartRows = emptyList()
        lastTarget = null
    }

    LaunchedEffect(state.playbackHistory, state.queued, state.upcomingContext) {
        if (removingIds.isNotEmpty() || selectedIds.isNotEmpty()) {
            val present = mutableSetOf<String>()
            for (group in QueueGroup.entries) group.entries(state).mapTo(present) { it.entryId }
            removingIds = removingIds intersect present
            selectedIds = selectedIds intersect present
        }
    }
    for (group in QueueGroup.entries) {
        val actual = group.entries(state)
        val expected = optimisticRows[group]
        val isDragging = draggingGroup == group
        LaunchedEffect(actual, expected, isDragging) {
            if (expected != null && !isDragging) {
                if (actual != expected) delay(1_000)
                optimisticRows.remove(group)
            }
        }
    }
    LaunchedEffect(state.currentEntryId) {
        draggingId = null
        draggingGroup = null
        dragStartRows = emptyList()
        optimisticRows.clear()
    }
    LaunchedEffect(requestedEntry, state.currentEntryId) {
        val target = requestedEntry ?: return@LaunchedEffect
        val active = state.currentEntryId
        if (active != null && (active == target.entryId || active == target.originalEntryId)) {
            listState.scrollToItem(currentIndex)
        } else {
            delay(1_500)
        }
        requestedEntry = null
    }
    LaunchedEffect(draggingId) {
        val edge = with(density) { 64.dp.toPx() }
        while (draggingId != null) {
            val info = listState.layoutInfo
            val scroll = when {
                pointerY < info.viewportStartOffset + edge -> -((info.viewportStartOffset + edge - pointerY) * 0.18f).coerceAtMost(18f)
                pointerY > info.viewportEndOffset - edge -> ((pointerY - (info.viewportEndOffset - edge)) * 0.18f).coerceAtMost(18f)
                else -> 0f
            }
            if (scroll != 0f && listState.scrollBy(scroll) != 0f) updateDragTarget()
            withFrameNanos { }
        }
    }

    val selecting = selectedIds.isNotEmpty()
    fun LazyListScope.editableRows(group: QueueGroup) {
        items(optimisticRows[group] ?: group.entries(state), key = { group.rowKey(it.entryId) }) { entry ->
            val id = entry.entryId
            val isDragging = draggingId == id && draggingGroup == group
            QueueRow(
                entry = entry,
                itemModifier = Modifier.zIndex(if (isDragging) 1f else 0f).animateItem(
                    placementSpec = spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy),
                ),
                display = if (group == QueueGroup.History) QueueRowDisplay.History else QueueRowDisplay.Upcoming,
                isDragging = isDragging,
                dragOffsetY = {
                    val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == group.rowKey(id) }
                    if (row != null) pointerY - row.offset - grabOffset else 0f
                },
                isRemoving = id in removingIds,
                isSelected = (id in selectedIds).takeIf { selecting },
                onClick = { clickEntry(entry) },
                onLongClick = { selectedIds = selectedIds + id },
            ) {
                if (!selecting) {
                    QueueDragHandle(id, group, onDragStart, onDrag, onDragEnd)
                    IconButton(
                        onClick = { removeWithAnimation(setOf(id)) { actions.removeQueueEntries(setOf(id)) } },
                        enabled = id !in removingIds,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.queue_remove))
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (selecting) 4.dp else 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                IconButton(onClick = { selectedIds = emptySet() }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.queue_cancel_selection))
                }
                Text(
                    pluralStringResource(R.plurals.queue_selected_count, selectedIds.size, selectedIds.size),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = {
                    actions.moveQueueEntriesToEnd(selectedIds)
                    selectedIds = emptySet()
                }) { Text(stringResource(R.string.queue_move_to_end)) }
                TextButton(onClick = {
                    val ids = selectedIds
                    removeWithAnimation(ids) { actions.removeQueueEntries(ids) }
                }) { Text(stringResource(R.string.queue_remove_selected)) }
            } else {
                Text(stringResource(R.string.queue_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(
                    onClick = {
                        val ids = (state.playbackHistory + state.queued).mapTo(mutableSetOf()) { it.entryId }
                        removeWithAnimation(ids, actions::clearQueue)
                    },
                    enabled = (state.playbackHistory.isNotEmpty() || state.queued.isNotEmpty()) && removingIds.isEmpty(),
                ) { Text(stringResource(R.string.queue_clear)) }
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).testTag(QUEUE_LIST_TAG),
        ) {
            if (state.playbackHistory.isNotEmpty()) {
                item(key = "history_header") { QueueSectionHeader(stringResource(R.string.queue_history)) }
                editableRows(QueueGroup.History)
            }
            val currentTrackId = state.currentTrackId
            if (currentTrackId != null) {
                item(key = "current_header") { QueueSectionHeader(stringResource(R.string.player_now_playing)) }
                item(key = "current") {
                    QueueRow(
                        entry = QueueEntry(
                            entryId = state.currentEntryId ?: currentTrackId,
                            trackId = currentTrackId,
                            title = state.title ?: stringResource(R.string.player_unknown_title),
                            artist = state.artist,
                            artwork = state.currentArtwork ?: state.artworkUri?.let(ArtworkSource::ImageFile),
                        ),
                        itemModifier = Modifier.animateItem(),
                        display = QueueRowDisplay.Current,
                    )
                }
            }
            item(key = "manual_header") { QueueSectionHeader(stringResource(R.string.queue_up_next)) }
            if (state.queued.isEmpty()) item(key = "empty") {
                Text(stringResource(R.string.queue_empty), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            editableRows(QueueGroup.Manual)
            if (state.upcomingContext.isNotEmpty()) {
                item(key = "context_header") {
                    QueueSectionHeader(stringResource(R.string.queue_from_context, state.upcomingContextName ?: stringResource(R.string.library_tab_songs)))
                }
                editableRows(QueueGroup.Context)
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(title: String) {
    Text(
        title,
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

private enum class QueueRowDisplay { Upcoming, Current, History }

@Composable
private fun QueueRow(
    entry: QueueEntry,
    itemModifier: Modifier,
    display: QueueRowDisplay = QueueRowDisplay.Upcoming,
    isDragging: Boolean = false,
    dragOffsetY: () -> Float = { 0f },
    isRemoving: Boolean = false,
    isSelected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val currentLabel = stringResource(R.string.player_now_playing)
    val clickLabel = stringResource(when (isSelected) {
        true -> R.string.queue_deselect_song
        false -> R.string.queue_select_song
        null -> R.string.queue_play_song
    })
    val selectLabel = stringResource(R.string.queue_select_song)
    val titleColor = when (display) {
        QueueRowDisplay.Upcoming -> colors.onSurface
        QueueRowDisplay.Current -> colors.onPrimaryContainer
        QueueRowDisplay.History -> colors.onSurfaceVariant
    }
    AnimatedVisibility(
        visible = !isRemoving,
        modifier = itemModifier.fillMaxWidth(),
        enter = fadeIn(tween(120)),
        exit = slideOutHorizontally(tween(220)) { it } + shrinkVertically(tween(220)) + fadeOut(tween(160)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = if (isDragging) dragOffsetY() else 0f
                    scaleX = if (isDragging) 1.015f else 1f
                    scaleY = scaleX
                    shadowElevation = if (isDragging) 8.dp.toPx() else 0f
                }
                .then(when {
                    display == QueueRowDisplay.Current -> Modifier
                        .background(colors.primaryContainer)
                        .semantics(mergeDescendants = true) { stateDescription = currentLabel }
                    isSelected == true -> Modifier.background(colors.secondaryContainer)
                    isDragging -> Modifier.background(colors.surfaceContainerHigh)
                    else -> Modifier
                })
                .then(if (isSelected != null) Modifier.semantics { selected = isSelected } else Modifier)
                .then(
                    if (onClick != null) Modifier.combinedClickable(
                        enabled = !isRemoving,
                        onClickLabel = clickLabel,
                        onLongClickLabel = selectLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    ) else Modifier,
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                model = entry.artwork,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer { alpha = if (display == QueueRowDisplay.History) 0.6f else 1f }
                    .clip(RoundedCornerShape(6.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = titleColor)
                entry.artist?.let {
                    Text(
                        it,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (display == QueueRowDisplay.Current) titleColor else colors.onSurfaceVariant,
                    )
                }
            }
            if (isSelected == true) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.padding(horizontal = 12.dp))
            }
            actions()
        }
    }
}

@Composable
private fun QueueDragHandle(
    entryId: String,
    group: QueueGroup,
    onDragStart: (QueueGroup, String, Float) -> Unit,
    onDrag: (QueueGroup, String, Float) -> Unit,
    onDragEnd: (Boolean) -> Unit,
) {
    val viewConfiguration = LocalViewConfiguration.current
    val dragViewConfiguration = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val longPressTimeoutMillis = QUEUE_DRAG_START_DELAY_MS
        }
    }
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    CompositionLocalProvider(LocalViewConfiguration provides dragViewConfiguration) {
        IconButton(
            onClick = {},
            modifier = Modifier.pointerInput(entryId, group) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { latestOnDragStart(group, entryId, it.y) },
                    onDrag = { change, amount ->
                        change.consume()
                        latestOnDrag(group, entryId, amount.y)
                    },
                    onDragEnd = { latestOnDragEnd(true) },
                    onDragCancel = { latestOnDragEnd(false) },
                )
            },
        ) {
            Icon(Icons.Rounded.DragHandle, contentDescription = stringResource(R.string.queue_reorder))
        }
    }
}

internal const val QUEUE_LIST_TAG = "queueList"
private const val QUEUE_REMOVE_ANIMATION_MS = 230L
private const val QUEUE_DRAG_START_DELAY_MS = 100L

private fun List<QueueEntry>.moveEntry(sourceId: String, destinationId: String): List<QueueEntry> {
    val sourceIndex = indexOfFirst { it.entryId == sourceId }
    val destinationIndex = indexOfFirst { it.entryId == destinationId }
    if (sourceIndex < 0 || destinationIndex < 0 || sourceIndex == destinationIndex) return this
    return toMutableList().apply { add(destinationIndex, removeAt(sourceIndex)) }
}
