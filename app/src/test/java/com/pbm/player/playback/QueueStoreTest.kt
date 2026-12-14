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
            albumArtist = if (n == 1) "Various" else null,
            trackNumber = n,
            discNumber = if (n == 3) 2 else null,
            year = if (n == 2) null else 2000 + n,
            path = if (n == 1) "" else "Artist/Album/0$n Song.mp3",
            dateAddedMs = if (n == 1) 0L else n * 1_000_000L,
            artworkUri = if (n == 2) null else Uri.parse("content://docs/document/cover$n"),
        )
    }

    @Before
    fun setUp() {
        File(context.filesDir, "queue.json").delete()
        File(context.filesDir, "queue_history.json").delete()
        context.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        store = QueueStore(context)
    }

    @Test
    fun roundTripsQueueAndPosition() {
        store.saveTracks(tracks)
        store.savePosition(tracks[2].id, index = 2, positionMs = 42_000, shuffle = true, repeatMode = Player.REPEAT_MODE_ALL)
        val saved = store.load()!!
        assertEquals(tracks, saved.tracks)
        assertEquals(2, saved.index)
        assertEquals(42_000L, saved.positionMs)
        assertEquals(true, saved.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, saved.repeatMode)
    }

    @Test
    fun roundTripsTheShuffleOrderAndRejectsOneThatDoesNotFit() {
        store.saveTracks(tracks, shuffleOrder = listOf(2, 0, 1))
        assertEquals(listOf(2, 0, 1), store.load()!!.shuffleOrder)
        store.saveTracks(tracks, shuffleOrder = listOf(2, 2, 1))
        assertNull(store.load()!!.shuffleOrder)
        store.saveTracks(tracks)
        assertNull(store.load()!!.shuffleOrder)
    }

    @Test
    fun roundTripsManualQueueOccurrencesAndResumesTheExactDuplicate() {
        val entryIds = mapOf(1 to "queued-a", 2 to "queued-b")
        store.saveTracks(listOf(tracks[0], tracks[1], tracks[1]), shuffleOrder = listOf(0, 2, 1), entryIds = entryIds)
        store.savePosition(tracks[1].id, index = 2, positionMs = 1234, shuffle = true,
            repeatMode = Player.REPEAT_MODE_OFF, entryId = "queued-b")

        val saved = store.load()!!
        assertEquals(entryIds, saved.entryIds)
        assertEquals(2, saved.index)
        assertEquals(1234L, saved.positionMs)
        assertEquals(listOf(0, 2, 1), saved.shuffleOrder)
    }

    @Test
    fun savesAndClearsHistorySeparatelyFromTheSelectedPlaylist() {
        val contextIds = mapOf(0 to "context:a", 1 to "context:b", 2 to "context:c")
        store.saveTracks(tracks, contextEntryIds = contextIds)
        val history = listOf(
            HistoryVisit("visit-1", "context:a", tracks[0]),
            HistoryVisit("visit-2", "manual-request", tracks[1]),
            HistoryVisit("visit-3", "context:a", tracks[0]),
        )
        store.saveHistory(history)

        assertEquals(history, store.loadHistory())
        assertEquals(contextIds, store.load()!!.contextEntryIds)
        store.saveHistory(emptyList())
        assertEquals(emptyList<HistoryVisit>(), store.loadHistory())
        assertEquals(tracks, store.load()!!.tracks)
    }

    @Test
    fun rewindingAcrossHistoryBlocksKeepsEarlierSnapshotsReadable() {
        val history = PlaybackHistory()
        repeat(70) { index -> history.remember(tracks[index % tracks.size].toMediaItem(), index) }
        val original = history.visits.value
        val replay = history.rewind(original[32].entryId)
        assertEquals(original.drop(32), replay)
        assertEquals(original.take(32), history.visits.value)

        history.remember(tracks[0].toMediaItem(), 0)
        assertEquals(33, history.visits.value.size)
        assertEquals(original[32].entryId, replay!!.first().entryId)
        assertEquals(70, original.rows.size)
    }

    @Test
    fun clampsOutOfRangeValues() {
        store.saveTracks(tracks)
        store.savePosition(tracks[2].id, index = 99, positionMs = -5, shuffle = false, repeatMode = 1234)
        val saved = store.load()!!
        assertEquals(2, saved.index)
        assertEquals(0L, saved.positionMs)
        assertFalse(saved.shuffle)
        assertEquals(Player.REPEAT_MODE_OFF, saved.repeatMode)
    }

    @Test
    fun findsTheSavedTrackWhenTheIndexIsStale() {
        // Position saved for a newer queue whose track list never made it to disk.
        store.saveTracks(tracks)
        store.savePosition(tracks[1].id, index = 0, positionMs = 7_000, shuffle = false, repeatMode = Player.REPEAT_MODE_OFF)
        val saved = store.load()!!
        assertEquals(1, saved.index)
        assertEquals(7_000L, saved.positionMs)
    }

    @Test
    fun startsFromTheTopWhenTheSavedTrackIsGone() {
        store.saveTracks(tracks)
        store.savePosition("content://docs/document/gone", index = 1, positionMs = 7_000, shuffle = false, repeatMode = Player.REPEAT_MODE_OFF)
        val saved = store.load()!!
        assertEquals(0, saved.index)
        assertEquals(0L, saved.positionMs)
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
    fun loadsAQueueSavedBeforeTheNewFields() {
        File(context.filesDir, "queue.json").writeText(
            """{"version":1,"tracks":[{"id":"content://docs/document/old","title":"Old","artist":"A","durationMs":5}]}""",
        )
        val saved = store.load()!!
        assertEquals(listOf(Track("content://docs/document/old", Uri.parse("content://docs/document/old"), "Old", "A", null, 5)), saved.tracks)
    }

    @Test
    fun mediaItemWithoutUriHasNoTrack() {
        assertNull(MediaItem.Builder().setMediaId("x").build().toTrack())
    }
}
