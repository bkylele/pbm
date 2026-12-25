package com.pbm.player.testing

import java.io.ByteArrayOutputStream
import java.io.File

/** An MP3 file with silent sound data and the ID3 (2.3) [frames], such as "USLT", in front of it. */
internal fun taggedMp3(file: File, vararg frames: Pair<String, ByteArray>): File {
    val tag = ByteArrayOutputStream()
    for ((id, data) in frames) {
        tag.write(id.toByteArray())
        tag.write(byteArrayOf((data.size shr 24).toByte(), (data.size shr 16).toByte(), (data.size shr 8).toByte(), data.size.toByte(), 0, 0))
        tag.write(data)
    }
    val size = tag.size()
    val header = "ID3".toByteArray() + byteArrayOf(3, 0, 0) +
        byteArrayOf((size shr 21 and 0x7f).toByte(), (size shr 14 and 0x7f).toByte(), (size shr 7 and 0x7f).toByte(), (size and 0x7f).toByte())
    // 128 kbit/s, 44.1 kHz: 417 bytes of sound data at a time.
    val sound = ByteArray(417).also { byteArrayOf(-1, 0xFB.toByte(), 0x90.toByte(), 0).copyInto(it) }
    file.outputStream().use { out ->
        out.write(header)
        out.write(tag.toByteArray())
        repeat(200) { out.write(sound) }
    }
    return file
}
