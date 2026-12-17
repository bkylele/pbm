package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import com.pbm.player.R
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.theme.PbmTheme
import com.pbm.player.ui.player.PlayerGestureAction
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One song in a list: artwork, title, "artist • album" and duration.
 *
 * Extension points: [leadingContent] (the album screen shows track numbers there),
 * [subtitle], [trailingContent] (e.g. a "more" menu button) and [onLongClick] (e.g. a context
 * menu).
 */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    subtitle: String = defaultSubtitle(track),
    /** What [Artwork] shows. Lists pass the album's artwork so one album's songs share one image. */
    artwork: Any? = track.artwork,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    selected: Boolean = false,
    swipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    swipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    selectionMode: Boolean = false,
    leadingContent: @Composable () -> Unit = {
        Artwork(
            model = artwork,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        )
    },
    trailingContent: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // The "now playing" mark grows in and out rather than popping.
            AnimatedVisibility(
                visible = isCurrent,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.library_now_playing),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (track.durationMs > 0) {
                Text(
                    text = formatDuration(track.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    },
) {
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(MOTION_MEDIUM),
        label = "titleColor",
    )
    key(track.id) {
        SwipeableTrackRow(
            modifier = modifier,
            onSwipeLeft = onSwipeLeft,
            onSwipeRight = onSwipeRight,
            swipeLeftAction = swipeLeftAction,
            swipeRightAction = swipeRightAction,
            selectionMode = selectionMode,
        ) { swipeModifier ->
            ListItem(
                onClick = onClick,
                onLongClick = onLongClick,
                shapes = TrackRowShapes,
                colors = ListItemDefaults.colors(
                    containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                ),
                modifier = swipeModifier,
                leadingContent = leadingContent,
                supportingContent = { Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = trailingContent,
            ) { Text(text = track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = titleColor) }
        }
    }
}

@Composable
internal fun SwipeableTrackRow(
    modifier: Modifier = Modifier,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    swipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    swipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    selectionMode: Boolean = false,
    /**
     * Drawn behind a row that has no background of its own while it is swiped, so it covers the
     * action revealed underneath. Lets a row sit on a gradient (the unfolded queue) when idle.
     */
    swipingBackground: Color? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val swipeLeft by rememberUpdatedState(onSwipeLeft)
    val swipeRight by rememberUpdatedState(onSwipeRight)
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var widthPx by remember { mutableIntStateOf(0) }
    val swipeThreshold = with(LocalDensity.current) { 72.dp.toPx() }
    val flingThreshold = with(LocalDensity.current) { 800.dp.toPx() }
    val leftEnabled = !selectionMode && onSwipeLeft != null
    val rightEnabled = !selectionMode && onSwipeRight != null
    val canSwipe = leftEnabled || rightEnabled
    val dragState = rememberDraggableState { delta ->
        if (canSwipe) {
            val minOffset = if (leftEnabled) -widthPx * 0.72f else 0f
            val maxOffset = if (rightEnabled) widthPx * 0.72f else 0f
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                offsetX.snapTo((offsetX.value + delta).coerceIn(minOffset, maxOffset))
            }
        }
    }
    Box(modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        // Only while swiped, so an idle row without a background of its own shows what is behind it.
        if (canSwipe && offsetX.value != 0f) {
            val activated = abs(offsetX.value) > maxOf(swipeThreshold, widthPx * 0.28f)
            Row(
                Modifier.matchParentSize().background(
                    if (activated) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (offsetX.value > 0) SwipeActionReveal(swipeRightAction, activated)
                Spacer(Modifier.weight(1f))
                if (offsetX.value < 0) SwipeActionReveal(swipeLeftAction, activated, alignEnd = true)
            }
        }
        content(
            Modifier.offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .then(if (swipingBackground != null) Modifier.drawBehind {
                    if (offsetX.value != 0f) drawRect(swipingBackground)
                } else Modifier)
                // Consume horizontal drags during selection so a swipe cannot toggle the row.
                .then(if (canSwipe || selectionMode) Modifier.draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val distance = offsetX.value
                        val useLeft = if (abs(velocity) > flingThreshold) velocity < 0 else distance < 0
                        val commit = abs(velocity) > flingThreshold || abs(distance) > maxOf(swipeThreshold, widthPx * 0.28f)
                        if (commit && useLeft && leftEnabled) swipeLeft?.invoke()
                        if (commit && !useLeft && rightEnabled) swipeRight?.invoke()
                        scope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 420f)) }
                    },
                ) else Modifier),
        )
    }
}

private val TrackRowShapes = ListItemShapes(
    shape = RectangleShape,
    selectedShape = RectangleShape,
    pressedShape = RectangleShape,
    focusedShape = RectangleShape,
    hoveredShape = RectangleShape,
    draggedShape = RectangleShape,
)

@Composable
private fun SwipeActionReveal(action: PlayerGestureAction, activated: Boolean, alignEnd: Boolean = false) {
    val contentColor = if (activated) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
    ) {
        val (icon, label) = when (action) {
            PlayerGestureAction.QueueFront -> Icons.Rounded.PlayArrow to stringResource(R.string.queue_play_next)
            PlayerGestureAction.QueueBack -> Icons.AutoMirrored.Rounded.PlaylistAdd to stringResource(R.string.queue_add_end)
            PlayerGestureAction.Next -> Icons.Rounded.PlayArrow to stringResource(R.string.player_next)
            PlayerGestureAction.Previous -> Icons.Rounded.PlayArrow to stringResource(R.string.player_previous)
            PlayerGestureAction.PlayPause -> Icons.Rounded.PlayArrow to stringResource(R.string.player_play)
            PlayerGestureAction.SeekBackTenSeconds -> Icons.Rounded.Replay10 to stringResource(R.string.player_seek_back_ten_seconds)
            PlayerGestureAction.SeekForwardTenSeconds -> Icons.Rounded.Forward10 to stringResource(R.string.player_seek_forward_ten_seconds)
            else -> Icons.Rounded.TouchApp to action.name.replace(Regex("([a-z])([A-Z])"), "$1 $2")
        }
        Icon(icon, contentDescription = null, tint = contentColor)
        Text(label, Modifier.padding(horizontal = 8.dp), color = contentColor, maxLines = 1)
    }
}

/** "Artist • Album", or "Unknown artist" when the song has neither tag. */
@Composable
private fun defaultSubtitle(track: Track): String {
    val unknownArtist = stringResource(R.string.library_unknown_artist)
    return listOfNotNull(track.artist, track.album).joinToString(" • ").ifEmpty { unknownArtist }
}

@Preview(showBackground = true)
@Composable
private fun TrackRowPreview() {
    PbmTheme {
        TrackRow(
            track = Track("1", Uri.EMPTY, "Some Song", "Artist", "Album", 215_000),
            isCurrent = true,
            onClick = {},
        )
    }
}
