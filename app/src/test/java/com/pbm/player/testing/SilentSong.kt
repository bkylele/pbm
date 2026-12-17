package com.pbm.player.testing

import java.io.File
import java.io.RandomAccessFile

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
