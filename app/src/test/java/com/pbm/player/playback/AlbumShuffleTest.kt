package com.pbm.player.playback

import android.net.Uri
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Shuffle albums": the albums in a random order, each album's songs together and in order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlbumShuffleTest {
    // 300 albums of 10 songs, listed out of order so album order has to come from the albums.
    private val songs = (0 until 300).flatMap { album ->
        (1..10).map { n ->
            Track("$album/$n", Uri.EMPTY, "Song $album.$n", "Artist ${album / 3}", "Album $album", 200_000, trackNumber = n)
        }
    }.shuffled(Random(7))
    private val albums = MusicLibrary(songs).albums

    @Test
    fun eachAlbumPlaysWholeAndInOrder() {
        val played = albumShuffle(albums, Random(1))

        assertEquals(songs.size, played.size)
        assertEquals(songs.map { it.id }.toSet(), played.map { it.id }.toSet())
        val playedAlbums = played.chunked(10)
        for (chunk in playedAlbums) {
            assertEquals(1, chunk.map { it.album }.distinct().size)
            assertEquals((1..10).toList(), chunk.map { it.trackNumber })
        }
        assertEquals(albums.size, playedAlbums.map { it.first().album }.distinct().size)
    }

    @Test
    fun theAlbumOrderIsRandom() {
        fun albumOrder(seed: Int) = albumShuffle(albums, Random(seed)).map { it.album }.distinct()

        assertNotEquals(albums.map { it.title }, albumOrder(1))
        assertNotEquals(albumOrder(1), albumOrder(2))
    }
}
