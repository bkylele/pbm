package com.pbm.player.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.playback.sound.EqualizerPreset
import com.pbm.player.playback.sound.EqualizerSettings
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import kotlin.math.roundToInt

@Composable
fun SoundSettingsScreen(value: SoundSettings, onChange: (SoundSettings) -> Unit, onEqualizer: () -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_sound), onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            CrossfadeSlider(value.crossfadeSeconds) { onChange(value.copy(crossfadeSeconds = it)) }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            SettingText(stringResource(R.string.sound_leveling), stringResource(R.string.sound_leveling_summary))
            Column(Modifier.selectableGroup()) {
                VolumeLeveling.entries.forEach { option ->
                    LevelingRow(option, option == value.leveling) { onChange(value.copy(leveling = option)) }
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SettingsLink(
                stringResource(R.string.sound_equalizer),
                stringResource(if (value.equalizer.enabled) R.string.sound_equalizer_on else R.string.sound_equalizer_off),
                onEqualizer,
            )
        }
    }
}

@Composable
private fun SettingText(title: String, summary: String, trailing: String? = null) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (trailing != null) Text(trailing, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CrossfadeSlider(seconds: Int, onChange: (Int) -> Unit) {
    val title = stringResource(R.string.sound_crossfade)
    val state = if (seconds == 0) stringResource(R.string.sound_crossfade_off) else {
        pluralStringResource(R.plurals.sound_crossfade_seconds, seconds, seconds)
    }
    SettingText(title, stringResource(R.string.sound_crossfade_summary), trailing = state)
    val slider = remember {
        SliderState(seconds.toFloat(), SoundSettings.MAX_CROSSFADE_SECONDS - 1, 0f..SoundSettings.MAX_CROSSFADE_SECONDS.toFloat())
    }
    slider.value = seconds.toFloat()
    Slider(
        state = slider,
        onValueChange = { if (it.roundToInt() != seconds) onChange(it.roundToInt()) },
        modifier = Modifier.padding(horizontal = 20.dp).semantics {
            contentDescription = title
            stateDescription = state
        },
    )
}

@Composable
private fun LevelingRow(option: VolumeLeveling, selected: Boolean, onSelect: () -> Unit) {
    val (title, summary) = when (option) {
        VolumeLeveling.Off -> R.string.sound_leveling_off to R.string.sound_leveling_off_summary
        VolumeLeveling.Song -> R.string.sound_leveling_song to R.string.sound_leveling_song_summary
        VolumeLeveling.Album -> R.string.sound_leveling_album to R.string.sound_leveling_album_summary
    }
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.padding(start = 16.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [onSystemEffects] opens the phone's own equalizer, and is null on a phone without one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
    value: EqualizerSettings,
    onChange: (EqualizerSettings) -> Unit,
    onBack: () -> Unit,
    onSystemEffects: (() -> Unit)? = null,
) {
    SettingsPage(stringResource(R.string.sound_equalizer), onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ToggleRow(
                stringResource(R.string.sound_equalizer_use), stringResource(R.string.sound_equalizer_note), value.enabled,
            ) { onChange(value.copy(enabled = it)) }
            // Moving a band or choosing a preset says that the equalizer is wanted.
            fun change(gains: List<Float>) = onChange(value.copy(enabled = true, gainsDb = gains))
            Row(
                Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                EqualizerSettings.BANDS_HZ.forEachIndexed { band, hz ->
                    Band(hz, value.gainsDb[band], value.enabled, Modifier.weight(1f)) { gain ->
                        change(value.gainsDb.toMutableList().also { it[band] = gain })
                    }
                }
            }
            FlowRow(
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EqualizerPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = value.enabled && value.gainsDb == preset.gainsDb,
                        onClick = { change(preset.gainsDb) },
                        label = { Text(stringResource(preset.label)) },
                    )
                }
            }
            if (onSystemEffects != null) {
                HorizontalDivider()
                SettingsLink(
                    stringResource(R.string.sound_equalizer_system), stringResource(R.string.sound_equalizer_system_summary), onSystemEffects,
                )
            }
        }
    }
}

