package com.pbm.player.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalPointerSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.components.rememberSmoothPosition
import com.pbm.player.ui.player.style.LiveWaveform
import com.pbm.player.ui.player.style.PlayClock
import com.pbm.player.ui.player.style.SEEK_TRACK_HEIGHT
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.StyledSeekTrack
import com.pbm.player.ui.player.style.rememberSeekClock
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Seek slider with elapsed/total labels. [relativeSeeking] uses drag distance from the current position.
 *
 * While playing, the bar glides every frame between the player's position updates. Only drawing
 * follows the glide: the slider itself moves once a second (as the elapsed time does), so neither
 * this nor Material's slider, which reads its value while composing, recomposes every frame.
 *
 * [style] only changes how the bar is drawn. [playing] keeps its waves moving (on [clock], which
 * can be kept from one song to the next), and [waveform] is the song's own shape, for
 * [SeekBarStyle.Waveform].
 */
@Composable
internal fun SeekBar(
    positionMs: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    relativeSeeking: Boolean = false,
    style: SeekBarStyle = SeekBarStyle.Standard,
    playing: Boolean = false,
    clock: PlayClock = rememberSeekClock(style, playing),
    waveform: LiveWaveform? = null,
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var releasedValue by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0
    val max = if (enabled) durationMs.toFloat() else 1f
    val position by rememberUpdatedState(positionMs)
    // Between the player's half-second updates the bar glides instead of stepping.
    val smoothPosition = rememberSmoothPosition(positionMs)
    // Where the bar is drawn: the finger while dragging, then the released position until the
    // player has caught up with the seek (otherwise it briefly snaps back to the old position).
    val shown = remember(max) { { (dragValue ?: releasedValue ?: smoothPosition.value).coerceIn(0f, max) } }
    val finishSeek: () -> Unit = {
        dragValue?.let {
            releasedValue = it
            onSeek(it.toLong())
        }
        dragValue = null
    }
    LaunchedEffect(Unit) {
        snapshotFlow { releasedValue to position() }.collectLatest { (released, current) ->
            if (released == null) return@collectLatest
            if (abs(current - released.toLong()) >= SEEK_SETTLED_DISTANCE_MS) delay(SEEK_SETTLE_MS)
            releasedValue = null
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            SeekSlider(
                value = {
                    // A whole second, like the elapsed time below, while the player is in charge.
                    dragValue ?: releasedValue ?: (position() / 1_000 * 1_000).toFloat()
                },
                shown = shown,
                max = max,
                enabled = enabled,
                onValueChange = { dragValue = it },
                onValueChangeFinished = finishSeek,
                style = style,
                clock = clock,
                dragged = { dragValue != null },
                waveform = waveform,
            )
            if (relativeSeeking && enabled) {
                // Hit-test the overlay for touch and keep the slider's keyboard and progress actions.
                Box(
                    Modifier.matchParentSize().relativeSeekDrag(
                        shown = shown,
                        max = max,
                        onDrag = { dragValue = it },
                        onRelease = finishSeek,
                        onCancel = { dragValue = null },
                    ),
                )
            }
        }
        SeekTimes(elapsedMs = { dragValue?.toLong() ?: position() }, durationMs = durationMs)
    }
}

/**
 * Material's slider at [value], read while composing, which is what its semantics (the progress
 * TalkBack reads) and keyboard steps use. Its track and thumb are drawn at [shown] instead, read
 * only while drawing, so they can follow every frame of the glide without recomposing anything.
 */
