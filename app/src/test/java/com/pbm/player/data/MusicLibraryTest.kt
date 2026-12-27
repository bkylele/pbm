package com.pbm.player.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MusicLibraryTest {

    private fun song(
        path: String,
        title: String = path.substringAfterLast('/'),
        artist: String? = null,
        album: String? = null,
        albumArtist: String? = null,
        track: Int? = null,
        disc: Int? = null,
        year: Int? = null,
        added: Long = 0L,
        artwork: String? = null,
    ) = Track(
        id = path,
        uri = Uri.parse("content://docs/$path"),
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        trackNumber = track,
        discNumber = disc,
        year = year,
        path = path,
        dateAddedMs = added,
        artworkUri = artwork?.let(Uri::parse),
    )

    @Test
    fun discFoldersOfOneAlbumMakeOneAlbumInDiscOrder() {
        // No album artist or disc tags: only the "CD1"/"CD2" folders tell the discs apart.
        val library = MusicLibrary(
            listOf(
                song("Band/Live/CD2/01 encore.mp3", artist = "Band", album = "Live", track = 1),
                song("Band/Live/CD1/02 second.mp3", artist = "Band", album = "Live", track = 2),
                song("Band/Live/CD1/01 opener.mp3", artist = "Band", album = "Live", track = 1),
                song("Band/Live/CD2/02 finale.mp3", artist = "Band", album = "Live", track = 2),
                song("Other/Live/01 other.mp3", artist = "Other", album = "Live", track = 1),
            ),
        )
        assertEquals(2, library.albums.size)
        val live = library.albums.single { it.artist == "Band" }
        assertEquals(
            listOf("01 opener.mp3", "02 second.mp3", "01 encore.mp3", "02 finale.mp3"),
            live.tracks.map { it.title },
        )
        assertEquals(listOf(1, 1, 2, 2), live.tracks.map { it.disc })
    }

    @Test
    fun emptyLibraryHasNothing() {
        assertTrue(MusicLibrary.EMPTY.albums.isEmpty())
        assertTrue(MusicLibrary.EMPTY.artists.isEmpty())
    }

    @Test
    fun artistArtworkComesFromEarliestAlbum() {
        val library = MusicLibrary(
            listOf(
                song("later/1.mp3", artist = "Artist", album = "Later", year = 2008, artwork = "content://art/later"),
                song("early/1.mp3", artist = "Artist", album = "Early", year = 1999, artwork = "content://art/early"),
            ),
        )

        assertEquals("Early", library.artists.single().albums.first().title)
        assertEquals(
            ArtworkSource.ImageFile(Uri.parse("content://art/early")),
            library.artists.single().artwork,
        )
    }

    @Test
    fun groupsByAlbumArtistAcrossFolders() {
        val library = MusicLibrary(
            listOf(
                song("a/1.mp3", album = "Hits", albumArtist = "Band"),
                song("b/2.mp3", album = "Hits", albumArtist = "Band"),
                song("a/3.mp3", album = "Hits", albumArtist = "Other"),
            ),
        )
        assertEquals(listOf(2, 1), library.albums.map { it.tracks.size }.sortedDescending())
        assertEquals(2, library.albums.size)
    }

    @Test
    fun compilationWithoutAlbumArtistInOneFolderIsOneAlbum() {
        val library = MusicLibrary(
            listOf(
                song("Mix/1.mp3", artist = "A", album = "Mix", track = 1),
                song("Mix/2.mp3", artist = "B", album = "Mix", track = 2),
                song("Mix/3.mp3", artist = "a", album = "Mix", track = 3),
            ),
        )
        val album = library.albums.single()
        assertTrue(album.hasVariousArtists)
        assertNull(album.artist)
        assertEquals(3, album.tracks.size)
    }

    @Test
    fun sameTitleInTwoFoldersIsTwoAlbums() {
        val library = MusicLibrary(
            listOf(
                song("A/Greatest Hits/1.mp3", artist = "A", album = "Greatest Hits"),
                song("B/Greatest Hits/1.mp3", artist = "B", album = "Greatest Hits"),
            ),
        )
        assertEquals(2, library.albums.size)
        assertNotEquals(library.albums[0].id, library.albums[1].id)
        assertEquals(setOf("A", "B"), library.albums.map { it.artist }.toSet())
    }

    @Test
    fun untaggedSongsFormUnknownAlbumsPerFolderButNoArtistPages() {
        val library = MusicLibrary(listOf(song("x/1.mp3"), song("x/2.mp3"), song("y/3.mp3")))
        assertEquals(listOf(null, null), library.albums.map { it.title })
        assertEquals(listOf(1, 2), library.albums.map { it.tracks.size }.sorted())
        assertTrue(library.artists.isEmpty())
    }

    @Test
    fun groupingIgnoresCaseAndWhitespaceAndTreatsBlankAsMissing() {
        val library = MusicLibrary(
            listOf(
                song("d/1.mp3", artist = "Band", album = "Album", albumArtist = "Band"),
                song("d/2.mp3", artist = " band ", album = "  ALBUM", albumArtist = "BAND "),
                song("d/3.mp3", artist = "  ", album = " ", albumArtist = " "),
            ),
        )
        assertEquals(2, library.albums.size) // tagged album + untagged in folder d
        val tagged = library.albums.first { it.title != null }
        assertEquals("Album", tagged.title)
        assertEquals(2, tagged.tracks.size)
        assertEquals(1, library.artists.size)
        assertEquals("Band", library.artists.single().name)
    }

    @Test
    fun albumTrackOrderUsesDiscThenNumberThenPath() {
        val library = MusicLibrary(
            listOf(
                song("al/z-nonum.mp3", album = "L", albumArtist = "X"),
                song("al/a-nonum.mp3", album = "L", albumArtist = "X"),
                song("al/d2t1.mp3", album = "L", albumArtist = "X", disc = 2, track = 1),
                song("al/t3.mp3", album = "L", albumArtist = "X", track = 3),
                song("al/d1t2.mp3", album = "L", albumArtist = "X", disc = 1, track = 2),
                song("al/d2nonum.mp3", album = "L", albumArtist = "X", disc = 2),
            ),
        )
        assertEquals(
            listOf("al/d1t2.mp3", "al/t3.mp3", "al/a-nonum.mp3", "al/z-nonum.mp3", "al/d2t1.mp3", "al/d2nonum.mp3"),
            library.albums.single().tracks.map { it.id },
        )
    }

    @Test
    fun albumSummaryFields() {
        val library = MusicLibrary(
            listOf(
                song("al/1.mp3", artist = "Solo", album = "L", track = 1, year = 1999, added = 5),
                song("al/2.mp3", artist = "solo", album = "L", track = 2, year = 2001, added = 9, artwork = "content://img/cover"),
                song("al/3.mp3", artist = null, album = "L", track = 3),
            ),
        )
        val album = library.albums.single()
        assertEquals("Solo", album.artist)
        assertFalse(album.hasVariousArtists)
        assertEquals(2001, album.year)
        assertEquals(9L, album.dateAddedMs)
        assertEquals(ArtworkSource.ImageFile(Uri.parse("content://img/cover")), album.artwork)

        val bare = MusicLibrary(listOf(song("b/1.mp3", album = "B"))).albums.single()
        assertEquals(ArtworkSource.Embedded(Uri.parse("content://docs/b/1.mp3")), bare.artwork)
        assertNull(bare.year)
    }

    @Test
    fun albumArtistTagWinsOverVariousArtists() {
        val library = MusicLibrary(
            listOf(
                song("c/1.mp3", artist = "A", album = "C", albumArtist = "Curator"),
                song("c/2.mp3", artist = "B", album = "C", albumArtist = "Curator"),
            ),
        )
        val album = library.albums.single()
        assertEquals("Curator", album.artist)
        assertFalse(album.hasVariousArtists)
    }

    @Test
    fun artistAlbumsAndTracksAreInAlbumOrder() {
        val library = MusicLibrary(
            listOf(
                song("n/1.mp3", artist = "Me", album = "Untagged year", albumArtist = "Me", track = 1),
                song("l/2.mp3", artist = "Me", album = "Later", albumArtist = "Me", year = 2010, track = 2),
                song("l/1.mp3", artist = "Me", album = "Later", albumArtist = "Me", year = 2010, track = 1),
                song("e/1.mp3", artist = "Me", album = "Early", albumArtist = "Me", year = 1990, track = 1),
                song("e/2.mp3", artist = "Someone", album = "Early", albumArtist = "Me", year = 1990, track = 2),
                song("a/1.mp3", artist = "Me", album = "Alpha", albumArtist = "Me", year = 2010, track = 1),
            ),
        )
        val me = library.artists.first { it.name == "Me" }
        assertEquals(listOf("Early", "Alpha", "Later", "Untagged year"), me.albums.map { it.title })
        assertEquals(listOf("e/1.mp3", "e/2.mp3", "a/1.mp3", "l/1.mp3", "l/2.mp3", "n/1.mp3"), me.tracks.map { it.id })
        assertEquals(emptyList<Track>(), me.appearances)
        assertEquals(me.albums.first().artwork, me.artwork)
    }

    @Test
    fun performersOnOthersAlbumsAreArtistsToo() {
        val library = MusicLibrary(
            listOf(
                song("comp/1.mp3", artist = "Singer A", album = "Compilation", albumArtist = "Various Artists"),
                song("comp/2.mp3", artist = "Singer B", album = "Compilation", albumArtist = "Various Artists"),
                song("solo/1.mp3", artist = "Singer A", album = "Solo", albumArtist = "Singer A"),
            ),
        )

        assertEquals(listOf("Singer A", "Singer B", "Various Artists"), library.artists.map { it.name })
        assertEquals(listOf("comp/1.mp3", "comp/2.mp3"), library.artistNamed("Various Artists")!!.tracks.map { it.id })
        // Their own albums first, then what they are on.
        val a = library.artistNamed("singer a")!!
        assertEquals(listOf("Solo"), a.albums.map { it.title })
        assertEquals(listOf("solo/1.mp3", "comp/1.mp3"), a.tracks.map { it.id })
        assertEquals(listOf("comp/1.mp3"), a.appearances.map { it.id })
        val b = library.artistNamed("Singer B")!!
        assertEquals(emptyList<Album>(), b.albums)
        assertEquals(listOf("comp/2.mp3"), b.tracks.map { it.id })
        assertEquals(b.tracks, b.appearances)
        assertEquals(b.tracks.single().artwork, b.artwork)
        assertEquals(b, library.artist(b.id))
    }

    /** Whoever a song names has it on their page, once, whoever the album belongs to. */
    @Test
    fun everySongIsOnThePageOfEveryoneItNames() {
        val library = MusicLibrary(realisticLibrary(3_000))
        val pages = library.artists.associate { artist -> artist.name.lowercase() to artist.tracks.map { it.id } }
        assertTrue("some artists are only guests", library.artists.any { it.albums.isEmpty() } || library.artists.any { it.appearances.isNotEmpty() })
        for (track in library.tracks) {
            val named = listOfNotNull(library.artistNames.mainArtist(track.artist), library.albumOf(track)?.artist) + library.artistNames.guests(track.artist)
            for (name in named) assertEquals("${track.artist}: $name", 1, pages.getValue(name.lowercase()).count { it == track.id })
        }
        for (artist in library.artists) {
            assertEquals(artist.name, artist.albums.flatMap { it.tracks } + artist.appearances, artist.tracks)
            assertTrue(artist.name, artist.tracks.isNotEmpty())
        }
        assertEquals("ids are unique", library.artists.size, library.artists.distinctBy { it.id }.size)
    }

    @Test
    fun naturalOrdersAreByTitleAndName() {
        val library = MusicLibrary(
            listOf(
                song("1.mp3", artist = "zed", album = "Beta"),
                song("2.mp3", artist = "Ábel", album = "alpha"),
                song("3.mp3", artist = null, album = null),
            ),
        )
        assertEquals(listOf("alpha", "Beta", null), library.albums.map { it.title })
        assertEquals(listOf("Ábel", "zed"), library.artists.map { it.name })
    }

    @Test
    fun lookups() {
        val a = song("a/1.mp3", artist = "A", album = "X")
        val b = song("b/1.mp3", artist = "B", album = "Y")
        val library = MusicLibrary(listOf(a, b))
        val album = library.albumOf(a)!!
        assertEquals("X", album.title)
        assertEquals(album, library.album(album.id))
        assertNull(library.album("nope"))
        val artist = library.artists.first { it.name == "B" }
        assertEquals(artist, library.artist(artist.id))
        assertNull(library.artist("nope"))
        assertNull(library.albumOf(song("other/1.mp3")))
        assertEquals(library.albums.map { it.id }.toSet().size, library.albums.size)
    }

    @Test
    fun idsAreStableAcrossRebuilds() {
        val songs = listOf(song("a/1.mp3", artist = "A", album = "X"), song("b/1.mp3", artist = "B", album = "Y"))
        val first = MusicLibrary(songs)
        val second = MusicLibrary(songs.reversed())
        assertEquals(first.albums.map { it.id }, second.albums.map { it.id })
        assertEquals(first.artists.map { it.id }, second.artists.map { it.id })
    }

    @Test
    fun songsWithFeaturedArtistsBelongToTheMainArtistAndAreOnTheGuestsPages() {
        val library = MusicLibrary(
            listOf(
                song("a/1.mp3", artist = "X", album = "A"),
                song("a/2.mp3", artist = "X feat. Y", album = "A"),
                song("b/1.mp3", artist = "x (ft. Z)", album = "B"),
                song("c/1.mp3", artist = "Y", album = "C"),
            ),
        )
        assertEquals(listOf("X", "Y", "Z"), library.artists.map { it.name })
        val x = library.artists.first { it.name == "X" }
        assertEquals(listOf("a/1.mp3", "a/2.mp3", "b/1.mp3"), x.tracks.map { it.id })
        assertEquals(listOf("A", "B"), x.albums.map { it.title })
        assertEquals(emptyList<Track>(), x.appearances)
        val y = library.artists.first { it.name == "Y" }
        assertEquals(listOf("C"), y.albums.map { it.title })
        assertEquals(listOf("c/1.mp3", "a/2.mp3"), y.tracks.map { it.id })
        assertEquals(listOf("b/1.mp3"), library.artists.first { it.name == "Z" }.appearances.map { it.id })
        // An album of X with a guest on one song is still X's album, not "various artists".
        val album = library.albums.first { it.title == "A" }
        assertEquals("X", album.artist)
        assertFalse(album.hasVariousArtists)
        assertEquals(x, library.artistNamed("X feat. Someone"))
    }

    @Test
    fun artistRulesCanBeChanged() {
        val songs = listOf(song("a/1.mp3", artist = "X"), song("b/2.mp3", artist = "X feat. Y"))
        val literal = MusicLibrary(songs, ArtistRules(featuringWords = emptyList()))
        assertEquals(listOf("X", "X feat. Y"), literal.artists.map { it.name })
    }


    @Test
    fun collaborationsCountForTheFirstArtistWhenTheyHaveSongsOfTheirOwn() {
        val library = MusicLibrary(
            listOf(
                song("a/1.mp3", artist = "Drake", album = "Solo"),
                song("a/2.mp3", artist = "Drake & Future", album = "Collab"),
                song("a/3.mp3", artist = "Drake; Future", album = "Collab"),
                song("a/4.mp3", artist = "Drake, Future", album = "Collab"),
                song("a/5.mp3", artist = "Drake w/ Future", album = "Collab"),
                song("a/6.mp3", artist = "Drake × Future", album = "Collab"),
                song("b/1.mp3", artist = "Simon & Garfunkel", album = "Bookends"),
                song("c/1.mp3", artist = "Earth, Wind & Fire", album = "September"),
            ),
        )
        assertEquals(listOf("Drake", "Earth, Wind & Fire", "Future", "Simon & Garfunkel"), library.artists.map { it.name })
        assertEquals(6, library.artists.first { it.name == "Drake" }.tracks.size)
        assertEquals((2..6).map { "a/$it.mp3" }, library.artists.first { it.name == "Future" }.appearances.map { it.id })
        // The collaboration album belongs to Drake, not "Various artists".
        val collab = library.albums.first { it.title == "Collab" }
        assertEquals("Drake", collab.artist)
        assertFalse(collab.hasVariousArtists)
        // Sorting songs by artist reads tags the same way.
        assertEquals(
            listOf("Drake", "Drake", "Drake", "Drake", "Drake", "Drake", "Earth, Wind & Fire", "Simon & Garfunkel"),
            sortSongs(library.tracks, SortOrder(SongSortKey.Artist), library.artistNames).map { library.artistNames.mainArtist(it.artist) },
        )
    }
}

/** Deterministic pseudo-random songs: ~100 artists, ~1,000 albums, some unknown values. */
internal fun generateSongs(count: Int): List<Track> {
    val random = java.util.Random(42)
    return List(count) { i ->
        val artistNo = random.nextInt(100)
        val albumNo = random.nextInt(10)
        val tagged = random.nextInt(20) != 0
        Track(
            id = "id$i",
            uri = Uri.parse("content://docs/$i"),
            title = "Song ${random.nextInt(5000)} é",
            artist = if (tagged) "Artist $artistNo" else null,
            album = if (tagged) "Album $albumNo" else null,
            trackNumber = if (random.nextInt(10) == 0) null else random.nextInt(15) + 1,
            discNumber = if (random.nextBoolean()) null else random.nextInt(2) + 1,
            year = if (random.nextInt(8) == 0) null else 1980 + random.nextInt(40),
            path = "Artist $artistNo/Album $albumNo/$i.mp3",
            dateAddedMs = random.nextInt(1_000_000).toLong(),
        )
    }
}
