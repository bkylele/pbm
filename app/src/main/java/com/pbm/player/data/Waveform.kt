package com.pbm.player.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** How loud a song is over its length: [levels] from 0 (silent) to 1 (its loudest part), evenly spaced in time. */
class Waveform(val levels: FloatArray) {
    /** The level at [fraction] of the song (0 to 1), between the measured ones. */
    fun at(fraction: Float): Float {
        if (levels.isEmpty()) return 0f
        val place = fraction.coerceIn(0f, 1f) * (levels.size - 1)
        val index = place.toInt().coerceAtMost(levels.size - 1)
        val next = (index + 1).coerceAtMost(levels.size - 1)
        return levels[index] + (levels[next] - levels[index]) * (place - index)
    }
}

/**
 * Reads the [Waveform] of songs, for the seek bar that shows it. Instead of decoding a whole song
 * it listens in for a moment at a few hundred places, which is about a minute of
 * audio at most. Results are kept in memory and in the cache folder.
 */
class WaveformReader internal constructor(private val directory: File, private val decode: suspend (Uri, Long) -> Waveform?) {
    constructor(context: Context) : this(File(context.cacheDir, "waveforms"), WaveformDecoder(context)::decode)

    private val recent = LruCache<String, Waveform>(RECENT)
    private val worker = Dispatchers.IO.limitedParallelism(1)

    /** Songs that couldn't be read, so that opening the player again doesn't try for seconds again. A restart does. */
    private val unreadable = LruCache<String, Boolean>(RECENT_FAILURES)

    /** The waveform if it was read lately, without waiting. */
    fun cached(uri: Uri, durationMs: Long): Waveform? = recent[key(uri, durationMs)]

    /** The waveform of the song at [uri], or null when it can't be read. */
    suspend fun read(uri: Uri, durationMs: Long): Waveform? {
        val key = key(uri, durationMs)
        recent[key]?.let { return it }
        if (durationMs <= 0) return null
        return withContext(worker) {
            // Someone else may have asked for it while this waited.
            recent[key]?.let { return@withContext it }
            if (unreadable[key] != null) return@withContext null
            val file = File(directory, key)
            val waveform = load(file) ?: decode(uri, durationMs)?.also { save(file, it) }
            if (waveform != null) recent.put(key, waveform) else unreadable.put(key, true)
            waveform
        }
    }

    // A different song in the same place almost always has another length.
    private fun key(uri: Uri, durationMs: Long): String =
        MessageDigest.getInstance("SHA-1").digest("$uri|$durationMs".toByteArray()).joinToString("") { "%02x".format(it) }

    private fun load(file: File): Waveform? {
        val bytes = runCatching { file.readBytes() }.getOrNull()
        return if (bytes?.size == LEVELS) Waveform(FloatArray(LEVELS) { (bytes[it].toInt() and 0xFF) / 255f }) else null
    }

    private fun save(file: File, waveform: Waveform) {
        try {
            directory.mkdirs()
            // Written beside it and renamed, so a phone that dies meanwhile leaves no half file.
            val draft = File(directory, "${file.name}.tmp")
            draft.writeBytes(ByteArray(LEVELS) { (waveform.levels[it] * 255f).toInt().toByte() })
            if (!draft.renameTo(file)) draft.delete()
            val files = directory.listFiles().orEmpty()
            if (files.size > KEPT_FILES) files.sortedBy { it.lastModified() }.take(files.size - KEPT_FILES * 3 / 4).forEach { it.delete() }
        } catch (_: IOException) {
            // No room or no access: it is read again next time.
        }
    }

    companion object {
        internal const val LEVELS = 160
        private const val RECENT = 8
        private const val RECENT_FAILURES = 200
        internal const val KEPT_FILES = 400
    }
}

/** Decodes moments of a song with Android's own decoders. */
internal class WaveformDecoder(private val context: Context) {
    /** Null when the song can't be read, or takes too long to. */
    suspend fun decode(uri: Uri, durationMs: Long): Waveform? = try {
        withTimeout(TIMEOUT_MS) { listen(uri, durationMs) }
    } catch (e: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // An unsupported format, a missing file, a decoder that gave up: the seek bar does without.
        null
    }

    private suspend fun listen(uri: Uri, durationMs: Long): Waveform? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec.configure(format, null, null, 0)
            codec.start()

