package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import com.pbm.player.R
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.FavoriteButton
import com.pbm.player.ui.components.ListRow
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.theme.PbmTheme
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.flingVelocityPx
import com.pbm.player.ui.player.label
import com.pbm.player.ui.player.rememberDragOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One song in a list: artwork, title, "artist • album" and duration.
 *
 * Extension points: [leadingContent] (the album screen shows track numbers there),
 * [subtitle] and [onLongClick] (e.g. a context menu).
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
    /**
     * Does what a swipe asks: [swipeLeftAction] or [swipeRightAction]. Null turns both swipes
     * off, and an action of [PlayerGestureAction.None] turns off its swipe. Screen readers can
     * ask for the same as actions of the row.
     */
    onSwipe: ((PlayerGestureAction) -> Unit)? = null,
    swipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    swipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    /** Marks the row with a small heart. */
    isFavorite: Boolean = false,
    /** Makes the heart a button at the end of the row. */
    onFavoriteClick: (() -> Unit)? = null,
    leadingContent: @Composable () -> Unit = {
        Artwork(
            model = artwork,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        )
    },
) {
    val nowPlaying = rememberNowPlayingStates(track.id, isCurrent)
    key(track.id) {
        SwipeableTrackRow(
            modifier = modifier,
            onSwipe = onSwipe,
            swipeLeftAction = swipeLeftAction,
            swipeRightAction = swipeRightAction,
            selectionMode = selectionMode,
        ) { swipeModifier ->
            val swipeActions = if (onSwipe == null || selectionMode) emptyList() else {
                swipeAccessibilityActions(swipeLeftAction, swipeRightAction, onSwipe)
            }
            ListRow(
                title = track.title,
                subtitle = subtitle,
                onClick = onClick,
                onLongClick = onLongClick,
                selected = selected,
                titleColor = titleColor(nowPlaying?.title),
                modifier = if (swipeActions.isEmpty()) swipeModifier else swipeModifier.semantics { customActions = swipeActions },
                trailing = { MarksAndDuration(track, nowPlaying?.mark, isFavorite, onFavoriteClick) },
                leading = leadingContent,
            )
        }
    }
}

/**
 * The "now playing" look of a row, its title color and mark, each as a transition from not
 * current (false) to current (true). Only rows that are or have been the current song have one,
 * so only the playing row and the one that stopped animate; the thousands of other rows a fling
 * composes get plain values instead of an animation each.
 */
private class NowPlayingStates(initiallyCurrent: Boolean) {
    val title = MutableTransitionState(initiallyCurrent)
    val mark = MutableTransitionState(initiallyCurrent)

    fun aimAt(isCurrent: Boolean) {
        title.targetState = isCurrent
        mark.targetState = isCurrent
    }
}

/** Per row: its [NowPlayingStates], made the first time the row is the current song. */
private class RowMemory {
    private var composed = false
    private var states: NowPlayingStates? = null

    /** The states aimed at [isCurrent], or null while the row has never been current. */
    fun nowPlaying(isCurrent: Boolean): NowPlayingStates? {
        // A row that is current from its first composition shows so at once; one that becomes
        // current later animates in.
        if (states == null && isCurrent) states = NowPlayingStates(initiallyCurrent = !composed)
        composed = true
        return states?.apply { aimAt(isCurrent) }
    }
}

@Composable
private fun rememberNowPlayingStates(trackId: String, isCurrent: Boolean): NowPlayingStates? =
    remember(trackId) { RowMemory() }.nowPlaying(isCurrent)

/** The title's color: animated between the two looks while [nowPlaying] is given, else the plain one. */
@Composable
private fun titleColor(nowPlaying: MutableTransitionState<Boolean>?): Color {
    val plain = MaterialTheme.colorScheme.onSurface
    if (nowPlaying == null) return plain
    val color by rememberTransition(nowPlaying, label = "titleColor")
        .animateColor({ tween(MOTION_MEDIUM) }, label = "titleColor") { current -> if (current) MaterialTheme.colorScheme.primary else plain }
    return color
}

