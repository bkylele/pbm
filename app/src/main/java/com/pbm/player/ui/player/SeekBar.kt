package com.pbm.player.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalPointerSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.components.rememberSmoothPosition
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Seek slider with elapsed/total labels. [relativeSeeking] uses drag distance from the current position. */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    relativeSeeking: Boolean = false,
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var releasedValue by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0
    val max = if (enabled) durationMs.toFloat() else 1f
    // Between the player's half-second updates the bar glides instead of stepping.
    val smoothPosition by rememberSmoothPosition(positionMs)
    val shown = dragValue ?: releasedValue ?: smoothPosition
    val seekDescription = stringResource(R.string.player_seek_bar)
    val finishSeek: () -> Unit = {
        dragValue?.let {
            releasedValue = it
            onSeek(it.toLong())
        }
        dragValue = null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Recreated when the track length changes; its value always mirrors what is shown.
        val sliderState = remember(max) { SliderState(trackRange = 0f..max) }
        sliderState.value = shown.coerceIn(0f, max)
        LaunchedEffect(releasedValue, positionMs) {
            releasedValue?.let { released ->
                if (abs(positionMs - released.toLong()) < SEEK_SETTLED_DISTANCE_MS) {
                    releasedValue = null
                    return@LaunchedEffect
                }
                // Keep the thumb at the released position while the smoothed player position
                // catches up to the seek. Otherwise it briefly snaps back to the old position.
                delay(SEEK_SETTLE_MS)
                releasedValue = null
            }
        }
        Box(Modifier.fillMaxWidth()) {
            Slider(
                state = sliderState,
                onValueChange = { dragValue = it },
                onValueChangeFinished = finishSeek,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = seekDescription },
            )
            if (relativeSeeking && enabled) {
                // Hit-test the overlay for touch and keep the slider's keyboard and progress actions.
                Box(
                    Modifier.matchParentSize().relativeSeekDrag(
                        shown = sliderState.value,
                        max = max,
                        onDrag = { dragValue = it },
                        onRelease = finishSeek,
                        onCancel = { dragValue = null },
                    ),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val style = MaterialTheme.typography.labelMedium
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text(formatDuration(dragValue?.toLong() ?: positionMs), style = style, color = color)
            Text(formatDuration(durationMs), style = style, color = color)
        }
    }
}

@Composable
private fun Modifier.relativeSeekDrag(
    shown: Float,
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
            val start = currentPosition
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
