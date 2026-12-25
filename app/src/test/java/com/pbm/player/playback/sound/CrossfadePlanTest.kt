package com.pbm.player.playback.sound

import android.net.Uri
import com.pbm.player.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CrossfadePlanTest {
    private fun song(album: String?, number: Int?, disc: Int? = null, path: String = "Artist/$album/$number.mp3", albumArtist: String? = "Artist") =
        Track(path, Uri.EMPTY, "Song", "Artist", album, 1_000, albumArtist = albumArtist, trackNumber = number, discNumber = disc, path = path)

    @Test
    fun consecutiveTrackNumbersBelongTogetherInAnyOrderOfPlay() {
        val first = song("A", 3)
        assertTrue(first.isFollowedOnAlbumBy(song("A", 4), inPlaylistOrder = false))
        assertTrue(first.isFollowedOnAlbumBy(song("A", 4), inPlaylistOrder = true))
        assertFalse(first.isFollowedOnAlbumBy(song("A", 5), inPlaylistOrder = true))
        assertFalse(first.isFollowedOnAlbumBy(song("A", 2), inPlaylistOrder = true))
        assertFalse(first.isFollowedOnAlbumBy(first, inPlaylistOrder = true))
    }

    @Test
    fun anotherAlbumIsNeverAContinuation() {
        assertFalse(song("A", 3).isFollowedOnAlbumBy(song("B", 4), inPlaylistOrder = true))
        assertFalse(song("A", 3).isFollowedOnAlbumBy(song("A", 4, albumArtist = "Other"), inPlaylistOrder = true))
        // Songs without an album tag are not an album.
        assertFalse(song(null, 3).isFollowedOnAlbumBy(song(null, 4), inPlaylistOrder = true))
        assertFalse(song(" ", 3).isFollowedOnAlbumBy(song(" ", 4), inPlaylistOrder = true))
    }

    @Test
    fun theNextDiscContinuesTheAlbum() {
        val last = song("A", 12, disc = 1)
        assertTrue(last.isFollowedOnAlbumBy(song("A", 1, disc = 2), inPlaylistOrder = false))
        assertFalse(last.isFollowedOnAlbumBy(song("A", 1, disc = 3), inPlaylistOrder = false))
        assertFalse(last.isFollowedOnAlbumBy(song("A", 13, disc = 2), inPlaylistOrder = false))
    }

    @Test
    fun withoutTrackNumbersThePlaylistOrderDecides() {
        val a = song("A", null, path = "A/1 one.mp3")
        val b = song("A", null, path = "A/2 two.mp3")
        assertTrue(a.isFollowedOnAlbumBy(b, inPlaylistOrder = true))
        assertFalse(b.isFollowedOnAlbumBy(a, inPlaylistOrder = true))
        assertFalse("shuffled next to each other", a.isFollowedOnAlbumBy(b, inPlaylistOrder = false))
    }

    @Test
    fun aCrossfadeTakesAtMostHalfOfEitherSong() {
        assertEquals(12_000, crossfadeMs(12, 180_000, 200_000))
        assertEquals(10_000, crossfadeMs(12, 20_000, 200_000))
        assertEquals(4_000, crossfadeMs(12, 200_000, 8_000))
        assertEquals(0, crossfadeMs(12, 200_000, 900))
        assertEquals(0, crossfadeMs(0, 200_000, 200_000))
    }
}
