package com.pbm.player.ui.player.style

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.pbm.player.data.Waveform
import com.pbm.player.data.WaveformReader

/** Where the seek bar gets a song's waveform; a test can provide its own. */
internal fun interface WaveformSource {
    suspend fun read(trackId: String, durationMs: Long): Waveform?
    fun cached(trackId: String, durationMs: Long): Waveform? = null
}

internal val LocalWaveformSource = staticCompositionLocalOf<WaveformSource?> { null }

/** The waveform of song [trackId] (its address, see `Track.id`): null until it has been read, or if it can't be. */
@Composable
internal fun rememberWaveform(trackId: String?, durationMs: Long): Waveform? {
    val context = LocalContext.current
    val source = LocalWaveformSource.current ?: FileWaveforms.get(context)
    var waveform by remember(source, trackId, durationMs) { mutableStateOf(trackId?.let { source.cached(it, durationMs) }) }
    LaunchedEffect(source, trackId, durationMs) {
        if (waveform == null && trackId != null && durationMs > 0) waveform = source.read(trackId, durationMs)
    }
    return waveform
}

private class FileWaveforms(context: Context) : WaveformSource {
    private val reader = WaveformReader(context)
    override suspend fun read(trackId: String, durationMs: Long) = reader.read(trackId.toUri(), durationMs)
    override fun cached(trackId: String, durationMs: Long) = reader.cached(trackId.toUri(), durationMs)

    companion object {
        @Volatile private var instance: FileWaveforms? = null
        fun get(context: Context): FileWaveforms =
            instance ?: synchronized(this) { instance ?: FileWaveforms(context.applicationContext).also { instance = it } }
    }
}
