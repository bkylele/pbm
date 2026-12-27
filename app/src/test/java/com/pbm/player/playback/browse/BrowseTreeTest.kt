package com.pbm.player.playback.browse

import android.media.MediaDescription
import android.media.browse.MediaBrowser
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.data.realisticLibrary
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrowseTreeTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun track(title: String, artist: String, album: String, number: Int = 1) = Track(
        id = "content://docs/$artist/$album/$title", uri = Uri.parse("content://docs/$artist/$album/$title"),
        title = title, artist = artist, album = album, albumArtist = artist, trackNumber = number, path = "$artist/$album/$title.mp3",
    )

    private val yellow = track("Yellow", "Coldplay", "Parachutes", 5)
    private val trouble = track("Trouble", "Coldplay", "Parachutes", 6)
    private val clocks = track("Clocks", "Coldplay", "A Rush of Blood", 5)
    private val submarine = track("Yellow Submarine", "The Beatles", "Revolver", 6)
    private val songs = listOf(yellow, trouble, clocks, submarine)
    private val tree = BrowseTree(context, MusicLibrary(songs), FavoriteSongs().plus(listOf(clocks), 1).plus(listOf(yellow), 2))

    private val MediaItem.title get() = mediaMetadata.title.toString()
    private fun titles(id: String) = tree.children(id)!!.map { it.title }
    private fun BrowseTree.pick(folder: String, title: String): PlayRequest = playRequest(children(folder)!!.first { it.title == title }.mediaId)!!

    @Test
    fun aSmallLibraryIsShownAsItIs() {
        assertEquals(listOf("Favorites", "Albums", "Artists", "Songs"), titles(BrowseTree.ROOT))
        tree.children(BrowseTree.ROOT)!!.forEach { tab ->
            // Android Auto shows an icon on every tab, from the app's resources.
            context.contentResolver.openInputStream(tab.mediaMetadata.artworkUri!!)!!.use { assertTrue(it.read() >= 0) }
            assertEquals(tab.mediaId, tree.item(tab.mediaId)!!.mediaId)
        }
        assertEquals(listOf("Shuffle", "Yellow", "Clocks"), titles("favorites"))
        assertEquals(listOf("Shuffle", "Clocks", "Trouble", "Yellow", "Yellow Submarine"), titles("songs"))
        assertEquals(listOf("Parachutes", "Revolver", "A Rush of Blood"), titles("albums"))
        assertEquals(listOf("The Beatles", "Coldplay"), titles("artists"))
        val artist = tree.children("artists")!!.last()
        assertEquals("3 songs", artist.mediaMetadata.subtitle)
        assertEquals(setOf("Shuffle", "Parachutes", "A Rush of Blood"), titles(artist.mediaId).toSet())
        val album = tree.children("albums")!!.first()
        assertEquals(listOf("Yellow", "Trouble"), titles(album.mediaId))
        assertNull(tree.children("album/gone"))
        assertNull(tree.item("songs/Q"))
    }

    @Test
    fun aSongGoesOnWithTheListItWasPickedFrom() {
        val album = tree.children("albums")!!.first().mediaId
        assertEquals(PlayRequest(listOf(yellow, trouble), 1, name = "Parachutes"), tree.pick(album, "Trouble"))
        assertEquals(PlayRequest(listOf(yellow, clocks), 1, name = "Favorites"), tree.pick("favorites", "Clocks"))
        assertEquals(PlayRequest(listOf(clocks, trouble, yellow, submarine), 2, name = "Songs"), tree.pick("songs", "Yellow"))
        assertEquals(PlayRequest(listOf(yellow, clocks), shuffle = true, name = "Favorites"), tree.pick("favorites", "Shuffle"))
    }

    @Test
    fun aSongThatLeftTheFavoritesMeanwhileStillPlays() {
        val picked = tree.children("favorites")!!.first { it.title == "Clocks" }.mediaId
        val now = BrowseTree(context, MusicLibrary(songs), FavoriteSongs())
        assertEquals(PlayRequest(listOf(clocks)), now.playRequest(picked))
        assertNull(BrowseTree(context, MusicLibrary.EMPTY, FavoriteSongs()).playRequest(picked))
        assertNull(now.playRequest("nonsense"))
    }

    @Test
    fun everyListOfALargeLibraryFitsAndNothingIsMissing() {
        // Addresses as long as those of real folders.
        val folder = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F"
        val tracks = realisticLibrary(3_200).map { it.copy(id = folder + Uri.encode(it.path), uri = Uri.parse(folder + Uri.encode(it.path))) }
        val library = MusicLibrary(tracks)
        val tree = BrowseTree(context, library, FavoriteSongs().plus(tracks.take(500), 1))
        val found = mutableMapOf<String, List<String>>()
        val open = ArrayDeque(BrowseTree.TABS)
        while (open.isNotEmpty()) {
            val id = open.removeFirst()
            val children = tree.children(id)!!
            assertTrue("$id has ${children.size} entries", children.size <= BrowseTree.MAX_LIST + 1)
            assertTrue("$id needs ${sizeOf(children)} bytes", sizeOf(children) < 200 * 1024)
            found[id] = children.filter { it.mediaMetadata.isPlayable == true && !it.mediaId.startsWith(BrowseTree.SHUFFLE) }.map { it.title }
            open += children.filter { it.mediaMetadata.isBrowsable == true }.map { it.mediaId }
        }
        fun titlesBelow(path: String) = found.filterKeys { it == path || it.startsWith("$path/") }.values.flatten()
        assertEquals(tracks.map { it.title }.sorted(), titlesBelow("songs").sorted())
        assertEquals(500, titlesBelow("favorites").size)
        assertEquals(tracks.map { it.title }.sorted(), titlesBelow("album").sorted())
        assertEquals(library.albums.size, found.keys.count { it.startsWith("album/") })
        assertEquals(library.artists.size, found.keys.count { it.startsWith("artist/") })
        // A song picked below a letter goes on through all songs.
        val letter = found.keys.first { it.startsWith("songs/") }
        assertEquals(3_200, tree.playRequest(tree.children(letter)!!.last().mediaId)!!.tracks.size)
    }

    /** In Swedish "Ä" comes after "Z", but is filed under "A". */
    @Test
    fun aLetterThatTheSortOrderSplitsIsOneFolderWithAllItsSongs() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("sv-SE"))
        try {
            val tracks = listOf("Adam", "Zebra", "Ängel").flatMap { word -> (1..150).map { track("$word $it", "Someone", "$word album $it") } }
            val tree = BrowseTree(context, MusicLibrary(tracks), FavoriteSongs())
            assertEquals("Ängel", tree.playRequest("shuffle:songs")!!.tracks.last().title.substringBefore(' '))
            for (tab in listOf("songs", "albums")) {
                val folders = tree.children(tab)!!.filter { it.mediaMetadata.isBrowsable == true }
                assertEquals(listOf("A 1–200", "A 201–300", "Z"), folders.map { it.title })
                val below = folders.flatMap { tree.children(it.mediaId)!! }.map { it.title }
                assertEquals(tracks.map { if (tab == "songs") it.title else it.album!! }.sorted(), below.sorted())
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    /** A folder of untagged files is one album: none of its songs may be out of reach. */
    @Test
    fun aLongAlbumAndAnArtistWithManyAlbumsAreSplitByNumber() {
        val untagged = (1..500).map {
            val name = it.toString().padStart(3, '0')
            Track("content://docs/u/$name", Uri.parse("content://docs/u/$name"), "Recording $name", path = "Recordings/$name.mp3")
        }
        val many = (1..250).map { track("Single $it", "Prolific", "Release ${it.toString().padStart(3, '0')}") }
        val library = MusicLibrary(untagged + many)
        val tree = BrowseTree(context, library, FavoriteSongs())

        val album = BrowseTree.pathOf(BrowseTree.ALBUM, library.albums.single { it.title == null }.id)
        val parts = tree.children(album)!!
        assertEquals(listOf("1–200", "201–400", "401–500"), parts.map { it.title })
        assertEquals("100 songs", parts.last().mediaMetadata.subtitle)
        assertEquals("401–500", tree.item(parts.last().mediaId)!!.title)
        assertNull(tree.item("$album/501–600"))
        assertNull(tree.children("$album/501–600"))
        assertEquals(untagged.map { it.title }, parts.flatMap { tree.children(it.mediaId)!! }.map { it.title })
        // A song picked in a part goes on through the whole album.
        val picked = tree.children(parts[1].mediaId)!![4]
        assertEquals("Recording 205", tree.item(picked.mediaId)!!.title)
        assertEquals(PlayRequest(untagged, 204, name = "Unknown album"), tree.playRequest(picked.mediaId))

        val artist = tree.children("artists")!!.single { it.title == "Prolific" }
        // Folders of numbers are a list, not covers side by side.
        assertNull(artist.mediaMetadata.extras!!.get(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE))
        val ranges = tree.children(artist.mediaId)!!
        assertEquals(listOf("Shuffle", "1–200", "201–250"), ranges.map { it.title })
        assertEquals("50 albums", ranges.last().mediaMetadata.subtitle)
        assertEquals("201–250", tree.item(ranges.last().mediaId)!!.title)
        val albums = ranges.drop(1).flatMap { tree.children(it.mediaId)!! }
        assertEquals((1..250).map { "Release ${it.toString().padStart(3, '0')}" }, albums.map { it.title })
        assertEquals(250, tree.playRequest(ranges.first().mediaId)!!.tracks.size)
    }

    @Test
    fun guestsAreArtistsWithTheSongsTheyAreOn() {
        val halo = track("Halo", "Beyoncé", "I Am")
        val telephone = track("Telephone", "Lady Gaga feat. Beyoncé", "Fame").copy(albumArtist = "Lady Gaga")
        val levitating = track("Levitating", "Dua Lipa feat. DaBaby", "Future").copy(albumArtist = "Dua Lipa")
        val tree = BrowseTree(context, MusicLibrary(listOf(halo, telephone, levitating)), FavoriteSongs())
        val artists = tree.children("artists")!!
        assertEquals(listOf("Beyoncé", "DaBaby", "Dua Lipa", "Lady Gaga"), artists.map { it.title })

        // Their albums, then the songs of others.
        val beyonce = artists.first()
        assertEquals("2 songs", beyonce.mediaMetadata.subtitle)
        val entries = tree.children(beyonce.mediaId)!!
        assertEquals(listOf("Shuffle", "I Am", "Telephone"), entries.map { it.title })
        assertEquals(PlayRequest(listOf(halo, telephone), 1, name = "Beyoncé"), tree.playRequest(entries.last().mediaId))
        assertEquals(PlayRequest(listOf(halo, telephone), shuffle = true, name = "Beyoncé"), tree.playRequest(entries.first().mediaId))

        val guest = artists[1]
        assertEquals("1 song", guest.mediaMetadata.subtitle)
        assertNotNull("a cover", guest.mediaMetadata.artworkUri)
        assertEquals(listOf("Shuffle", "Levitating"), tree.children(guest.mediaId)!!.map { it.title })
        assertEquals(listOf(levitating), tree.playRequestFor("dababy", null)!!.tracks)

        // Many of them are split by number too, and counted as what they are.
        val many = (1..250).map { track("Single $it", "Star $it feat. Everywhere", "Album $it") }
        val big = BrowseTree(context, MusicLibrary(many), FavoriteSongs())
        val everywhere = big.search("everywhere").first()
        assertEquals(listOf(null, "200 songs", "50 songs"), big.children(everywhere.mediaId)!!.map { it.mediaMetadata.subtitle })
    }

    /** With guests there are many more names to mishear a request as: what someone has an album of goes first. */
    @Test
    fun aGuestWhoseNameOnlyContainsWhatWasSaidComesAfterArtistsAndAlbums() {
        val guests = track("Song", "Host feat. Yellowman", "Other").copy(albumArtist = "Host")
        val album = track("Intro", "Coldplay", "Yellow Album")
        val tree = BrowseTree(context, MusicLibrary(listOf(guests, album)), FavoriteSongs())
        assertEquals(listOf(album), tree.playRequestFor("yellow", null)!!.tracks)
        assertEquals(listOf(guests), tree.playRequestFor("yellowm", null)!!.tracks)
        assertEquals(true, tree.playRequestFor("yellowm", null)!!.shuffle)
        val searched = BrowseTree(context, MusicLibrary(listOf(guests, track("Intro", "Zz Yellow", "Album"))), FavoriteSongs()).search("yellow")
        assertEquals(listOf("Zz Yellow", "Yellowman"), searched.take(2).map { it.title })
    }

    @Test
    fun searchTakesNoNoticeOfAccentsAndKnowsTheAlbumArtist() {
        val halo = track("Halo", "Beyoncé", "I Am", 1)
        val duet = track("Duet", "Guest", "Café Nights", 1).copy(albumArtist = "Zoë Keating")
        val tree = BrowseTree(context, MusicLibrary(listOf(halo, duet)), FavoriteSongs())
        assertEquals(listOf("Beyoncé", "Halo"), tree.search("beyonce").map { it.title })
        assertEquals(listOf("Café Nights", "Duet"), tree.search("CAFE").map { it.title })
        assertEquals(listOf("Zoë Keating", "Duet"), tree.search("zoe").map { it.title })
        assertEquals(listOf("Halo"), tree.search("halo by beyonce").map { it.title })
        assertEquals(listOf(halo), tree.playRequestFor("beyonce", null)!!.tracks)
        assertEquals(listOf(duet), tree.playRequestFor("cafe nights", null)!!.tracks)
        assertEquals(listOf(halo), tree.playRequestFor(null, Bundle().apply { putString(MediaStore.EXTRA_MEDIA_ARTIST, "beyonce") })!!.tracks)
    }

    @Test
    fun anAlbumWithoutAnArtistSaysSoInTheCarToo() {
        val tree = BrowseTree(context, MusicLibrary(listOf(yellow.copy(artist = null, albumArtist = null))), FavoriteSongs())
        assertEquals("Unknown artist", tree.children("albums")!!.single().mediaMetadata.subtitle)
    }

    /** The queue's header names what was asked for. */
    @Test
    fun aRequestWithDetailsSaysWhereItsSongsAreFrom() {
        fun name(vararg extras: Pair<String, String>) =
            tree.playRequestFor(null, Bundle().apply { extras.forEach { (key, value) -> putString(key, value) } })!!.name
        assertEquals("Parachutes", name(MediaStore.EXTRA_MEDIA_ALBUM to "parachutes"))
        assertEquals("Coldplay", name(MediaStore.EXTRA_MEDIA_ARTIST to "coldplay"))
        assertEquals("Parachutes", name(MediaStore.EXTRA_MEDIA_ALBUM to "parachutes", MediaStore.EXTRA_MEDIA_ARTIST to "coldplay"))
        // Songs of two albums or two artists, and a song asked for by its title, have no such name.
        assertNull(name(MediaStore.EXTRA_MEDIA_ALBUM to "r"))
        assertNull(name(MediaStore.EXTRA_MEDIA_ARTIST to "l"))
        assertNull(name(MediaStore.EXTRA_MEDIA_TITLE to "clocks"))
    }

    /** The size when sent to a car, measured like Media3 does before it cuts the list off. */
    private fun sizeOf(items: List<MediaItem>): Int {
        val parcel = Parcel.obtain()
        for (item in items) {
            val description = MediaDescription.Builder().setMediaId(item.mediaId).setTitle(item.mediaMetadata.title)
                .setSubtitle(item.mediaMetadata.subtitle).setIconUri(item.mediaMetadata.artworkUri)
                .setExtras(Bundle(item.mediaMetadata.extras).apply { putLong("android.media.extra.BT_FOLDER_TYPE", 1); putLong("androidx.media3.session.EXTRAS_KEY_MEDIA_TYPE_COMPAT", 1) })
                .build()
            parcel.writeParcelable(MediaBrowser.MediaItem(description, MediaBrowser.MediaItem.FLAG_PLAYABLE), 0)
        }
        return parcel.dataSize().also { parcel.recycle() }
    }

    @Test
    fun searchFindsArtistsAlbumsAndSongs() {
        assertEquals(listOf("Yellow", "Yellow Submarine"), tree.search("yellow").map { it.title })
        assertEquals(listOf("Coldplay", "Clocks", "Trouble", "Yellow"), tree.search(" coldplay ").map { it.title })
        assertEquals(listOf("Parachutes", "Trouble", "Yellow"), tree.search("parach").map { it.title })
        assertEquals(emptyList<String>(), tree.search("nothing").map { it.title })
        assertEquals(emptyList<String>(), tree.search(" ").map { it.title })
        val picked = tree.search("yellow").last().mediaId
        assertEquals(PlayRequest(listOf(yellow, submarine), 1, name = "yellow"), tree.playRequest(picked))
    }

    @Test
    fun playsWhatWasSaid() {
        fun said(query: String?, vararg extras: Pair<String, String>) =
            tree.playRequestFor(query, Bundle().apply { extras.forEach { (key, value) -> putString(key, value) } })
        assertEquals(listOf(yellow), said("yellow")!!.tracks)
        assertEquals(listOf(yellow), said("Yellow by Coldplay")!!.tracks)
        assertEquals(listOf(yellow, trouble), said("parachutes")!!.tracks)
        assertEquals("Coldplay", said("coldplay")!!.name)
        assertEquals(true, said("coldplay")!!.shuffle)
        assertEquals(listOf(submarine), said("beatles")!!.tracks)
        assertEquals(listOf(clocks), said("clocks from coldplay", MediaStore.EXTRA_MEDIA_TITLE to "Clocks", MediaStore.EXTRA_MEDIA_ARTIST to "Coldplay")!!.tracks)
        assertEquals(songs.toSet(), said("")!!.tracks.toSet())
        assertEquals(true, said(null)!!.shuffle)
        // An album plays in order; a song leaves the player as it is.
        assertEquals(false, said("parachutes")!!.shuffle)
        assertNull(said("yellow")!!.shuffle)
        assertNull(said("Yellow by Coldplay")!!.shuffle)
        assertNull(said("clocks", MediaStore.EXTRA_MEDIA_TITLE to "Clocks")!!.shuffle)
        assertEquals(false, said(null, MediaStore.EXTRA_MEDIA_ALBUM to "Parachutes")!!.shuffle)
        assertEquals(true, said(null, MediaStore.EXTRA_MEDIA_ARTIST to "Coldplay")!!.shuffle)
        assertNull(said("nothing like it"))
    }
}