            val levels = WaveformLevels(LEVELS, durationMs * 1_000)
            val probes = LEVELS * PROBES_PER_LEVEL
            val info = MediaCodec.BufferInfo()
            val moments = Moments()
            var probe = 0
            var inputDone = false
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            while (true) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val input = codec.dequeueInputBuffer(if (probe == probes) DEQUEUE_US else 0)
                    if (input >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(input))
                        var size = -1
                        while (size < 0 && !(moments.isOver && probe == probes)) {
                            if (moments.isOver) {
                                val at = (probe + 0.5) / probes * durationMs * 1_000
                                extractor.seekTo(at.toLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                moments.begin()
                                probe++
                            }
                            size = extractor.readSampleData(buffer, 0)
                            // Nothing (more) at this place: the song ends here, or is shorter than it says.
                            if (size < 0) moments.end()
                        }
                        if (size >= 0) {
                            val at = extractor.sampleTime
                            val length = if (extractor.advance()) extractor.sampleTime - at else 0
                            codec.queueInputBuffer(input, 0, size, moments.feed(at, length), 0)
                        } else {
                            inputDone = true
                            codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                    }
                }
                val output = codec.dequeueOutputBuffer(info, DEQUEUE_US)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val changed = codec.outputFormat
                    if (changed.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = changed.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else if (output >= 0) {
                    codec.getOutputBuffer(output)?.let { pcm ->
                        pcm.position(info.offset).limit(info.offset + info.size)
                        moments.placeOf(info.presentationTimeUs)?.let { levels.add(it, loudness(pcm, encoding)) }
                    }
                    codec.releaseOutputBuffer(output, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return levels.build()
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    private companion object {
        const val LEVELS = WaveformReader.LEVELS
        const val PROBES_PER_LEVEL = 2
        const val DEQUEUE_US = 5_000L
        const val TIMEOUT_MS = 20_000L
    }
}

/**
 * Joins short moments from all over a song into one stream for a decoder, and tells from the time
 * of the decoder's output where in the song it belongs.
 *
 * The decoder is told made-up times that run on without gaps. Some decoders (Android's own for
 * MP3) take only the first time they are given and count samples from there, so after a jump in the
 * song they would put everything too early; with these times it makes no difference.
 */
internal class Moments {
    private class Moment(val startsUs: Long, val placeUs: Long) {
        /** From when on its sound counts; not yet known while warming up. */
        var countsFromUs = Long.MAX_VALUE
    }

    private val moments = ArrayList<Moment>()
    private var fedUs = 0L
    private var frames = 0
    private var frameLengthUs = 0L

    /** Whether enough was heard at the current place, so that it's time for the next one. */
    var isOver = true
        private set

    /** The next frames come from another place in the song. */
    fun begin() {
        isOver = false
        frames = 0
    }

    /** There is nothing more at this place. */
    fun end() {
        isOver = true
    }

    /** Takes the frame at [placeUs] in the song, [lengthUs] long (0 if unknown), and returns the time to tell the decoder. */
    fun feed(placeUs: Long, lengthUs: Long): Long {
        val timeUs = fedUs
        if (frames == 0) moments += Moment(timeUs, placeUs)
        val moment = moments.last()
        // The first frames after a jump lean on ones the decoder never saw, and come out silent or garbled.
        val warm = frames >= WARM_UP_FRAMES || timeUs - moment.startsUs >= WARM_UP_US
        if (warm && moment.countsFromUs == Long.MAX_VALUE) moment.countsFromUs = timeUs
        if (lengthUs in 1..LONGEST_FRAME_US) frameLengthUs = lengthUs
        fedUs += frameLengthUs
        frames++
        if (frames == MAX_FRAMES || warm && fedUs - moment.countsFromUs >= LISTEN_US) isOver = true
        return timeUs
    }

    /** Where in the song the decoder's output at [timeUs] is from, or null if it doesn't count. */
    fun placeOf(timeUs: Long): Long? {
        val moment = moments.lastOrNull { it.startsUs <= timeUs } ?: return null
        return if (timeUs >= moment.countsFromUs) moment.placeUs + timeUs - moment.startsUs else null
    }

    private companion object {
        const val WARM_UP_FRAMES = 2
        const val WARM_UP_US = 40_000L
        const val LISTEN_US = 60_000L
        const val MAX_FRAMES = 12
        const val LONGEST_FRAME_US = 2_000_000L
    }
}

/** Collects how loud the song is at many moments into [count] evenly spaced levels. */
internal class WaveformLevels(private val count: Int, private val durationUs: Long) {
    private val sums = FloatArray(count)
    private val heard = IntArray(count)

    /** Records the [loudness] (see [loudness]) at [timeUs]. */
    fun add(timeUs: Long, loudness: Float) {
        if (durationUs <= 0 || loudness < 0f) return
        val index = (timeUs * count / durationUs).toInt().coerceIn(0, count - 1)
        sums[index] += loudness
        heard[index]++
    }

    /** Null if too little was heard to draw a song from. */
    fun build(): Waveform? {
        if (heard.count { it > 0 } < count / 2) return null
        val levels = FloatArray(count) { if (heard[it] > 0) sums[it] / heard[it] else -1f }
        // Moments that couldn't be read take the level before them.
        for (i in levels.indices) if (levels[i] < 0f) levels[i] = if (i > 0) levels[i - 1] else levels.first { it >= 0f }
        val loudest = levels.max()
        if (loudest <= 0f) return Waveform(FloatArray(count))
        // Loud modern recordings barely vary; stretching the difference makes the parts visible.
        return Waveform(FloatArray(count) { (levels[it] / loudest).pow(CONTRAST) })
    }

    private companion object {
        const val CONTRAST = 1.35f
    }
}

/** The average loudness (RMS, 0 to 1) of the samples between [pcm]'s position and limit, or -1 if there are none. */
internal fun loudness(pcm: ByteBuffer, encoding: Int): Float {
    pcm.order(ByteOrder.nativeOrder())
    val bytes = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
        else -> 2
    }
    val start = pcm.position()
    val samples = pcm.remaining() / bytes
    if (samples == 0) return -1f
    // A few hundred samples are plenty; an odd step visits both channels.
    val step = (samples / 512).coerceAtLeast(1) or 1
    var sum = 0.0
    var count = 0
    for (i in 0 until samples step step) {
        val at = start + i * bytes
        val value = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> ((pcm.get(at).toInt() and 0xFF) - 128) / 128f
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> pcm.get(at + 2) / 128f
            AudioFormat.ENCODING_PCM_32BIT -> pcm.getInt(at) / 2147483648f
            AudioFormat.ENCODING_PCM_FLOAT -> pcm.getFloat(at).let { if (it.isNaN()) 0f else abs(it).coerceAtMost(1f) }
            else -> pcm.getShort(at) / 32768f
        }
        sum += value * value
        count++
    }
    return sqrt(sum / count).toFloat()
}