/** The "now playing" mark, which grows in and out rather than popping, the favorite's heart, and the song's duration. */
@Composable
private fun MarksAndDuration(
    track: Track,
    nowPlaying: MutableTransitionState<Boolean>?,
    isFavorite: Boolean,
    onFavoriteClick: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (nowPlaying != null) AnimatedVisibility(
            visibleState = nowPlaying,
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
        if (isFavorite && onFavoriteClick == null) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = stringResource(R.string.favorite_mark),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        if (track.durationMs > 0) {
            Text(
                text = formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Level with the other rows' durations: the button's room reaches past the row's edge.
        if (onFavoriteClick != null) FavoriteButton(isFavorite, onFavoriteClick, Modifier.offset(x = 12.dp), track.id, iconSize = 20.dp)
    }
}

/** What a row's swipes do, as screen-reader actions: screen readers can't swipe a row. */
@Composable
internal fun swipeAccessibilityActions(
    swipeLeftAction: PlayerGestureAction,
    swipeRightAction: PlayerGestureAction,
    onSwipe: (PlayerGestureAction) -> Unit,
): List<CustomAccessibilityAction> =
    listOf(swipeLeftAction, swipeRightAction).filter { it != PlayerGestureAction.None }.distinct().map { action ->
        CustomAccessibilityAction(action.label()) { onSwipe(action); true }
    }

@Composable
internal fun SwipeableTrackRow(
    swipeLeftAction: PlayerGestureAction,
    swipeRightAction: PlayerGestureAction,
    modifier: Modifier = Modifier,
    /** Does what a swipe asks. Null turns both swipes off, and an action of [PlayerGestureAction.None] turns off its swipe. */
    onSwipe: ((PlayerGestureAction) -> Unit)? = null,
    selectionMode: Boolean = false,
    /**
     * Drawn behind a row that has no background of its own while it is swiped, so it covers the
     * action revealed underneath. Lets a row sit on a gradient (the unfolded queue) when idle.
     */
    swipingBackground: Color? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val swipe by rememberUpdatedState(onSwipe)
    val offset = rememberDragOffset()
    var widthPx by remember { mutableIntStateOf(0) }
    val swipeThreshold = with(LocalDensity.current) { 72.dp.toPx() }
    val flingThreshold = flingVelocityPx()
    val leftEnabled = !selectionMode && onSwipe != null && swipeLeftAction != PlayerGestureAction.None
    val rightEnabled = !selectionMode && onSwipe != null && swipeRightAction != PlayerGestureAction.None
    val canSwipe = leftEnabled || rightEnabled
    val dragState = rememberDraggableState { delta ->
        if (canSwipe) {
            offset.dragBy(delta, min = if (leftEnabled) -widthPx * 0.72f else 0f, max = if (rightEnabled) widthPx * 0.72f else 0f)
        }
    }
    Box(modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        // Only while swiped, so an idle row without a background of its own shows what is behind it.
        if (canSwipe && offset.value != 0f) {
            val activated = abs(offset.value) > maxOf(swipeThreshold, widthPx * 0.28f)
            Row(
                Modifier.matchParentSize().background(
                    if (activated) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (offset.value > 0) SwipeActionReveal(swipeRightAction, activated)
                Spacer(Modifier.weight(1f))
                if (offset.value < 0) SwipeActionReveal(swipeLeftAction, activated, alignEnd = true)
            }
        }
        content(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }
                .then(if (swipingBackground != null) Modifier.drawBehind {
                    if (offset.value != 0f) drawRect(swipingBackground)
                } else Modifier)
                // Consume horizontal drags during selection so a swipe cannot toggle the row.
                .then(if (canSwipe || selectionMode) Modifier.draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val distance = offset.value
                        val useLeft = if (abs(velocity) > flingThreshold) velocity < 0 else distance < 0
                        val commit = abs(velocity) > flingThreshold || abs(distance) > maxOf(swipeThreshold, widthPx * 0.28f)
                        if (commit && useLeft && leftEnabled) swipe?.invoke(swipeLeftAction)
                        if (commit && !useLeft && rightEnabled) swipe?.invoke(swipeRightAction)
                        offset.springBack(spring(dampingRatio = 0.76f, stiffness = 420f))
                    },
                ) else Modifier),
        )
    }
}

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
            PlayerGestureAction.Favorite -> Icons.Rounded.Favorite to stringResource(R.string.favorite_title)
            PlayerGestureAction.SeekBackTenSeconds -> Icons.Rounded.Replay10 to stringResource(R.string.player_seek_back_ten_seconds)
            PlayerGestureAction.SeekForwardTenSeconds -> Icons.Rounded.Forward10 to stringResource(R.string.player_seek_forward_ten_seconds)
            else -> Icons.Rounded.TouchApp to action.label()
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
