package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Speed of building and sorting a library shaped like a real one ([realisticLibrary]): the work
 * redone on a background thread whenever the songs or a sort order change. Prints the timings;
 * the limits only catch big regressions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibrarySpeedTest {

    @Test
    fun aRealisticLibraryBuildsAndSortsQuickly() {
        for (count in listOf(3_000, 10_000)) {
            val songs = realisticLibrary(count)
            val library = MusicLibrary(songs)
            val names = library.artistNames
            val titles = library.titleSortPrefixes
            val build = medianMs { MusicLibrary(songs) }
            val byArtist = medianMs { sortSongs(library.tracks, SortOrder(SongSortKey.Artist), names, titles) }
            val byAlbum = medianMs { sortSongs(library.tracks, SortOrder(SongSortKey.Album), names, titles) }
            val byTitle = medianMs { sortSongs(library.tracks, SortOrder(SongSortKey.Title), names, titles) }
            val albumsByArtist = medianMs { sortAlbums(library.albums, SortOrder(AlbumSortKey.Artist), names, titles) }
            val sorted = sortSongs(library.tracks, SortOrder(SongSortKey.Artist), names, titles)
            val labels = medianMs { sorted.forEach { sectionLabel(it, SongSortKey.Artist, names, titles) } }
            val titleLabels = medianMs { sorted.forEach { sectionLabel(it, SongSortKey.Title, names, titles) } }
            println(
                "Library speed ($count songs, ${library.artists.size} artists, ${library.albums.size} albums): " +
                    "build=%.1f ms; songs by artist=%.1f ms; by album=%.1f ms; by title=%.1f ms; ".format(build, byArtist, byAlbum, byTitle) +
                    "albums by artist=%.1f ms; artist letters of every song=%.1f ms; title letters=%.1f ms"
                        .format(albumsByArtist, labels, titleLabels),
            )
            assertEquals(count, sorted.size)
            assertTrue("building took $build ms", build < 2_000)
            assertTrue("sorting took $byArtist ms", byArtist < 2_000)
        }
    }
}
