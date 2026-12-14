package com.pbm.player.ui.player

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.components.formatDuration
import com.pbm.player.ui.components.rememberSmoothPosition
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Seek slider with elapsed/total labels. [onSeek] fires once, when the user releases the thumb. */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var releasedValue by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0
    val max = if (enabled) durationMs.toFloat() else 1f
    // Between the player's half-second updates the bar glides instead of stepping.
    val smoothPosition by rememberSmoothPosition(positionMs)
    val shown = dragValue ?: releasedValue ?: smoothPosition
    val seekDescription = stringResource(R.string.player_seek_bar)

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
        Slider(
            state = sliderState,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                dragValue?.let {
                    releasedValue = it
                    onSeek(it.toLong())
                }
                dragValue = null
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = seekDescription },
        )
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

private const val SEEK_SETTLE_MS = 550L
private const val SEEK_SETTLED_DISTANCE_MS = 1_000L
