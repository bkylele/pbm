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
    fun libraryBuildsAndSortsQuickly() {
        val libraries = listOf(
            "3,000 realistic songs" to realisticLibrary(3_000),
            "10,000 realistic songs" to realisticLibrary(10_000),
            // Few artists, many albums, and many songs with tags missing.
            "10,000 gappy songs" to generateSongs(10_000),
        )
        for ((name, songs) in libraries) {
            val library = MusicLibrary(songs)
            val names = library.artistNames
            val titles = library.titleSortPrefixes
            val report = StringBuilder()
            fun timed(what: String, block: () -> Unit) {
                val ms = medianMs(warmUp = 1, runs = 3, block = block)
                report.append("$what=%.1f ms; ".format(ms))
                assertTrue("$name: $what took $ms ms", ms < 2_000)
            }
            assertEquals(name, songs.size, library.albums.sumOf { it.tracks.size })
            timed("build") { MusicLibrary(songs) }
            for (key in SongSortKey.entries) for (reversed in listOf(false, true)) {
                timed("songs.$key.$reversed") { assertEquals(songs.size, sortSongs(library.tracks, SortOrder(key, reversed), names, titles).size) }
            }
            for (key in AlbumSortKey.entries) for (reversed in listOf(false, true)) {
                timed("albums.$key.$reversed") { sortAlbums(library.albums, SortOrder(key, reversed), names, titles) }
            }
            for (key in ArtistSortKey.entries) for (reversed in listOf(false, true)) {
                timed("artists.$key.$reversed") { sortArtists(library.artists, SortOrder(key, reversed), names) }
            }
            val sorted = sortSongs(library.tracks, SortOrder(SongSortKey.Artist), names, titles)
            timed("artist letters of every song") { sorted.forEach { sectionLabel(it, SongSortKey.Artist, names, titles) } }
            timed("title letters") { sorted.forEach { sectionLabel(it, SongSortKey.Title, names, titles) } }
            println("Library speed ($name, ${library.artists.size} artists, ${library.albums.size} albums): $report")
        }
    }
}