/** An upright slider for one band, in whole decibels, with 0 in the middle. */
@Composable
private fun Band(hz: Int, gainDb: Float, enabled: Boolean, modifier: Modifier, onChange: (Float) -> Unit) {
    val name = if (hz < 1_000) "$hz" else "${hz / 1_000}k"
    val gain = gainDb.roundToInt()
    val gainText = if (gain > 0) "+$gain" else "$gain"
    val description = stringResource(R.string.sound_equalizer_band, "$hz")
    val state = stringResource(R.string.sound_equalizer_gain, gainText)
    val shown by animateFloatAsState(gainDb, label = "gain")
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (enabled) colors.primary else colors.outline, label = "fill")
    val track = colors.surfaceContainerHighest
    val current by rememberUpdatedState(gainDb)
    val change by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current

    Column(
        modifier.clearAndSetSemantics {
            contentDescription = description
            stateDescription = state
            progressBarRangeInfo = ProgressBarRangeInfo(gainDb, -MAX..MAX, steps = 2 * MAX.toInt() - 1)
            setProgress { wanted ->
                val to = wanted.roundToInt().toFloat().coerceIn(-MAX, MAX)
                (to != gainDb).also { if (it) onChange(to) }
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(gainText, style = MaterialTheme.typography.labelMedium, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).pointerInput(Unit) {
                val edge = THUMB.toPx()
                fun set(y: Float) {
                    val share = ((y - edge) / (size.height - 2 * edge)).coerceIn(0f, 1f)
                    val to = (MAX - share * 2 * MAX).roundToInt().toFloat()
                    if (to != current) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        change(to)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // A drag on a band moves it. The page still scrolls everywhere else.
                    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag == null) {
                        // A tap moves the band there, unless something else took the gesture.
                        if (currentEvent.changes.none { it.isConsumed || it.pressed }) set(down.position.y)
                        return@awaitEachGesture
                    }
                    set(drag.position.y)
                    verticalDrag(drag.id) {
                        set(it.position.y)
                        it.consume()
                    }
                }
            },
        ) {
            val edge = THUMB.toPx()
            val x = size.width / 2
            val y = edge + (MAX - shown) / (2 * MAX) * (size.height - 2 * edge)
            drawLine(track, Offset(x, edge), Offset(x, size.height - edge), 6.dp.toPx(), StrokeCap.Round)
            drawLine(fill, Offset(x, size.height / 2), Offset(x, y), 6.dp.toPx(), StrokeCap.Round)
            drawCircle(fill, THUMB.toPx(), Offset(x, y))
        }
        Text(name, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
    }
}

private val EqualizerPreset.label: Int
    get() = when (this) {
        EqualizerPreset.Flat -> R.string.sound_preset_flat
        EqualizerPreset.BassBoost -> R.string.sound_preset_bass_boost
        EqualizerPreset.BassReducer -> R.string.sound_preset_bass_reducer
        EqualizerPreset.TrebleBoost -> R.string.sound_preset_treble_boost
        EqualizerPreset.TrebleReducer -> R.string.sound_preset_treble_reducer
        EqualizerPreset.Vocal -> R.string.sound_preset_vocal
        EqualizerPreset.Rock -> R.string.sound_preset_rock
        EqualizerPreset.Pop -> R.string.sound_preset_pop
        EqualizerPreset.Jazz -> R.string.sound_preset_jazz
        EqualizerPreset.Classical -> R.string.sound_preset_classical
        EqualizerPreset.Electronic -> R.string.sound_preset_electronic
        EqualizerPreset.Loudness -> R.string.sound_preset_loudness
    }

private const val MAX = EqualizerSettings.MAX_GAIN_DB
private val THUMB = 10.dp
