package com.pbm.player.testing

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 8 kHz silence, four seconds by default to exceed the player's preload target. */
internal fun silentSong(file: File, durationSeconds: Int = 4): File {
    val samples = 8_000 * durationSeconds
    RandomAccessFile(file, "rw").use { out ->
        fun int32(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
        fun int16(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
        out.writeBytes("RIFF"); int32(36 + samples); out.writeBytes("WAVE")
        out.writeBytes("fmt "); int32(16); int16(1); int16(1); int32(8_000); int32(8_000); int16(1); int16(8)
        out.writeBytes("data"); int32(samples); out.write(ByteArray(samples) { 0x80.toByte() })
    }
    return file
}

/**
 * A 16-bit WAV file in which every sample says where it is from: the song's [number] in the
 * thousands, and a count that goes on from sample to sample.
 */
internal fun numberedSong(file: File, number: Int, seconds: Int, sampleRate: Int = 8_000, channels: Int = 1): File {
    val samples = numberedSamples(number, seconds, sampleRate, channels)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(1).putShort(channels.toShort()).putInt(sampleRate).putInt(sampleRate * 2 * channels)
        .putShort((2 * channels).toShort()).putShort(16).put("data".toByteArray()).putInt(samples.size * 2)
    val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    samples.forEach(data::putShort)
    file.writeBytes(header.array() + data.array())
    return file
}

/** The samples of a [numberedSong]. */
internal fun numberedSamples(number: Int, seconds: Int, sampleRate: Int = 8_000, channels: Int = 1): List<Short> =
    List(seconds * sampleRate * channels) { (number * 1_000 + it % 997).toShort() }
