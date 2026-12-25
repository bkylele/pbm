package com.pbm.player.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A song's lyrics. With [isSynced], each line knows when it is sung; otherwise the times are all 0. */
@Immutable
data class Lyrics(val lines: List<Line>, val isSynced: Boolean) {
    /** An empty [text] in synced lyrics is a part without singing. */
    @Immutable
    data class Line(val startMs: Long, val text: String)

    /** The line sung at [positionMs], or -1 before the first one. */
    fun lineAt(positionMs: Long): Int {
        if (!isSynced) return -1
        val found = lines.binarySearchBy(positionMs) { it.startMs }
        return if (found >= 0) found else -found - 2
    }
}

/**
 * Reads lyrics as programs write them into `.lrc` files and tags: either plain text, or the LRC
 * format, in which each line begins with one or more times ("[01:23.45]"). Null if there is no text.
 */
fun parseLyrics(text: String): Lyrics? {
    val timed = ArrayList<Lyrics.Line>()
    val plain = ArrayList<String>()
    var offsetMs = 0L
    for (raw in text.lineSequence()) {
        var rest = raw.trim().removePrefix("\uFEFF")
        val times = ArrayList<Long>()
        while (true) {
            val time = LINE_TIME.matchAt(rest, 0) ?: break
            times += time.milliseconds()
            rest = rest.substring(time.range.last + 1).trimStart()
        }
        val info = if (times.isEmpty()) INFO.matchEntire(rest) else null
        if (info != null) {
            // "[ar:Someone]" and the like describe the file. A positive offset shows lines earlier.
            if (info.groupValues[1].equals("offset", ignoreCase = true)) offsetMs = info.groupValues[2].trim().toLongOrNull() ?: 0L
            continue
        }
        // Some files also time each word: "<01:23.45>".
        rest = rest.replace(WORD_TIME, "").trim()
        if (times.isEmpty()) plain += rest else times.mapTo(timed) { Lyrics.Line(it, rest) }
    }
    if (timed.any { it.text.isNotEmpty() }) return syncedLyrics(timed.map { it.copy(startMs = (it.startMs - offsetMs).coerceAtLeast(0)) })
    val lines = plain.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
    return if (lines.isEmpty()) null else Lyrics(lines.map { Lyrics.Line(0, it) }, isSynced = false)
}

/** Lines sung at the same time (such as a translation) become one. */
internal fun syncedLyrics(lines: List<Lyrics.Line>): Lyrics = Lyrics(
    lines.groupBy { it.startMs }.toSortedMap().map { (startMs, same) ->
        Lyrics.Line(startMs, same.map { it.text }.filter { it.isNotEmpty() }.joinToString("\n"))
    },
    isSynced = true,
)

/** The lyrics in the file at [uri], or null if it can't be read or is empty. */
suspend fun readLyrics(context: Context, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
    try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(MAX_LYRICS_BYTES)
            var size = 0
            while (size < buffer.size) {
                val read = input.read(buffer, size, buffer.size - size)
                if (read < 0) break
                size += read
            }
            buffer.copyOf(size)
        }
        bytes?.let { parseLyrics(it.decodeText()) }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        // What document providers throw for a file that is gone (see PlaybackPreloadCache).
        null
    }
}

/** Text files don't say how they are encoded: UTF-8 can be told from the older ways to write letters. */
internal fun ByteArray.decodeText(): String {
    fun startsWith(vararg start: Int) = size >= start.size && start.indices.all { this[it] == start[it].toByte() }
    if (startsWith(0xFF, 0xFE)) return String(this, 2, size - 2, Charsets.UTF_16LE)
    if (startsWith(0xFE, 0xFF)) return String(this, 2, size - 2, Charsets.UTF_16BE)
    return try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(this)).toString()
    } catch (_: CharacterCodingException) {
        String(this, Charset.forName("windows-1252"))
    }
}

private fun MatchResult.milliseconds(): Long {
    val (minutes, seconds, fraction) = destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').take(3).toLong()
}

private val LINE_TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val WORD_TIME = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

/** Only the names that programs write: "[Chorus: Someone]" is part of the lyrics. */
private val INFO = Regex("""\[(ti|ar|al|au|lr|by|re|ve|tool|la|id|#|offset|length):([^\]]*)]""", RegexOption.IGNORE_CASE)

/** Far more than any song's lyrics; keeps a mislabeled file from filling the memory. */
private const val MAX_LYRICS_BYTES = 512 * 1024
