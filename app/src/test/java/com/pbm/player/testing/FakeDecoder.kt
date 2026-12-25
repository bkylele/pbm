package com.pbm.player.testing

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.PersistableBundle
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Tells ExoPlayer that there is a decoder for everything. Pair it with [FakeDecoder]. */
@OptIn(UnstableApi::class)
internal val anyDecoder = MediaCodecSelector { mimeType, _, _ ->
    listOf(MediaCodecInfo.newInstance("fake", mimeType, mimeType, null, false, true, false, false, false))
}

/**
 * Decodes an [encodedSong], and fails like a real decoder does with a file it can't open or that
 * is damaged.
 */
@OptIn(UnstableApi::class)
internal class FakeDecoder(
    private val format: MediaFormat,
    private var buffersUntilDamage: Int,
    private var buffersWithSound: Int,
    private val isReady: () -> Boolean,
) : MediaCodecAdapter {
    /**
     * Decoders that all behave the same: whether they open, how many buffers (of 100 ms) they take
     * before they break, how many of them hold sound, as in a file that claims to be longer, and
     * when they begin to work.
     */
    class Factory(
        private val opens: Boolean = true,
        private val damagedAfter: Int = Int.MAX_VALUE,
        private val soundIn: Int = Int.MAX_VALUE,
        private val isReady: () -> Boolean = { true },
    ) : MediaCodecAdapter.Factory {
        override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
            if (!opens) throw IOException("can't be decoded")
            return FakeDecoder(configuration.mediaFormat, damagedAfter, soundIn, isReady)
        }
    }

    private val input = ByteBuffer.allocateDirect(64 * 1024)
    private var output: ByteBuffer? = null
    private val info = MediaCodec.BufferInfo()
    private var toldFormat = false

    override fun dequeueInputBufferIndex(): Int = if (output == null && isReady()) 0 else -1
    override fun getInputBuffer(index: Int): ByteBuffer = input.apply { clear() }

    override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) {
        if (buffersUntilDamage-- == 0) {
            // How ExoPlayer recognizes errors from Android's decoders.
            throw IllegalStateException("damaged").apply { stackTrace = arrayOf(StackTraceElement("android.media.MediaCodec", "native", null, -2)) }
        }
        val size = if (buffersWithSound-- > 0) size else 0
        val sound = ByteBuffer.allocateDirect(size * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(size) { sound.putShort((input.get(offset + it) * 100).toShort()) }
        sound.flip()
        output = sound
        info.set(0, size * 2, presentationTimeUs, flags)
    }

    override fun dequeueOutputBufferIndex(bufferInfo: MediaCodec.BufferInfo): Int = when {
        output == null -> MediaCodec.INFO_TRY_AGAIN_LATER
        !toldFormat -> MediaCodec.INFO_OUTPUT_FORMAT_CHANGED.also { toldFormat = true }
        else -> 0.also { bufferInfo.set(info.offset, info.size, info.presentationTimeUs, info.flags) }
    }

    override fun getOutputFormat() = format
    override fun getOutputBuffer(index: Int): ByteBuffer? = output
    override fun releaseOutputBuffer(index: Int, render: Boolean) {
        output = null
    }
    override fun needsReconfiguration() = false
    override fun flush() {
        output = null
    }

    override fun release() = Unit
    override fun releaseOutputBuffer(index: Int, renderTimeStampNs: Long) = throw UnsupportedOperationException()
    override fun queueSecureInputBuffer(index: Int, offset: Int, info: CryptoInfo, presentationTimeUs: Long, flags: Int) =
        throw UnsupportedOperationException()
    override fun setOnFrameRenderedListener(listener: MediaCodecAdapter.OnFrameRenderedListener, handler: Handler) = Unit
    override fun setOutputSurface(surface: Surface) = Unit
    override fun detachOutputSurface() = Unit
    override fun setParameters(params: Bundle) = Unit
    override fun setVideoScalingMode(scalingMode: Int) = Unit
    override fun getMetrics() = PersistableBundle()
    override fun subscribeToVendorParameters(names: List<String>) = Unit
    override fun unsubscribeFromVendorParameters(names: List<String>) = Unit
}

/** A song that needs a decoder (the file says A-law), 8,000 samples a second. */
internal fun encodedSong(file: File, seconds: Int): File {
    val size = seconds * 8_000
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(6).putShort(1).putInt(8_000).putInt(8_000)
        .putShort(1).putShort(8).put("data".toByteArray()).putInt(size)
    file.writeBytes(header.array() + ByteArray(size) { encodedSample(it) })
    return file
}

private fun encodedSample(at: Int) = (at % 97 + 3).toByte()

/** What [FakeDecoder] makes of an [encodedSong]. */
internal fun decodedSamples(count: Int): List<Short> = List(count) { (encodedSample(it) * 100).toShort() }