@Composable
private fun SeekSlider(
    value: () -> Float,
    shown: () -> Float,
    max: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    style: SeekBarStyle,
    clock: PlayClock,
    dragged: () -> Boolean,
    waveform: LiveWaveform?,
) {
    val currentValue by rememberUpdatedState(value)
    val currentShown by rememberUpdatedState(shown)
    val sliderValue by remember { derivedStateOf { currentValue() } }
    val sliderState = remember(max) { SliderState(trackRange = 0f..max) }
    sliderState.value = sliderValue.coerceIn(0f, max)
    // A second state only for drawing the track; Material's track reads its value while drawing.
    val trackState = remember(max) { SliderState(Snapshot.withoutReadObservation(shown), trackRange = 0f..max) }
    LaunchedEffect(trackState) {
        snapshotFlow { currentShown() }.collect { trackState.value = it }
    }
    var trackWidth by remember { mutableIntStateOf(0) }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val colors = SliderDefaults.colors()
    val interactionSource = remember { MutableInteractionSource() }
    val description = stringResource(R.string.player_seek_bar)
    Slider(
        state = sliderState,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        colors = colors,
        interactionSource = interactionSource,
        thumb = {
            // The other styles draw their own handle; this keeps the slider's proportions.
            if (style != SeekBarStyle.Standard) Spacer(Modifier.size(THUMB_WIDTH, SEEK_TRACK_HEIGHT)) else SliderDefaults.Thumb(
                interactionSource = interactionSource,
                // The slider places the thumb at its own value; move it to the drawn one.
                modifier = Modifier.graphicsLayer {
                    translationX = direction * trackWidth *
                        (trackState.coercedValueAsFraction - sliderState.coercedValueAsFraction)
                },
                colors = colors,
                enabled = enabled,
            )
        },
        track = {
            if (style != SeekBarStyle.Standard) {
                val currentDragged by rememberUpdatedState(dragged)
                // Relative seeking drags on an overlay, which the slider's own touches don't show.
                val held by remember { derivedStateOf { currentDragged() } }
                val pressed by interactionSource.collectIsPressedAsState()
                StyledSeekTrack(style, { trackState.coercedValueAsFraction }, clock, held || pressed, waveform, enabled)
            } else SliderDefaults.Track(
                sliderState = trackState,
                modifier = Modifier.onSizeChanged { trackWidth = it.width },
                enabled = enabled,
                colors = colors,
                // Material's gap beside the thumb plus half the thumb's width: the slider tells
                // only its own state how wide the thumb is.
                thumbTrackGapSize = THUMB_TRACK_GAP + THUMB_WIDTH / 2,
            )
        },
    )
}

/** Elapsed and total time. The elapsed time recomposes only when its text changes, once a second. */
@Composable
private fun SeekTimes(elapsedMs: () -> Long, durationMs: Long) {
    val currentElapsed by rememberUpdatedState(elapsedMs)
    val elapsed by remember { derivedStateOf { formatDuration(currentElapsed()) } }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val style = MaterialTheme.typography.labelMedium
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(elapsed, style = style, color = color)
        Text(formatDuration(durationMs), style = style, color = color)
    }
}

@Composable
private fun Modifier.relativeSeekDrag(
    shown: () -> Float,
    max: Float,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
    onCancel: () -> Unit,
): Modifier {
    val currentPosition by rememberUpdatedState(shown)
    val preview by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    val cancel by rememberUpdatedState(onCancel)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return pointerInput(max, direction) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = currentPosition()
            var distance = 0f
            val slopped = awaitHorizontalPointerSlopOrCancellation(down.id, down.type) { change, overSlop ->
                distance = if (change.id == down.id) change.position.x - down.position.x else overSlop
                change.consume()
            } ?: return@awaitEachGesture
            val msPerPixel = direction * max / size.width.coerceAtLeast(1)
            fun updatePreview() = preview((start + distance * msPerPixel).coerceIn(0f, max))
            try {
                updatePreview()
                if (horizontalDrag(slopped.id) { change ->
                    distance += change.positionChange().x
                    change.consume()
                    updatePreview()
                }) {
                    release()
                }
            } finally {
                cancel()
            }
        }
    }
}

private const val SEEK_SETTLE_MS = 550L
private const val SEEK_SETTLED_DISTANCE_MS = 1_000L

/** Material 3 slider metrics (its handle is 4 dp wide, with 6 dp of space on either side). */
private val THUMB_WIDTH = 4.dp
private val THUMB_TRACK_GAP = 6.dp
