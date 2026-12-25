package com.pbm.player.data

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrackCacheTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val folder = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
    private lateinit var cache: TrackCache

    private val tracks = listOf(
        Track(
            id = "content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fa.mp3",
            uri = Uri.parse("content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fa.mp3"),
            title = "Song \"A\" — ünïcode",
            artist = "Artist",
            album = "Album",
            durationMs = 215_000,
            albumArtist = "Various",
            trackNumber = 3,
            discNumber = 2,
            year = 2004,
            path = "Artist/Album/a.mp3",
            dateAddedMs = 1_700_000_000_000L,
            artworkUri = Uri.parse("content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fcover.jpg"),
            lyricsUri = Uri.parse("content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fsong.lrc"),
            modifiedMs = 1_690_000_000_000L,
            sizeBytes = 4_321_000L,
        ),
        Track(
            id = "content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fb.flac",
            uri = Uri.parse("content://docs/tree/primary%3AMusic/document/primary%3AMusic%2Fb.flac"),
            title = "b",
            artist = null,
            album = null,
            durationMs = 0,
        ),
    )

    @Before
    fun setUp() {
        cache = TrackCache(context)
        runBlocking { cache.clear() }
    }

    @Test
    fun roundTripsTracksAndFolderName() = runBlocking {
        cache.save(folder, "Music", tracks)
        val entry = cache.load(folder)!!
        assertEquals("Music", entry.folderName)
        assertEquals(tracks, entry.tracks)
    }

    @Test
    fun keepsNullFieldsNull() = runBlocking {
        cache.save(folder, null, tracks)
        val entry = cache.load(folder)!!
        assertNull(entry.folderName)
        assertNull(entry.tracks[1].artist)
        assertNull(entry.tracks[1].album)
    }

    @Test
    fun anOlderCacheStillShowsItsSongsButHasEveryFileReadAgain() = runBlocking {
        File(context.filesDir, "library_cache.json").writeText(
            """{"version":1,"folder":"$folder","folderName":"Music","tracks":[{"id":"x","title":"Old","durationMs":1,"dateAddedMs":1234,"modifiedMs":99}]}""",
        )
        val track = cache.load(folder)!!.tracks.single()
        // Shown right away and keeping its date added...
        assertEquals("Old", track.title)
        assertEquals(1234L, track.dateAddedMs)
        // ...but never counted as unchanged, so the next scan reads its tags again.
        assertEquals(0L, track.modifiedMs)
    }

    @Test
    fun keepsAUriThatDiffersFromTheId() = runBlocking {
        val track = Track("custom-id-1", Uri.parse("content://elsewhere/song.mp3"), "Song")
        cache.save(folder, "Music", listOf(track))
        assertEquals(listOf(track), cache.load(folder)!!.tracks)
    }

    @Test
    fun ignoresCacheOfAnotherFolder() = runBlocking {
        cache.save(folder, "Music", tracks)
        assertNull(cache.load(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APodcasts")))
    }

    @Test
    fun missingOrCorruptCacheLoadsAsNull() = runBlocking {
        assertNull(cache.load(folder))
        File(context.filesDir, "library_cache.json").writeText("{ not json")
        assertNull(cache.load(folder))
    }

    @Test
    fun clearForgetsTheCache() = runBlocking {
        cache.save(folder, "Music", tracks)
        cache.clear()
        assertNull(cache.load(folder))
    }
}
