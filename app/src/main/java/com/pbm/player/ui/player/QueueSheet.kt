package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.components.Artwork
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class QueueGroup(val key: String) { Manual("manual"), Context("context") }

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun QueueSheet(state: PlayerUiState, actions: PlayerActions, onDismiss: () -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var draggingId by remember { mutableStateOf<String?>(null) }
    var draggingGroup by remember { mutableStateOf<QueueGroup?>(null) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var grabOffset by remember { mutableFloatStateOf(0f) }
    var lastTarget by remember { mutableStateOf<String?>(null) }
    var finalTarget by remember { mutableStateOf<String?>(null) }
    var optimisticQueued by remember { mutableStateOf<List<QueueEntry>?>(null) }
    var optimisticContext by remember { mutableStateOf<List<QueueEntry>?>(null) }
    var removingIds by remember { mutableStateOf(emptySet<String>()) }

    val onDragStart: (QueueGroup, String, Float) -> Unit = { group, id, localY ->
        val key = "${group.key}:$id"
        val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (row != null) {
            draggingId = id
            draggingGroup = group
            when (group) {
                QueueGroup.Manual -> if (optimisticQueued == null) optimisticQueued = state.queued
                QueueGroup.Context -> if (optimisticContext == null) optimisticContext = state.upcomingContext
            }
            pointerY = row.offset + localY
            grabOffset = localY
            lastTarget = null
            finalTarget = null
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val onDrag: (QueueGroup, String, Float) -> Unit = { group, id, delta ->
        if (draggingId == id && draggingGroup == group) {
            pointerY += delta
            val items = listState.layoutInfo.visibleItemsInfo
            val target = items.firstOrNull { item ->
                item.key.toString().startsWith("${group.key}:") &&
                    pointerY >= item.offset && pointerY < item.offset + item.size
            }?.key?.toString()?.removePrefix("${group.key}:")
            if (target == null || target == id) {
                lastTarget = null
            } else if (target != lastTarget) {
                lastTarget = target
                when (group) {
                    QueueGroup.Manual -> optimisticQueued = optimisticQueued?.moveEntry(id, target)
                    QueueGroup.Context -> optimisticContext = optimisticContext?.moveEntry(id, target)
                }
                finalTarget = target
            }

        }
    }
    val onDragEnd = {
        val source = draggingId
        val destination = finalTarget
        when (draggingGroup) {
            QueueGroup.Manual -> if (source != null && destination != null) actions.moveQueued(source, destination)
            QueueGroup.Context -> if (source != null && destination != null) actions.moveContext(source, destination)
            null -> Unit
        }
        draggingId = null
        draggingGroup = null
        lastTarget = null
        finalTarget = null
    }

    LaunchedEffect(state.queued.map { it.entryId }) {
        val present = state.queued.mapTo(mutableSetOf()) { it.entryId }
        removingIds = removingIds intersect present
        if (draggingGroup != QueueGroup.Manual && optimisticQueued?.map { it.entryId } == state.queued.map { it.entryId }) optimisticQueued = null
    }
    LaunchedEffect(state.upcomingContext.map { it.entryId }) {
        if (draggingGroup != QueueGroup.Context && optimisticContext?.map { it.entryId } == state.upcomingContext.map { it.entryId }) optimisticContext = null
    }
    LaunchedEffect(draggingId, optimisticQueued?.map { it.entryId }) {
        val expected = optimisticQueued?.map { it.entryId }
        if (draggingId == null && expected != null) {
            delay(1_000)
            if (draggingId == null && optimisticQueued?.map { it.entryId } == expected) optimisticQueued = null
        }
    }
    LaunchedEffect(draggingId, optimisticContext?.map { it.entryId }) {
        val expected = optimisticContext?.map { it.entryId }
        if (draggingId == null && expected != null) {
            delay(1_000)
            if (draggingId == null && optimisticContext?.map { it.entryId } == expected) optimisticContext = null
        }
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
            if (scroll != 0f) listState.scrollBy(scroll)
            withFrameNanos { }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.queue_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(
                        onClick = {
                            if (state.queued.isNotEmpty()) {
                                removingIds = removingIds + state.queued.map { it.entryId }
                                scope.launch {
                                    delay(QUEUE_REMOVE_ANIMATION_MS)
                                    actions.clearQueue()
                                }
                            }
                        },
                        enabled = state.queued.isNotEmpty() && removingIds.isEmpty(),
                    ) { Text(stringResource(R.string.queue_clear)) }
                }
            }
            item(key = "manual_header") {
                Text(stringResource(R.string.queue_up_next), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (state.queued.isEmpty()) item(key = "empty") {
                Text(stringResource(R.string.queue_empty), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(optimisticQueued ?: state.queued, key = { _, entry -> "manual:${entry.entryId}" }) { _, entry ->
                val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "manual:${entry.entryId}" }
                val isDragging = draggingId == entry.entryId && draggingGroup == QueueGroup.Manual
                val offsetY = if (isDragging && itemInfo != null) pointerY - itemInfo.offset - grabOffset else 0f
                QueueRow(
                    entry = entry,
                    group = QueueGroup.Manual,
                    itemModifier = Modifier.animateItem(placementSpec = spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)),
                    isDragging = isDragging,
                    dragOffsetY = offsetY,
                    isRemoving = entry.entryId in removingIds,
                    onDragStart = onDragStart,
                    onDrag = onDrag,
                    onDragEnd = onDragEnd,
                    onRemove = {
                        if (entry.entryId !in removingIds) {
                            removingIds = removingIds + entry.entryId
                            scope.launch {
                                delay(QUEUE_REMOVE_ANIMATION_MS)
                                actions.removeQueued(entry.entryId)
                            }
                        }
                    },
                )
            }
            if (state.upcomingContext.isNotEmpty()) {
                item(key = "context_header") {
                    Text(stringResource(R.string.queue_from_context, state.upcomingContextName ?: stringResource(R.string.library_tab_songs)), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                itemsIndexed(optimisticContext ?: state.upcomingContext, key = { _, entry -> "context:${entry.entryId}" }) { _, entry ->
                    val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "context:${entry.entryId}" }
                    val isDragging = draggingId == entry.entryId && draggingGroup == QueueGroup.Context
                    val offsetY = if (isDragging && itemInfo != null) pointerY - itemInfo.offset - grabOffset else 0f
                    QueueRow(
                        entry = entry,
                        group = QueueGroup.Context,
                        itemModifier = Modifier.animateItem(placementSpec = spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)),
                        isDragging = isDragging,
                        dragOffsetY = offsetY,
                        isRemoving = false,
                        onDragStart = onDragStart,
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    group: QueueGroup,
    itemModifier: Modifier,
    isDragging: Boolean,
    dragOffsetY: Float,
    isRemoving: Boolean,
    onDragStart: (QueueGroup, String, Float) -> Unit,
    onDrag: (QueueGroup, String, Float) -> Unit,
    onDragEnd: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val viewConfiguration = LocalViewConfiguration.current
    val dragViewConfiguration = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val longPressTimeoutMillis = QUEUE_DRAG_START_DELAY_MS
        }
    }
    val latestOnDragStart by androidx.compose.runtime.rememberUpdatedState(onDragStart)
    val latestOnDrag by androidx.compose.runtime.rememberUpdatedState(onDrag)
    val latestOnDragEnd by androidx.compose.runtime.rememberUpdatedState(onDragEnd)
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
                    translationY = dragOffsetY
                    scaleX = if (isDragging) 1.015f else 1f
                    scaleY = scaleX
                    shadowElevation = if (isDragging) 8.dp.toPx() else 0f
                }
                .zIndex(if (isDragging) 1f else 0f)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                model = entry.artwork,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                entry.artist?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            CompositionLocalProvider(LocalViewConfiguration provides dragViewConfiguration) {
                IconButton(
                    onClick = {},
                    modifier = Modifier.pointerInput(entry.entryId, group) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { latestOnDragStart(group, entry.entryId, it.y) },
                            onDrag = { change, amount ->
                                change.consume()
                                latestOnDrag(group, entry.entryId, amount.y)
                            },
                            onDragEnd = { latestOnDragEnd() },
                            onDragCancel = { latestOnDragEnd() },
                        )
                    },
                ) {
                    Icon(Icons.Rounded.DragHandle, contentDescription = stringResource(R.string.queue_reorder))
                }
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, enabled = !isRemoving) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.queue_remove))
                }
            }
        }
    }
}

private const val QUEUE_REMOVE_ANIMATION_MS = 230L
private const val QUEUE_DRAG_START_DELAY_MS = 100L

private fun List<QueueEntry>.moveEntry(sourceId: String, destinationId: String): List<QueueEntry> {
    val sourceIndex = indexOfFirst { it.entryId == sourceId }
    val destinationIndex = indexOfFirst { it.entryId == destinationId }
    if (sourceIndex < 0 || destinationIndex < 0 || sourceIndex == destinationIndex) return this
    return toMutableList().apply { add(destinationIndex, removeAt(sourceIndex)) }
}
