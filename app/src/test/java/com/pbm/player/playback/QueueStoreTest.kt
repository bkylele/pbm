package com.pbm.player.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.pbm.player.data.Track
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QueueStoreTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var store: QueueStore

    private val tracks = (1..3).map { n ->
        Track(
            id = "content://docs/document/song$n",
            uri = Uri.parse("content://docs/document/song$n"),
            title = "Song $n",
            artist = if (n == 2) null else "Artist",
            album = null,
            durationMs = n * 1_000L,
        )
    }

    @Before
    fun setUp() {
        File(context.filesDir, "queue.json").delete()
        context.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        store = QueueStore(context)
    }

    @Test
    fun roundTripsQueueAndPosition() {
        store.saveTracks(tracks)
        store.savePosition(index = 2, positionMs = 42_000, shuffle = true, repeatMode = Player.REPEAT_MODE_ALL)
        val saved = store.load()!!
        assertEquals(tracks, saved.tracks)
        assertEquals(2, saved.index)
        assertEquals(42_000L, saved.positionMs)
        assertEquals(true, saved.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, saved.repeatMode)
    }

    @Test
    fun clampsOutOfRangeValues() {
        store.saveTracks(tracks)
        store.savePosition(index = 99, positionMs = -5, shuffle = false, repeatMode = 1234)
        val saved = store.load()!!
        assertEquals(2, saved.index)
        assertEquals(0L, saved.positionMs)
        assertFalse(saved.shuffle)
        assertEquals(Player.REPEAT_MODE_OFF, saved.repeatMode)
    }

    @Test
    fun missingCorruptOrEmptyQueueLoadsAsNull() {
        assertNull(store.load())
        File(context.filesDir, "queue.json").writeText("garbage")
        assertNull(store.load())
        store.saveTracks(emptyList())
        assertNull(store.load())
    }

    @Test
    fun mediaItemMappingRoundTrips() {
        tracks.forEach { assertEquals(it, it.toMediaItem().toTrack()) }
    }

    @Test
    fun mediaItemWithoutUriHasNoTrack() {
        assertNull(MediaItem.Builder().setMediaId("x").build().toTrack())
    }
}
