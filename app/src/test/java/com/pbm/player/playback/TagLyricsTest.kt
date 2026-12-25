package com.pbm.player.playback

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.pbm.player.data.Track
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.taggedMp3
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TagLyricsTest {

    private fun lyrics(vararg entries: Metadata.Entry) = Metadata(*entries).lyrics()
    private fun time(ms: Int) = byteArrayOf((ms shr 24).toByte(), (ms shr 16).toByte(), (ms shr 8).toByte(), ms.toByte())
    private val utf16 = Charsets.UTF_16LE
    private val mark = byteArrayOf(-1, -2)

    @Test
    fun readsTheLyricsOfAnMp3InEveryEncoding() {
        val latin = byteArrayOf(0) + "engNotes\u0000Olé\nTwo".toByteArray(Charsets.ISO_8859_1)
        val utf8 = byteArrayOf(3) + "eng\u0000Olé\nTwo".toByteArray()
        val wide = byteArrayOf(1) + "eng".toByteArray() + mark + "Notes\u0000".toByteArray(utf16) + mark + "Olé\nTwo\u0000".toByteArray(utf16)
        for (data in listOf(latin, utf8, wide)) {
            assertEquals(listOf("Olé", "Two"), lyrics(BinaryFrame("USLT", data))!!.lines.map { it.text })
        }
    }

    @Test
    fun readsTheTimedLyricsOfAnMp3() {
        val head = byteArrayOf(0) + "eng".toByteArray() + byteArrayOf(2, 1, 0)
        val byLine = head + "One\u0000".toByteArray() + time(1_000) + "Two\u0000".toByteArray() + time(70_000)
        // Some programs time each syllable, with a line break where a new line begins.
        val bySyllable = head + "On\u0000".toByteArray() + time(1_000) + "e\u0000".toByteArray() + time(1_500) + "\nTwo\u0000".toByteArray() + time(70_000)
        for (data in listOf(byLine, bySyllable)) {
            val lyrics = lyrics(BinaryFrame("SYLT", data))!!
            assertTrue(lyrics.isSynced)
            assertEquals(listOf(1_000L to "One", 70_000L to "Two"), lyrics.lines.map { it.startMs to it.text })
        }
    }

    @Test
    fun brokenFramesAreNoLyrics() {
        assertNull(lyrics(BinaryFrame("USLT", byteArrayOf(1, 2)), BinaryFrame("USLT", ByteArray(0)), BinaryFrame("USLT", ByteArray(9))))
        assertNull(lyrics(BinaryFrame("SYLT", ByteArray(7) { 2 }), BinaryFrame("APIC", ByteArray(20))))
    }

    @Test
    fun readsTheLyricsOfFlacOggAndM4aAndPrefersTimedOnes() {
        assertEquals("Hey", lyrics(VorbisComment("TITLE", "No"), VorbisComment("lyrics", "Hey"))!!.lines.single().text)
        assertEquals("Hey", lyrics(TextInformationFrame("USLT", null, listOf("Hey")))!!.lines.single().text)
        assertNull(lyrics(TextInformationFrame("TIT2", null, listOf("Hey"))))
        val both = lyrics(VorbisComment("UNSYNCEDLYRICS", "Hey"), VorbisComment("LYRICS", "[00:01.00]Hey"))!!
        assertTrue(both.isSynced)
        assertFalse(lyrics(VorbisComment("UNSYNCEDLYRICS", "Hey"))!!.isSynced)
    }

    @Test
    fun theOpenSongSharesItsLyrics() {
        val context = RuntimeEnvironment.getApplication()
        val sung = taggedMp3(File(context.cacheDir, "sung.mp3"), "USLT" to byteArrayOf(3) + "eng\u0000[00:01.00]One\n[00:02.00]Two".toByteArray())
        val silent = silentSong(File(context.cacheDir, "silent.wav"))
        val tracks = listOf(sung, silent).map { Track("${Uri.fromFile(it)}", Uri.fromFile(it), it.name, durationMs = 4_000) }
        val player = ExoPlayer.Builder(context).build()
        val shared = TagLyrics().apply { follow(player) }
        fun waitUntil(condition: () -> Boolean) {
            repeat(400) {
                shadowOf(Looper.getMainLooper()).idle()
                if (condition()) return
                Thread.sleep(10)
            }
            throw AssertionError("condition not met in time: ${shared.current.value}, ${player.playerError}")
        }
        try {
            player.setMediaItems(tracks.map { it.toMediaItem() })
            player.prepare()
            waitUntil { shared.current.value != null }
            assertEquals(tracks[0].id, shared.current.value?.trackId)
            assertEquals(listOf("One", "Two"), shared.current.value?.lyrics?.lines?.map { it.text })
            // Another song never shows these.
            player.seekToNext()
            waitUntil { shared.current.value == null }
        } finally {
            player.release()
        }
    }
}
