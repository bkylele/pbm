package com.pbm.player.ui.player

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pbm.player.R
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.QueueSection
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.library.SwipeableTrackRow
import com.pbm.player.ui.library.rememberIdSelection
import com.pbm.player.ui.library.swipeAccessibilityActions
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun QueueSection.entries(state: PlayerUiState): List<QueueEntry> = when (this) {
    QueueSection.Played -> state.playbackHistory
    QueueSection.UpNext -> state.queued
    QueueSection.Playlist -> state.upcomingContext
}

private data class QueueDrop(val section: QueueSection, val anchor: String?, val after: Boolean)

private data class QueueDrag(
    val id: String,
    val origin: QueueSection,
    val base: Map<QueueSection, List<QueueEntry>>,
    val grabOffset: Float,
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun QueueSheet(
    state: PlayerUiState,
    actions: PlayerActions,
    gestures: PlayerGestures = PlayerGestures(),
    embedded: Boolean = false,
    onRowGesture: (QueueEntry, PlayerGestureAction) -> Unit = { _, _ -> },
    /** Background of an embedded queue; transparent lets the screen behind it show (unfolded pane). */
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    /** Buttons after "Clear" in the header, while no rows are selected. */
    headerActions: @Composable RowScope.() -> Unit = {},
    /** Closes the queue. Null for a queue that is part of the screen (the unfolded player's pane). */
    onDismiss: (() -> Unit)?,
) {
    val currentIndex = state.playbackHistory.size + 1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (state.hasTrack) currentIndex else 0)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val handles = remember { mutableMapOf<String, LayoutCoordinates>() }
    val listCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var drag by remember { mutableStateOf<QueueDrag?>(null) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var drop by remember { mutableStateOf<QueueDrop?>(null) }
    var canDrop by remember { mutableStateOf(false) }
    var optimisticRows by remember { mutableStateOf<Map<QueueSection, List<QueueEntry>>?>(null) }
    val actualRows = remember(state.playbackHistory, state.queued, state.upcomingContext) {
        QueueSection.entries.associateWith { it.entries(state) }
    }
    fun rows(section: QueueSection) = (optimisticRows ?: actualRows).getValue(section)
    var removingIds by remember { mutableStateOf(emptySet<String>()) }
    val selection = rememberIdSelection()
    val selectedIds = selection.selectedIds
    var requestedEntry by remember { mutableStateOf<QueueEntry?>(null) }
    val currentPlace = remember(listState, state.hasTrack) {
        derivedStateOf { if (state.hasTrack) listState.layoutInfo.currentSongPlace(CURRENT_ROW_KEY) else CurrentSongPlace.OnScreen }
    }

    fun clickEntry(entry: QueueEntry) {
        if (!selection.isActive) {
            requestedEntry = entry
            actions.skipToQueueEntry(entry.entryId)
        } else {
            selection.toggle(entry.entryId)
        }
    }

    fun removeWithAnimation(ids: Set<String>, remove: () -> Unit) {
        removingIds = removingIds + ids
        selection.clear()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                delay(QUEUE_REMOVE_ANIMATION_MS)
            } finally {
                remove()
            }
        }
    }

    fun reorderRows(reordered: Map<QueueSection, List<QueueEntry>>) {
        // A LazyColumn keeps its first visible row in place by key: moving that row, or one across
        // it, would scroll the list along and slide the next row under the finger.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        optimisticRows = reordered
    }

    /** [keepScroll] is false when the player changed the rows too: then the list should follow its rows. */
    fun updateDragTarget(keepScroll: Boolean = true) {
        val active = drag ?: return
        val layout = listState.layoutInfo
        if (pointerY < layout.viewportStartOffset || pointerY >= layout.viewportEndOffset) {
            canDrop = false
            return
        }
        val target = layout.visibleItemsInfo.firstOrNull { item ->
            pointerY >= item.offset && pointerY < item.offset + item.size
        }
        val section = target?.contentType as? QueueSection
        canDrop = section != null
        if (target == null || section == null || target.key == active.id) return
        val anchor = (target.key as String).takeUnless { it in QUEUE_NON_ROW_KEYS }
        val sourceRow = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == active.id }
        val after = when {
            anchor == null -> false
            sourceRow?.contentType == section -> sourceRow.index < target.index
            else -> pointerY >= target.offset + target.size / 2f
        }
        val destination = QueueDrop(section, anchor, after)
        if (drop == destination) return

        val source = active.base.getValue(active.origin)
        val entry = source.firstOrNull { it.entryId == active.id } ?: return
        val remaining = source.filterNot { it.entryId == active.id }
        val targetRows = if (section == active.origin) remaining else active.base.getValue(section)
        val position = if (anchor == null) 0 else {
            val index = targetRows.indexOfFirst { it.entryId == anchor }
            if (index < 0) return
            index + if (after) 1 else 0
        }

        val reordered = active.base + (active.origin to remaining) +
            (section to targetRows.toMutableList().apply { add(position, entry) })
        if (keepScroll) reorderRows(reordered) else optimisticRows = reordered
        drop = destination
    }

    val startDrag by rememberUpdatedState<(String, Float) -> Boolean> { id, y ->
        val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
        val section = row?.contentType as? QueueSection
        if (row != null && section != null && id !in removingIds && !selection.isActive) {
            drag = QueueDrag(id, section, optimisticRows ?: actualRows, y - row.offset)
            pointerY = y
            canDrop = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            true
        } else {
            false
        }
    }
    val dragTo by rememberUpdatedState<(Float) -> Unit> { y ->
        pointerY = y
        updateDragTarget()
    }
    val endDrag by rememberUpdatedState<(Boolean) -> Unit> { commit ->
        val active = drag
        val destination = drop
        if (active != null && commit && canDrop && destination != null) {
            if (active.origin == destination.section) {
                val position = rows(active.origin).indexOfFirst { it.entryId == active.id }
                val previousId = active.base.getValue(active.origin).getOrNull(position)?.entryId
                if (previousId != null && previousId != active.id) {
                    when (active.origin) {
                        QueueSection.Played -> actions.moveHistory(active.id, previousId)
                        QueueSection.UpNext -> actions.moveQueued(active.id, previousId)
                        QueueSection.Playlist -> actions.moveContext(active.id, previousId)
                    }
                }
            } else {
                actions.moveQueueEntry(active.id, destination.section, destination.anchor, destination.after)
            }
        } else if (active != null) {
            reorderRows(active.base)
        }
        drag = null
        drop = null
        canDrop = false
    }

    LaunchedEffect(actualRows, optimisticRows, drag) {
        val expected = optimisticRows
        if (drag == null && expected != null) {
            val caughtUp = expected.all { (section, entries) ->
                val actual = actualRows.getValue(section)
                entries.size == actual.size && entries.indices.all { entries[it].entryId == actual[it].entryId }
            }
            if (!caughtUp) delay(1_000)
            optimisticRows = null
        }
    }
    LaunchedEffect(actualRows, state.hasPlayback) {
        if (removingIds.isNotEmpty() || selection.isActive) {
            val present = actualRows.values.flatten().mapTo(mutableSetOf()) { it.entryId }
            removingIds = removingIds intersect present
            // An empty player may only be one that isn't connected yet (the app was restarted).
            if (state.hasPlayback || present.isNotEmpty()) selection.retain { present }
        }
    }
    LaunchedEffect(state.currentEntryId) {
        // The sections shift around a new song, so a reorder still waiting for the player is stale.
        if (drag == null) {
            drop = null
            optimisticRows = null
        }
    }
    LaunchedEffect(actualRows, state.currentEntryId) {
        // The rows changed under a held row (a long drag often outlasts a song): carry on from the
        // new rows, unless the held row is gone or is the song now playing.
        val active = drag ?: return@LaunchedEffect
        val origin = if (active.id == state.currentEntryId) null else {
            actualRows.entries.firstOrNull { (_, rows) -> rows.any { it.entryId == active.id } }?.key
        }
        if (origin == null) {
            drag = null
            drop = null
            canDrop = false
            optimisticRows = null
        } else if (active.base !== actualRows) {
            drag = active.copy(origin = origin, base = actualRows)
            drop = null
            optimisticRows = null
            updateDragTarget(keepScroll = false)
        }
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
    LaunchedEffect(drag?.id) {
        val maxEdge = with(density) { 64.dp.toPx() }
        while (drag != null) {
            val info = listState.layoutInfo
            val edge = minOf(maxEdge, (info.viewportEndOffset - info.viewportStartOffset) / 3f)
            val scroll = when {
                pointerY < info.viewportStartOffset + edge -> -((info.viewportStartOffset + edge - pointerY) * 0.18f).coerceAtMost(18f)
                pointerY > info.viewportEndOffset - edge -> ((pointerY - (info.viewportEndOffset - edge)) * 0.18f).coerceAtMost(18f)
                else -> 0f
            }
            if (scroll != 0f && listState.scrollBy(scroll) != 0f) updateDragTarget()
            withFrameNanos { }
        }
    }

    val selecting = selection.isActive
    fun swipe(entry: QueueEntry, action: PlayerGestureAction) {
        when (action) {
            PlayerGestureAction.QueueFront, PlayerGestureAction.QueueBack -> {
                actions.queueEntry(entry.entryId, atFront = action == PlayerGestureAction.QueueFront)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            else -> onRowGesture(entry, action)
        }
    }

    val moveToFrontLabel = stringResource(R.string.queue_move_to_front_of_up_next)
    val moveToEndLabel = stringResource(R.string.queue_move_to_end_of_up_next)
    val removeLabel = stringResource(R.string.queue_remove)
    fun removeEntry(id: String) = removeWithAnimation(setOf(id)) { actions.removeQueueEntries(setOf(id)) }

    fun LazyListScope.editableRows(section: QueueSection) {
        items(rows(section), key = { it.entryId }, contentType = { section }) { entry ->
            val id = entry.entryId
            val dragged = drag?.takeIf { it.id == id }
            QueueRow(
                entry = entry,
                itemModifier = Modifier.zIndex(if (dragged != null) 1f else 0f).animateItem(
                    placementSpec = if (dragged != null) null else spring(
                        stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy,
                    ),
                ),
                display = if (section == QueueSection.Played) QueueRowDisplay.History else QueueRowDisplay.Upcoming,
                isDragging = dragged != null,
                dragOffsetY = {
                    val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
                    if (row != null && dragged != null) pointerY - row.offset - dragged.grabOffset else 0f
                },
                isRemoving = id in removingIds,
                isSelected = (id in selectedIds).takeIf { selecting },
                onClick = { clickEntry(entry) },
                onLongClick = { selection.add(id) },
                gestures = gestures,
                onSwipe = { swipe(entry, it) },
                // Screen readers can't swipe a row; they get its moves, and removal, as actions.
                accessibilityActions = if (selecting || id in removingIds) emptyList() else listOf(
                    CustomAccessibilityAction(moveToFrontLabel) { actions.queueEntry(id, atFront = true); true },
                    CustomAccessibilityAction(moveToEndLabel) { actions.queueEntry(id, atFront = false); true },
                    CustomAccessibilityAction(removeLabel) { removeEntry(id); true },
                ),
            ) {
                if (!selecting) {
                    DisposableEffect(id) { onDispose { handles.remove(id) } }
                    Box(
                        Modifier.size(48.dp).testTag(queueHandleTag(id)).onGloballyPositioned { handles[id] = it },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.DragHandle, contentDescription = stringResource(R.string.queue_reorder))
                    }
                    IconButton(
                        onClick = { removeEntry(id) },
                        enabled = id !in removingIds,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.queue_remove))
                    }
                }
            }
        }
    }

    val content: @Composable () -> Unit = {
        // Here, inside the sheet's own window, so Back ends the selection before it closes the queue.
        BackHandler(enabled = selecting, onBack = selection::clear)
        Row(
            Modifier.fillMaxWidth().padding(start = if (selecting) 4.dp else 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                IconButton(onClick = selection::clear) {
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
                    selection.clear()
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
                headerActions()
                if (embedded && onDismiss != null) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.queue_close))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(bottom = if (embedded) 0.dp else 24.dp)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth()
                    .testTag(QUEUE_LIST_TAG)
                    .onGloballyPositioned { listCoordinates[0] = it }
                    .pointerInput(Unit) {
                        // The list keeps the pointer while a lazy row changes sections or scrolls out.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val coordinates = listCoordinates[0] ?: return@awaitEachGesture
                            val id = handles.entries.firstOrNull { (_, handle) ->
                                handle.isAttached && coordinates.localBoundingBoxOf(handle, clipBounds = true).contains(down.position)
                            }?.key ?: return@awaitEachGesture
                            down.consume()
                            awaitPointerEvent(PointerEventPass.Main)
                            val released = withTimeoutOrNull(QUEUE_DRAG_START_DELAY_MS) {
                                waitForUpOrCancellation()
                                true
                            }
                            if (released == true || !startDrag(id, down.position.y)) return@awaitEachGesture
                            var commit = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.isConsumed) break
                                    change.consume()
                                    if (!change.pressed) {
                                            if (change.position != change.previousPosition) dragTo(change.position.y)
                                        commit = true
                                        break
                                    }
                                    dragTo(change.position.y)
                                }
                            } finally {
                                endDrag(commit)
                            }
                        }
                    },
                contentPadding = PaddingValues(bottom = if (currentPlace.value == CurrentSongPlace.OnScreen) 0.dp else QUEUE_RETURN_BUTTON_ROOM),
            ) {
                item(key = "history_header", contentType = QueueSection.Played) {
                    QueueSectionHeader(stringResource(R.string.queue_history))
                }
                editableRows(QueueSection.Played)
                val currentTrackId = state.currentTrackId
                if (currentTrackId != null) {
                    item(key = "current_header") { QueueSectionHeader(stringResource(R.string.player_now_playing)) }
                    item(key = CURRENT_ROW_KEY) {
                        val entry = QueueEntry(
                            entryId = state.currentEntryId ?: currentTrackId,
                            trackId = currentTrackId,
                            title = state.title ?: stringResource(R.string.player_unknown_title),
                            artist = state.artist,
                            artwork = state.currentArtwork,
                        )
                        QueueRow(
                            entry = entry,
                            itemModifier = Modifier.animateItem(),
                            display = QueueRowDisplay.Current,
                            gestures = gestures,
                            onSwipe = { swipe(entry, it) },
                            suppressSwipe = selecting,
                            accessibilityActions = if (selecting) emptyList() else {
                                swipeAccessibilityActions(gestures.queueSwipeLeft, gestures.queueSwipeRight) { swipe(entry, it) }
                            },
                        )
                    }
                }
                item(key = "manual_header", contentType = QueueSection.UpNext) {
                    QueueSectionHeader(stringResource(R.string.queue_up_next))
                }
                if (rows(QueueSection.UpNext).isEmpty()) item(key = "empty", contentType = QueueSection.UpNext) {
                    Text(stringResource(R.string.queue_empty), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                editableRows(QueueSection.UpNext)
                item(key = "context_header", contentType = QueueSection.Playlist) {
                    QueueSectionHeader(stringResource(R.string.queue_from_context, state.upcomingContextName ?: stringResource(R.string.library_tab_songs)))
                }
                editableRows(QueueSection.Playlist)
            }
            QueueReturnButton(
                // A held row may be dropped anywhere, also where the button is.
                place = { if (drag == null) currentPlace.value else CurrentSongPlace.OnScreen },
                modifier = Modifier.align(Alignment.BottomCenter),
                onClick = { scope.launch { listState.animateScrollToItem(currentIndex) } },
            )
        }
    }
    if (embedded) {
        if (onDismiss != null) BackHandler(onBack = onDismiss)
        Column(Modifier.fillMaxSize().background(containerColor)) { content() }
    } else {
        ModalBottomSheet(
            onDismissRequest = { onDismiss?.invoke() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            content = { content() },
        )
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
    gestures: PlayerGestures,
    onSwipe: (PlayerGestureAction) -> Unit,
    suppressSwipe: Boolean = false,
    accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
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
        SwipeableTrackRow(
            onSwipe = onSwipe.takeIf { !isDragging && !isRemoving },
            swipeLeftAction = gestures.queueSwipeLeft,
            swipeRightAction = gestures.queueSwipeRight,
            selectionMode = isSelected != null || suppressSwipe,
            swipingBackground = colors.surfaceContainerLow,
        ) { swipeModifier ->
            Row(
                swipeModifier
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
                        // Idle rows show the queue's background (a gradient in the unfolded pane).
                        else -> Modifier
                    })
                    .then(if (isSelected != null) Modifier.semantics { selected = isSelected } else Modifier)
                    .then(if (accessibilityActions.isNotEmpty()) Modifier.semantics { customActions = accessibilityActions } else Modifier)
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
                    Text(
                        entry.artist ?: stringResource(R.string.player_unknown_artist),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (display == QueueRowDisplay.Current) titleColor else colors.onSurfaceVariant,
                    )
                }
                if (isSelected == true) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.padding(horizontal = 12.dp))
                }
                actions()
            }
        }
    }
}

internal const val QUEUE_LIST_TAG = "queueList"
internal fun queueHandleTag(entryId: String) = "queueHandle:$entryId"
private const val CURRENT_ROW_KEY = "current"
private const val QUEUE_REMOVE_ANIMATION_MS = 230L
private const val QUEUE_DRAG_START_DELAY_MS = 100L
private val QUEUE_NON_ROW_KEYS = setOf("history_header", "manual_header", "context_header", "empty")
