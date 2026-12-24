package com.pbm.player.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pbm.player.R
import com.pbm.player.data.ArtworkSource
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Waveform
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.player.NowPlayingArtwork
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.SeekBar
import com.pbm.player.ui.player.style.CoverPose
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.LiveWaveform
import com.pbm.player.ui.player.style.PlayClock
import com.pbm.player.ui.player.style.PlayerBackdrop
import com.pbm.player.ui.player.style.PlayerBackground
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SeekTrackLook
import com.pbm.player.ui.player.style.SkipAnimation
import com.pbm.player.ui.player.style.StyledCover
import com.pbm.player.ui.player.style.coverPlace
import com.pbm.player.ui.player.style.drawSeekTrack
import com.pbm.player.ui.player.style.endlessly
import com.pbm.player.ui.player.style.rememberLiveWaveform
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Settings → Appearance → Player style. The preview on top is the player's own cover, seek bar and
 * background with a pretend queue of the user's covers ([samples]): it can be swiped, and picking
 * a skip animation plays it.
 */
@Composable
fun PlayerStyleSettingsScreen(
    style: PlayerStyle,
    onChange: (PlayerStyle) -> Unit,
    onBack: () -> Unit,
    samples: List<ArtworkSource> = emptyList(),
) {
    SettingsPage(stringResource(R.string.style_title), onBack) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val previewHeight = minOf(PREVIEW_HEIGHT, maxHeight * 0.45f)
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    StylePreview(style, samples, Modifier.weight(0.8f).fillMaxHeight().padding(start = 16.dp, bottom = 16.dp))
                    StyleOptions(style, onChange, samples, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    StylePreview(style, samples, Modifier.fillMaxWidth().height(previewHeight).padding(horizontal = 16.dp))
                    StyleOptions(style, onChange, samples, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** Only what does something here, so that a tap acts at once and TalkBack offers nothing else. */
private val PreviewGestures = PlayerGestures(artworkDoubleTap = PlayerGestureAction.None, artworkLongPress = PlayerGestureAction.None)

/** Covers for the preview: the playing song's and the next ones', then the library's first albums. */
internal fun previewCovers(player: PlayerUiState, library: MusicLibrary): List<ArtworkSource> =
    (listOfNotNull(player.currentArtwork).asSequence() + player.upcomingArtwork + library.albums.asSequence().mapNotNull { it.artwork })
        .distinct().take(PREVIEW_COVERS).toList()

@Composable
private fun StylePreview(style: PlayerStyle, samples: List<ArtworkSource>, modifier: Modifier) {
    var song by rememberSaveable { mutableIntStateOf(0) }
    var direction by remember { mutableStateOf(SkipDirection.Forward) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var position by remember(song) { mutableLongStateOf(PREVIEW_START_MS) }
    val state = remember(song, direction, playing, samples) { previewState(song, direction, playing, samples) }
    fun skip(by: Int) {
        direction = if (by > 0) SkipDirection.Forward else SkipDirection.Backward
        song += by
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playing, song, lifecycle) {
        // Like the player, which reports its position twice a second, but only while on screen.
        endlessly {
            if (playing) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(500)
                    position = (position + 500) % PREVIEW_LENGTH_MS
                }
            }
        }
    }
    var shownSkip by remember { mutableStateOf(style.skip) }
    LaunchedEffect(style.skip) {
        if (shownSkip == style.skip) return@LaunchedEffect
        shownSkip = style.skip
        delay(PLAY_CHOICE_AFTER_MS)
        skip(1)
    }
    Box(modifier.clip(PreviewShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, PreviewShape)) {
        PlayerBackdrop(style.background, state.currentArtwork, playing, Modifier.matchParentSize().graphicsLayer())
        Column(Modifier.fillMaxSize().padding(top = 20.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            NowPlayingArtwork(
                state = state,
                gestures = PreviewGestures,
                onAction = { action ->
                    when (action) {
                        PlayerGestureAction.Next -> skip(1)
                        PlayerGestureAction.Previous -> skip(-1)
                        PlayerGestureAction.PlayPause -> playing = !playing
                        else -> Unit
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                coverModifier = Modifier.padding(horizontal = 48.dp).aspectRatio(1f),
                positionMs = { position },
                style = style,
            )
            Spacer(Modifier.height(12.dp))
            SeekBar(
                positionMs = { position },
                durationMs = PREVIEW_LENGTH_MS,
                onSeek = { position = it },
                modifier = Modifier.padding(horizontal = 24.dp),
                style = style.seekBar,
                playing = playing,
                waveform = rememberLiveWaveform(remember(song) { previewWaveform(song) }),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.style_preview_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A queue without an end that goes around the [samples], or around songs without a cover. */
private fun previewState(song: Int, direction: SkipDirection, playing: Boolean, samples: List<ArtworkSource>): PlayerUiState {
    fun entry(i: Int) = QueueEntry("preview$i", "preview$i", "", null, if (samples.isEmpty()) null else samples[i.mod(samples.size)])
    return PlayerUiState(
        currentTrackId = "preview$song", currentEntryId = "preview$song", currentArtwork = entry(song).artwork,
        isPlaying = playing, durationMs = PREVIEW_LENGTH_MS, skipDirection = direction,
        // "Previous" always goes back: the preview has no start of the song to return to.
        maxSeekToPreviousPositionMs = PREVIEW_LENGTH_MS,
        previous = entry(song - 1), next = entry(song + 1), upcomingContext = List(4) { entry(song + 1 + it) },
    )
}

@Composable
private fun StyleOptions(style: PlayerStyle, onChange: (PlayerStyle) -> Unit, samples: List<ArtworkSource>, modifier: Modifier) {
    val sample = samples.firstOrNull()
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        StyleRow(R.string.style_cover, CoverShape.entries, style.cover, { it.label }, { onChange(style.copy(cover = it)) }) { shape ->
            // A moment that shows best what is special about the shape.
            val clock = remember { PlayClock(seconds = if (shape == CoverShape.Morphing) 3.0 else 0.35, speed = 1f) }
            StyledCover(shape, sample, clock, Modifier.size(62.dp), progress = { 0.35f })
        }
        StyleRow(R.string.style_skip, SkipAnimation.entries, style.skip, { it.label }, { onChange(style.copy(skip = it)) }) { SkipThumbnail(it) }
        StyleRow(R.string.style_seek_bar, SeekBarStyle.entries, style.seekBar, { it.label }, { onChange(style.copy(seekBar = it)) }) { SeekThumbnail(it) }
        StyleRow(R.string.style_background, PlayerBackground.entries, style.background, { it.label }, { onChange(style.copy(background = it)) }) {
            PlayerBackdrop(it, sample, playing = false, Modifier.fillMaxSize())
        }
        if (style != PlayerStyle.Default) {
            TextButton(onClick = { onChange(PlayerStyle.Default) }, Modifier.padding(start = 8.dp, top = 8.dp)) {
                Text(stringResource(R.string.style_reset))
            }
        }
    }
}

/** One choice: a heading and a row of pictures, of which one is selected. */
@Composable
private fun <T> StyleRow(
    title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onSelect: (T) -> Unit,
    thumbnail: @Composable (T) -> Unit,
) {
    SectionHeading(stringResource(title))
    LazyRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        // The one in use is in view, with the one before it showing that there is more to that side.
        state = rememberLazyListState((options.indexOf(selected) - 1).coerceAtLeast(0)),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { option -> StyleTile(stringResource(label(option)), option == selected, { onSelect(option) }) { thumbnail(option) } }
    }
}

@Composable
private fun StyleTile(label: String, selected: Boolean, onClick: () -> Unit, thumbnail: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val outline by animateColorAsState(if (selected) colors.primary else colors.primary.copy(alpha = 0f), label = "tileOutline")
    val size by animateFloatAsState(
        if (selected) 1f else 0.94f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "tileSize",
    )
    Column(
        Modifier.width(TILE_WIDTH).clip(RoundedCornerShape(20.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(84.dp)
                .graphicsLayer { scaleX = size; scaleY = size }
                .border(2.dp, outline, RoundedCornerShape(20.dp)).padding(4.dp)
                .clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) { thumbnail() }
        Text(
            label,
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else null,
            color = if (selected) colors.primary else colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The animation itself with plain covers: on its way from one to the next, or at rest if that says more. */
@Composable
private fun SkipThumbnail(animation: SkipAnimation) {
    val colors = MaterialTheme.colorScheme
    val covers = listOf(colors.outline, colors.tertiary, colors.primary, colors.tertiary, colors.secondary)
    val position = 2f + if (animation == SkipAnimation.Carousel || animation == SkipAnimation.CoverFlow) 0f else 0.3f
    Box(Modifier.size(46.dp)) {
        covers.forEachIndexed { index, color ->
            val pose = remember { CoverPose() }
            Spacer(
                Modifier.matchParentSize()
                    .coverPlace(animation, CoverShape.Square, index, { position }, { 1f }, { it * 1.1f }, pose)
                    .clip(RoundedCornerShape(6.dp))
                    .drawBehind {
                        drawRect(color)
                        drawRect(Color.Black, alpha = pose.shade)
                    },
            )
        }
    }
}

@Composable
private fun SeekThumbnail(style: SeekBarStyle) {
    val colors = MaterialTheme.colorScheme
    val path = remember { Path() }
    val look = remember(colors) {
        SeekTrackLook().apply {
            played = 0.55f; seconds = 0.3; energy = 1f; waveform = LiveWaveform(previewWaveform(0))
            active = colors.primary; inactive = colors.onSurface.copy(alpha = 0.24f)
        }
    }
    Spacer(
        Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 8.dp).drawBehind {
            // Drawn at a bit over half its size, so that enough of the pattern fits.
            scale(THUMBNAIL_SCALE) {
                inset(-(size.width / THUMBNAIL_SCALE - size.width) / 2f, -(size.height / THUMBNAIL_SCALE - size.height) / 2f) {
                    drawSeekTrack(style, look, path)
                }
            }
        },
    )
}

private fun previewWaveform(song: Int) = Waveform(
    FloatArray(120) { i ->
        val part = 0.62f + 0.34f * sin(i * 0.11f + song) * sin(i * 0.043f + 1f + 2.4f * song)
        (part * (0.66f + 0.34f * abs(sin(i * 1.9f)))).coerceIn(0.08f, 1f)
    },
)

private val PreviewShape = RoundedCornerShape(28.dp)
private val PREVIEW_HEIGHT = 320.dp
private val TILE_WIDTH = 100.dp
private const val PREVIEW_COVERS = 6
private const val PREVIEW_LENGTH_MS = 200_000L
private const val PREVIEW_START_MS = 76_000L
private const val PLAY_CHOICE_AFTER_MS = 250L
private const val THUMBNAIL_SCALE = 0.62f
