package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Decoded sound that waits for its turn, together with the calls that belong between the sounds.
 * Lets a song be decoded to its end long before it is heard to its end.
 */
@OptIn(UnstableApi::class)
internal class SoundQueue {
    sealed interface Entry
    class Offset(val offsetUs: Long) : Entry
    data object Discontinuity : Entry
    class Configure(val config: AudioSink.AudioSinkConfig) : Entry
    class Sound(val timeUs: Long, val data: ByteBuffer, private val frameBytes: Int) : Entry {
        /** When the sound in [data] ends. */
        var endUs = timeUs

        /** What to play next: a short part of [data], the same one until it has been read. */
        var slice: ByteBuffer = EMPTY
            private set
        var sliceTimeUs = timeUs
            private set

        /** Goes on to the next [slice]. False if there is none. */
        fun nextSlice(): Boolean {
            if (!data.hasRemaining()) return false
            val bytes = data.limit()
            val durationUs = (endUs - timeUs).coerceAtLeast(1)
            val size = (bytes * SLICE_US / durationUs / frameBytes * frameBytes).coerceIn(frameBytes.toLong(), data.remaining().toLong()).toInt()
            sliceTimeUs = timeUs + durationUs * data.position() / bytes
            slice = data.duplicate().order(data.order()).apply { limit(position() + size) }
            data.position(data.position() + size)
            return true
        }
    }

    private val entries = ArrayDeque<Entry>()

    /** The sound at the end while it is still being added to, with where the next sample goes. */
    private var open: Sound? = null
    private var openAt = 0

    var bytes = 0
        private set

    fun isEmpty() = entries.isEmpty()

    /** The next entry. A [Sound] stays first until it has been read to its end. */
    fun first(): Entry = entries.first()

    fun removeFirst() {
        val entry = entries.removeFirst()
        if (entry is Sound) {
            bytes -= entry.data.capacity()
            if (entry === open) open = null
        }
    }

    fun add(entry: Entry) {
        open = null
        entries.addLast(entry)
    }

    /** Copies [sound] and marks it as read. Short pieces that follow one another are put together. */
    fun addSound(sound: ByteBuffer, timeUs: Long, durationUs: Long, frameBytes: Int) {
        val size = sound.remaining()
        var target = open
        // The one being read now must not change any more.
        if (target == null || target === entries.first() || openAt + size > target.data.capacity() ||
            abs(timeUs - target.endUs) > MAX_GAP_US
        ) {
            val data = ByteBuffer.allocateDirect(maxOf(size, PIECE_BYTES)).order(ByteOrder.LITTLE_ENDIAN)
            data.limit(0)
            target = Sound(timeUs, data, frameBytes)
            entries.addLast(target)
            bytes += data.capacity()
            open = target
            openAt = 0
        }
        with(target.data) {
            limit(openAt + size)
            position(openAt)
            put(sound)
            openAt += size
            position(0)
        }
        target.endUs = timeUs + durationUs
    }

    /** Forgets the sound and returns the calls between it, in order. */
    fun clear(): List<Entry> {
        val calls = entries.filter { it !is Sound }
        entries.clear()
        open = null
        bytes = 0
        return calls
    }

    private companion object {
        val EMPTY: ByteBuffer = ByteBuffer.allocateDirect(0)
        const val PIECE_BYTES = 64 * 1024

        /**
         * Media3's audio sink takes a whole buffer as soon as it has room for some of it, and plays
         * the rest only when the next one comes. If that takes long, no more than this is missing.
         */
        const val SLICE_US = 50_000L

        /** Far below what Media3 takes for a real gap in the sound (200 ms). */
        const val MAX_GAP_US = 20_000L
    }
}
