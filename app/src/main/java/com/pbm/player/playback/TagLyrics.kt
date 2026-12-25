package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.pbm.player.data.Lyrics
import com.pbm.player.data.parseLyrics
import com.pbm.player.data.syncedLyrics
import java.nio.ByteBuffer
import java.nio.charset.Charset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The lyrics stored inside the current song's file. The player reads a file's tags anyway when it
 * opens it, so the service shares them with the UI instead of having the file read a second time.
 */
class TagLyrics {
    data class OfSong(val trackId: String, val lyrics: Lyrics)

    private val _current = MutableStateFlow<OfSong?>(null)
    val current: StateFlow<OfSong?> = _current.asStateFlow()

    /** Follows what [player] has open. */
    @OptIn(UnstableApi::class)
    internal fun follow(player: Player) = player.addListener(object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (!events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) return
            val trackId = player.currentMediaItem?.mediaId
            val lyrics = player.currentTracks.groups.firstNotNullOfOrNull { group ->
                (0 until group.length).firstNotNullOfOrNull { group.getTrackFormat(it).metadata?.lyrics() }
            }
            _current.value = if (trackId != null && lyrics != null) OfSong(trackId, lyrics) else null
        }
    })
}

/** The lyrics among a file's tags. A file may hold several; those that follow the music win. */
@OptIn(UnstableApi::class)
internal fun Metadata.lyrics(): Lyrics? {
    val found = (0 until length()).mapNotNull { index ->
        when (val entry = get(index)) {
            is BinaryFrame -> when (entry.id) { // MP3
                "USLT" -> unsyncedFrame(entry.data)
                "SYLT" -> syncedFrame(entry.data)
                else -> null
            }
            is VorbisComment -> if (entry.key.uppercase() in LYRICS_KEYS) parseLyrics(entry.value) else null // FLAC, Ogg, Opus
            is TextInformationFrame -> { // M4A; MP3 files of some programs
                val isLyrics = entry.id == "USLT" || entry.id == "TXXX" && entry.description?.uppercase() in LYRICS_KEYS
                if (isLyrics) parseLyrics(entry.values.first()) else null
            }
            is InternalFrame -> if (entry.description.uppercase() in LYRICS_KEYS) parseLyrics(entry.text) else null
            else -> null
        }
    }
    return found.firstOrNull { it.isSynced } ?: found.firstOrNull()
}

/** ID3's USLT: how the text is encoded, a language, a description, and the text. */
private fun unsyncedFrame(data: ByteArray): Lyrics? {
    if (data.size < 5) return null
    val buffer = ByteBuffer.wrap(data)
    val text = Id3Text(buffer.get().toInt())
    buffer.position(4)
    text.read(buffer)
    return parseLyrics(text.read(buffer))
}

/** ID3's SYLT: a header, then pieces of text (lines, words or syllables), each with its time. */
private fun syncedFrame(data: ByteArray): Lyrics? {
    if (data.size < 7) return null
    val buffer = ByteBuffer.wrap(data)
    val text = Id3Text(buffer.get().toInt())
    buffer.position(4)
    if (buffer.get().toInt() != TIMES_IN_MS) return null
    buffer.position(6)
    text.read(buffer)
    val pieces = ArrayList<Lyrics.Line>()
    while (buffer.hasRemaining()) {
        val piece = text.read(buffer)
        if (buffer.remaining() < 4) break
        pieces += Lyrics.Line(buffer.int.toLong() and 0xffffffffL, piece)
    }
    // Pieces smaller than a line mark where a new line begins.
    val lines = if (pieces.none { '\n' in it.text }) pieces else pieces.fold(ArrayList<Lyrics.Line>()) { lines, piece ->
        val last = lines.lastOrNull()
        if (last == null || piece.text.startsWith('\n') || last.text.endsWith('\n')) lines += piece
        else lines[lines.lastIndex] = last.copy(text = last.text + piece.text)
        lines
    }
    val cleaned = lines.map { it.copy(text = it.text.trim()) }
    return if (cleaned.any { it.text.isNotEmpty() }) syncedLyrics(cleaned) else null
}

/** Reads ID3 texts one after another; each ends with a zero or with the data. */
private class Id3Text(encoding: Int) {
    private val charset: Charset = when (encoding) {
        1 -> Charsets.UTF_16 // Says itself which byte comes first.
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }
    private val zeroBytes = if (encoding == 1 || encoding == 2) 2 else 1

    fun read(buffer: ByteBuffer): String {
        val start = buffer.position()
        var end = start
        while (end + zeroBytes <= buffer.limit() && (0 until zeroBytes).any { buffer.get(end + it) != 0.toByte() }) end += zeroBytes
        if (end + zeroBytes > buffer.limit()) end = buffer.limit()
        val text = String(buffer.array(), start, end - start, charset)
        buffer.position(minOf(end + zeroBytes, buffer.limit()))
        return text
    }
}

private val LYRICS_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")
private const val TIMES_IN_MS = 2
