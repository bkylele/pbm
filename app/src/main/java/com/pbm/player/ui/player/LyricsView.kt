package com.pbm.player.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Lyrics
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.readLyrics
import com.pbm.player.ui.components.Emphasized
import com.pbm.player.ui.components.rememberLivePosition
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The lyrics of song [trackId]: from the `.lrc` file beside it, else from its tags. Null if it has none. */
@Composable
internal fun rememberLyrics(trackId: String?, library: MusicLibrary): Lyrics? {
    val context = LocalContext.current
    val file = remember(trackId, library) { trackId?.let(library::track)?.lyricsUri }
    var fromFile by remember(file) { mutableStateOf<Lyrics?>(null) }
    LaunchedEffect(file) { if (file != null) fromFile = readLyrics(context, file) }
    val fromTags by (context.applicationContext as PbmApplication).tagLyrics.current.collectAsStateWithLifecycle()
    return fromFile ?: fromTags?.takeIf { it.trackId == trackId }?.lyrics
}

/** Switches between the cover and the lyrics. */
@Composable
internal fun LyricsButton(shown: Boolean, onChange: (Boolean) -> Unit) {
    IconToggleButton(checked = shown, onCheckedChange = onChange) {
        Icon(Icons.Rounded.Lyrics, contentDescription = stringResource(R.string.lyrics_title))
    }
}

/**
 * Lyrics that follow the music: the line being sung stands out and glides to the middle. Scroll
 * to read ahead, and after a moment it follows again; tap a line to continue from there. Lyrics
 * without times just scroll.
 */
@Composable
internal fun LyricsView(
    lyrics: Lyrics,
    positionMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Another song's lyrics start over, at the top.
    val list = remember(lyrics) { LazyListState() }
    var current by remember(lyrics) { mutableIntStateOf(lyrics.lineAt(positionMs())) }
    val live = rememberLivePosition(positionMs, isPlaying)
    val reported by rememberUpdatedState(positionMs)
    LaunchedEffect(lyrics) {
        if (lyrics.isSynced) snapshotFlow { reported() }.collect { current = lyrics.lineAt(it + LEAD_MS) }
    }
    LaunchedEffect(lyrics, isPlaying) {
        while (lyrics.isSynced && isPlaying) {
            val now = live() + LEAD_MS
            current = lyrics.lineAt(now)
            val next = lyrics.lines.getOrNull(current + 1)?.startMs ?: Long.MAX_VALUE
            delay((next - now).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS))
        }
    }

    val dragged by list.interactionSource.collectIsDraggedAsState()
    var follows by remember(lyrics) { mutableStateOf(true) }
    LaunchedEffect(dragged) {
        if (dragged) {
            follows = false
        } else if (!follows) {
            delay(FOLLOW_AGAIN_MS)
            follows = true
        }
    }
    var placed by remember(lyrics) { mutableStateOf(false) }
    LaunchedEffect(lyrics, current, follows) {
        if (!lyrics.isSynced || !follows) return@LaunchedEffect
        val target = current.coerceAtLeast(0)
        if (list.layoutInfo.visibleItemsInfo.none { it.index == target }) {
            // Far away (the song was already running, or a jump): go there, then settle it in the middle.
            if (placed) list.animateScrollToItem(target) else list.scrollToItem(target)
        }
        val layout = list.layoutInfo
        val line = layout.visibleItemsInfo.firstOrNull { it.index == target } ?: return@LaunchedEffect
        val distance = line.offset + line.size / 2f - (layout.viewportStartOffset + layout.viewportEndOffset) * FOCUS
        when {
            abs(distance) < 1f -> Unit
            placed -> list.animateScrollBy(distance, tween(LINE_CHANGE_MS, easing = Emphasized))
            else -> list.scroll { scrollBy(distance) }
        }
        placed = true
    }

    val sung = MaterialTheme.colorScheme.onSurface
    val waiting = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (lyrics.isSynced) 0.62f else 1f)
    LazyColumn(
        state = list,
        modifier = modifier.testTag(LYRICS_TAG).fadeEdges(),
        contentPadding = PaddingValues(vertical = 28.dp),
    ) {
        itemsIndexed(lyrics.lines) { index, line ->
            val isCurrent = lyrics.isSynced && index == current
            val color by animateColorAsState(if (isCurrent) sung else waiting, tween(LINE_CHANGE_MS), label = "line")
            Text(
                text = line.text.ifEmpty { if (lyrics.isSynced) "♪" else "" },
                style = if (lyrics.isSynced) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (lyrics.isSynced) FontWeight.Bold else null,
                color = color,
                modifier = Modifier.fillMaxWidth().then(
                    if (lyrics.isSynced) {
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = stringResource(R.string.lyrics_play_from_here)) {
                                follows = true
                                onSeek(line.startMs)
                            }
                            .semantics { selected = isCurrent }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    } else {
                        Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    },
                ),
            )
        }
    }
}

/** Lines fade away towards the top and the bottom instead of being cut off. */
private fun Modifier.fadeEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val edge = (28.dp.toPx() / size.height).coerceIn(0f, 0.5f)
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}

internal const val LYRICS_TAG = "lyrics"

/** A line lights up this long before it is sung, so that it is there in time. */
private const val LEAD_MS = 200L
private const val MIN_WAIT_MS = 50L
private const val MAX_WAIT_MS = 500L
private const val LINE_CHANGE_MS = 450
private const val FOLLOW_AGAIN_MS = 3_500L

/** Where the current line rests, as a share of the height. */
private const val FOCUS = 0.42f
