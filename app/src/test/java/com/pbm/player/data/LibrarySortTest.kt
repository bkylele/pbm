package com.pbm.player.data

import android.net.Uri
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibrarySortTest {

    private fun song(
        id: String,
        title: String = id,
        artist: String? = null,
        album: String? = null,
        track: Int? = null,
        year: Int? = null,
        added: Long = 0L,
        path: String = "f/$id.mp3",
        albumArtist: String? = null,
    ) = Track(
        id = id,
        uri = Uri.parse("content://docs/$id"),
        title = title,
        artist = artist,
        album = album,
        trackNumber = track,
        year = year,
        dateAddedMs = added,
        path = path,
        albumArtist = albumArtist,
    )

    private fun ids(tracks: List<Track>) = tracks.map { it.id }

    // --- Songs ---

    @Test
    fun songsByTitleIgnoreCaseAndAccents() {
        val songs = listOf(song("1", "zebra"), song("2", "Émile"), song("3", "apple"), song("4", "Eagle"))
        assertEquals(listOf("3", "4", "2", "1"), ids(sortSongs(songs, SortOrder(SongSortKey.Title))))
        assertEquals(listOf("1", "2", "4", "3"), ids(sortSongs(songs, SortOrder(SongSortKey.Title, reversed = true))))
    }

    @Test
    fun songTitleTiesBreakByArtistAlbumPathAndStayAscendingWhenReversed() {
        val songs = listOf(
            song("1", "Same", artist = "B", album = "x"),
            song("2", "Same", artist = "A", album = "y"),
            song("3", "Same", artist = "A", album = "x", path = "z/3.mp3"),
            song("4", "Same", artist = "A", album = "x", path = "a/4.mp3"),
        )
        val expected = listOf("4", "3", "2", "1")
        assertEquals(expected, ids(sortSongs(songs, SortOrder(SongSortKey.Title))))
        assertEquals(expected, ids(sortSongs(songs, SortOrder(SongSortKey.Title, reversed = true))))
    }

    @Test
    fun songsByAlbumKeepAlbumsTogetherAndInTrackOrder() {
        val songs = listOf(
            song("b2", album = "B", artist = "X", track = 2),
            song("a1", album = "A", artist = "X", track = 1),
            song("b1", album = "B", artist = "X", track = 1),
            song("a2", album = "A", artist = "X", track = 2),
            song("n", album = null),
        )
        assertEquals(listOf("a1", "a2", "b1", "b2", "n"), ids(sortSongs(songs, SortOrder(SongSortKey.Album))))
        // Reversal flips the album only: tracks stay 1, 2; unknown stays last.
        assertEquals(listOf("b1", "b2", "a1", "a2", "n"), ids(sortSongs(songs, SortOrder(SongSortKey.Album, true))))
    }

    @Test
    fun sameAlbumTitleInDifferentFoldersStaysApart() {
        val songs = listOf(
            song("1", album = "Hits", track = 1, path = "A/1.mp3"),
            song("2", album = "Hits", track = 1, path = "B/2.mp3"),
            song("3", album = "Hits", track = 2, path = "A/3.mp3"),
            song("4", album = "Hits", track = 2, path = "B/4.mp3"),
        )
        assertEquals(listOf("1", "3", "2", "4"), ids(sortSongs(songs, SortOrder(SongSortKey.Album))))
        assertEquals(listOf("1", "3", "2", "4"), ids(sortSongs(songs, SortOrder(SongSortKey.Album, true))))
    }

    @Test
    fun songsByArtistThenAlbum() {
        val songs = listOf(
            song("1", artist = "bob", album = "Z", track = 1),
            song("2", artist = "Ann", album = "Y", track = 2),
            song("3", artist = "Ann", album = "Y", track = 1),
            song("4", artist = "Ann", album = "X", track = 1),
            song("5", artist = null),
        )
        assertEquals(listOf("4", "3", "2", "1", "5"), ids(sortSongs(songs, SortOrder(SongSortKey.Artist))))
        assertEquals(listOf("1", "4", "3", "2", "5"), ids(sortSongs(songs, SortOrder(SongSortKey.Artist, true))))
    }

    @Test
    fun songsByYearUnknownLastInBothDirections() {
        val songs = listOf(
            song("none", year = null),
            song("new", year = 2020),
            song("old", year = 1970),
            song("old2", year = 1970),
        )
        assertEquals(listOf("old", "old2", "new", "none"), ids(sortSongs(songs, SortOrder(SongSortKey.Year))))
        assertEquals(listOf("new", "old", "old2", "none"), ids(sortSongs(songs, SortOrder(SongSortKey.Year, true))))
    }

    @Test
    fun songsWithAnUnknownDateAddedAreLastInBothDirections() {
        val songs = listOf(song("unknown", added = 0), song("new", added = 20), song("old", added = 10))
        assertEquals(listOf("old", "new", "unknown"), ids(sortSongs(songs, SortOrder(SongSortKey.DateAdded))))
        assertEquals(listOf("new", "old", "unknown"), ids(sortSongs(songs, SortOrder(SongSortKey.DateAdded, true))))
    }

    @Test
    fun unknownTitleOrArtistLast() {
        val songs = listOf(song("blank", title = " "), song("t", title = "T", artist = null), song("s", title = "S", artist = "A"))
        assertEquals(listOf("s", "t", "blank"), ids(sortSongs(songs, SortOrder(SongSortKey.Title))))
        assertEquals(listOf("t", "s", "blank"), ids(sortSongs(songs, SortOrder(SongSortKey.Title, true))))
        assertEquals("s", sortSongs(songs, SortOrder(SongSortKey.Artist, true)).first().id)
    }

    // --- Albums ---

    private fun library() = MusicLibrary(
        listOf(
            song("1", artist = "Zed", album = "Beta", year = 2000, added = 30, albumArtist = "Zed"),
            song("2", artist = "Ann", album = "alpha", year = 2010, added = 10, albumArtist = "Ann"),
            song("3", artist = "Ann", album = "Gamma", year = null, added = 20, albumArtist = "Ann"),
            song("4", artist = "x", album = "Älpha", year = 1990, added = 5, path = "k/4.mp3"),
            song("5", artist = null, album = null, year = null, added = 1, path = "u/5.mp3"),
        ),
    )

    private fun titles(albums: List<Album>) = albums.map { it.title }

    @Test
    fun albumsByTitle() {
        val albums = library().albums
        assertEquals(listOf("alpha", "Älpha", "Beta", "Gamma", null), titles(albums))
        assertEquals(
            listOf("Gamma", "Beta", "alpha", "Älpha", null),
            titles(sortAlbums(albums, SortOrder(AlbumSortKey.Title, true))),
        )
    }

    @Test
    fun albumsByArtistWithTitleTies() {
        val albums = library().albums
        assertEquals(listOf("alpha", "Gamma", "Älpha", "Beta", null), titles(sortAlbums(albums, SortOrder(AlbumSortKey.Artist))))
        // Reversed: artists Z to A, ties still by title; the album without an artist is last.
        assertEquals(
            listOf("Beta", "Älpha", "alpha", "Gamma", null),
            titles(sortAlbums(albums, SortOrder(AlbumSortKey.Artist, true))),
        )
    }

    @Test
    fun albumsByYearAndDateAdded() {
        val albums = library().albums
        assertEquals(listOf("Älpha", "Beta", "alpha", "Gamma", null), titles(sortAlbums(albums, SortOrder(AlbumSortKey.Year))))
        assertEquals(listOf("alpha", "Beta", "Älpha", "Gamma", null), titles(sortAlbums(albums, SortOrder(AlbumSortKey.Year, true))))
        assertEquals(listOf(null, "Älpha", "alpha", "Gamma", "Beta"), titles(sortAlbums(albums, SortOrder(AlbumSortKey.DateAdded))))
        assertEquals(listOf("Beta", "Gamma", "alpha", "Älpha", null), titles(sortAlbums(albums, SortOrder(AlbumSortKey.DateAdded, true))))
    }

    @Test
    fun albumTiesFallBackToIdAndStayAscendingWhenReversed() {
        val albums = MusicLibrary(
            listOf(
                song("1", album = "Same", year = 2000, path = "b/1.mp3"),
                song("2", album = "Same", year = 2000, path = "a/2.mp3"),
            ),
        ).albums
        val asc = sortAlbums(albums, SortOrder(AlbumSortKey.Year)).map { it.id }
        assertEquals(albums.map { it.id }.sorted(), asc)
        assertEquals(asc, sortAlbums(albums, SortOrder(AlbumSortKey.Year, true)).map { it.id })
    }

    // --- Artists ---

    @Test
    fun artistsByNameAndCounts() {
        val library = MusicLibrary(
            listOf(
                song("1", artist = "bob", album = "A"),
                song("2", artist = "bob", album = "B"),
                song("3", artist = "bob", album = "B"),
                song("4", artist = "Ann", album = "C"),
                song("5", artist = "Cy", album = "C"),
                song("6", artist = "Cy", album = "D"),
                song("7", artist = null),
            ),
        )
        val artists = library.artists
        fun names(order: SortOrder<ArtistSortKey>) = sortArtists(artists, order).map { it.name }
        // Ann and Cy are both contributors to the compilation. Only Bob (with two solo albums)
        // and Cy (with one solo album) have artist pages.
        assertEquals(listOf("bob", "Cy"), names(SortOrder(ArtistSortKey.Name)))
        assertEquals(listOf("Cy", "bob"), names(SortOrder(ArtistSortKey.Name, true)))
        assertEquals(listOf("Cy", "bob"), names(SortOrder(ArtistSortKey.SongCount)))
        assertEquals(listOf("bob", "Cy"), names(SortOrder(ArtistSortKey.SongCount, true)))
        assertEquals(listOf("Cy", "bob"), names(SortOrder(ArtistSortKey.AlbumCount)))
        assertEquals(listOf("bob", "Cy"), names(SortOrder(ArtistSortKey.AlbumCount, true)))
    }

    // --- Every order ---

    /** Songs with every kind of gap: no title, artist, album, year or date added, and many ties. */
    private val gappy = generateSongs(600).mapIndexed { i, song ->
        song.copy(
            title = if (i % 17 == 0) " " else song.title.take(7),
            // Whole albums without a year or a date, so albums miss them too.
            year = if (song.album?.endsWith('1') == true) null else song.year,
            dateAddedMs = if (song.album?.endsWith('2') == true || i % 13 == 0) 0L else song.dateAddedMs,
        )
    }

    /**
     * Sorting [items], however they come in, gives one result: all of them, the ones for which
     * [isMissing] says they have no value to sort by at the end.
     */
    private fun <T> assertOrder(name: String, items: List<T>, isMissing: ((T) -> Boolean)?, sort: (List<T>) -> List<T>) {
        val sorted = sort(items)
        assertEquals("$name: lost or repeated", items.groupingBy { it }.eachCount(), sorted.groupingBy { it }.eachCount())
        for (seed in 1..3) assertTrue("$name: depends on the input's order", sorted == sort(items.shuffled(Random(seed))))
        if (isMissing == null) return
        val missing = items.count(isMissing)
        assertTrue("$name: $missing of ${items.size} without a value", missing in 1 until items.size)
        assertEquals("$name: without a value but not last", missing, sorted.takeLastWhile(isMissing).size)
    }

    @Test
    fun everyOrderKeepsEverythingIgnoresTheInputsOrderAndPutsUnknownsLast() {
        val library = MusicLibrary(gappy)
        val names = library.artistNames
        for (reversed in listOf(false, true)) {
            for (key in SongSortKey.entries) {
                val isMissing: (Track) -> Boolean = when (key) {
                    SongSortKey.Title -> { song -> song.title.isBlank() }
                    SongSortKey.Album -> { song -> song.album == null }
                    SongSortKey.Artist -> { song -> song.artist == null }
                    SongSortKey.DateAdded -> { song -> song.dateAddedMs == 0L }
                    SongSortKey.Year -> { song -> song.year == null }
                }
                assertOrder("songs by $key, reversed=$reversed", gappy, isMissing) { sortSongs(it, SortOrder(key, reversed), names) }
            }
            for (key in AlbumSortKey.entries) {
                val isMissing: (Album) -> Boolean = when (key) {
                    AlbumSortKey.Title -> { album -> album.title == null }
                    AlbumSortKey.Artist -> { album -> album.artist == null }
                    AlbumSortKey.DateAdded -> { album -> album.dateAddedMs == 0L }
                    AlbumSortKey.Year -> { album -> album.year == null }
                }
                assertOrder("albums by $key, reversed=$reversed", library.albums, isMissing) { sortAlbums(it, SortOrder(key, reversed), names) }
            }
            // Every artist has a name and counts.
            for (key in ArtistSortKey.entries) {
                assertOrder("artists by $key, reversed=$reversed", library.artists, null) { sortArtists(it, SortOrder(key, reversed), names) }
            }
        }
    }

    // --- Names ---

    @Test
    fun artistsSortWithoutALeadingTheAndWithTheirGuests() {
        val library = MusicLibrary(
            listOf(
                song("1", artist = "The Beatles", album = "Abbey Road", path = "b/1.mp3"),
                song("2", artist = "Blur", album = "Parklife", path = "c/1.mp3"),
                song("3", artist = "Arcade Fire", album = "Funeral", path = "a/1.mp3"),
                song("4", artist = "The Who feat. Someone", album = "Tommy", path = "d/1.mp3"),
                song("5", artist = "Theory of a Deadman", album = "Gasoline", path = "e/1.mp3"),
            ),
        )
        assertEquals(
            listOf("Arcade Fire", "The Beatles", "Blur", "Theory of a Deadman", "The Who"),
            sortArtists(library.artists, SortOrder(ArtistSortKey.Name)).map { it.name },
        )
        assertEquals(
            listOf("3", "1", "2", "5", "4"),
            ids(sortSongs(library.tracks, SortOrder(SongSortKey.Artist))),
        )
        assertEquals(
            listOf("Funeral", "Abbey Road", "Parklife", "Gasoline", "Tommy"),
            sortAlbums(library.albums, SortOrder(AlbumSortKey.Artist)).map { it.title },
        )
    }

    @Test
    fun sectionLabelsFollowTheTextTheListIsSortedBy() {
        val track = song("1", title = "élan", artist = "The Beatles feat. X", album = "abbey road", year = 1969, added = 5)
        assertEquals("E", sectionLabel(track, SongSortKey.Title))
        assertEquals("A", sectionLabel(track, SongSortKey.Album))
        assertEquals("B", sectionLabel(track, SongSortKey.Artist))
        assertEquals("1969", sectionLabel(track, SongSortKey.Year))
        assertNull(sectionLabel(track, SongSortKey.DateAdded))
        assertNull(sectionLabel(song("2"), SongSortKey.Year))

        val library = MusicLibrary(listOf(track))
        val album = library.albums.single()
        assertEquals("A", sectionLabel(album, AlbumSortKey.Title))
        assertEquals("B", sectionLabel(album, AlbumSortKey.Artist))
        assertEquals("1969", sectionLabel(album, AlbumSortKey.Year))
        assertNull(sectionLabel(album, AlbumSortKey.DateAdded))
        val artist = library.artists.single()
        assertEquals("B", sectionLabel(artist, ArtistSortKey.Name))
        assertNull(sectionLabel(artist, ArtistSortKey.SongCount))
        assertNull(sectionLabel(artist, ArtistSortKey.AlbumCount))
    }

    @Test
    fun artistsIgnoreLeadingArticlesEllipsesAndQuotes() {
        val library = MusicLibrary(
            listOf(
                song("1", artist = "A Perfect Circle", album = "Mer de Noms", path = "a/1.mp3"),
                song("2", artist = "\"Weird Al\" Yankovic", album = "Polka", path = "b/1.mp3"),
                song("3", artist = "...And You Will Know Us by the Trail of Dead", album = "Source Tags", path = "c/1.mp3"),
                song("4", artist = "Blur", album = "Parklife", path = "d/1.mp3"),
                song("5", artist = "The Smiths", album = "Strangeways", path = "e/1.mp3"),
            ),
        )
        val sorted = sortArtists(library.artists, SortOrder(ArtistSortKey.Name), library.artistNames)
        assertEquals(
            listOf("...And You Will Know Us by the Trail of Dead", "Blur", "A Perfect Circle", "The Smiths", "\"Weird Al\" Yankovic"),
            sorted.map { it.name },
        )
        assertEquals(listOf("A", "B", "P", "S", "W"), sorted.map { sectionLabel(it, ArtistSortKey.Name, library.artistNames) })
    }

    @Test
    fun songAndAlbumTitlesSkipLeadingArticlesEllipsesAndQuotes() {
        val library = MusicLibrary(
            listOf(
                song("1", title = "The Wall", album = "The Wall", year = 1979, path = "w/1.mp3"),
                song("2", title = "A Day in the Life", album = "A Night at the Opera", path = "n/1.mp3"),
                song("3", title = "...Baby One More Time", album = "...Baby One More Time", path = "b/1.mp3"),
                song("4", title = "\"Heroes\"", album = "\"Heroes\"", path = "h/1.mp3"),
                song("5", title = "Abba-esque", album = "Clocks", path = "c/1.mp3"),
            ),
        )
        val songs = sortSongs(library.tracks, SortOrder(SongSortKey.Title), library.artistNames, library.titleSortPrefixes)
        assertEquals(listOf("Abba-esque", "...Baby One More Time", "A Day in the Life", "\"Heroes\"", "The Wall"), songs.map { it.title })
        assertEquals(listOf("A", "B", "D", "H", "W"), songs.map { sectionLabel(it, SongSortKey.Title, library.artistNames, library.titleSortPrefixes) })

        val albums = sortAlbums(library.albums, SortOrder(AlbumSortKey.Title), library.artistNames, library.titleSortPrefixes)
        assertEquals(listOf("...Baby One More Time", "Clocks", "\"Heroes\"", "A Night at the Opera", "The Wall"), albums.map { it.title })
        assertEquals(listOf("B", "C", "H", "N", "W"), albums.map { sectionLabel(it, AlbumSortKey.Title, library.artistNames, library.titleSortPrefixes) })
        // The library's own album order follows the same rule.
        assertEquals(albums.map { it.id }, library.albums.map { it.id })

        // Titles can have their own rules, separate from artists'.
        val literal = MusicLibrary(library.tracks, titleSortPrefixes = SortPrefixes(words = emptyList(), symbols = emptyList()))
        assertEquals("...Baby One More Time", sortSongs(literal.tracks, SortOrder(SongSortKey.Title), titles = literal.titleSortPrefixes).first().title)
    }
}
