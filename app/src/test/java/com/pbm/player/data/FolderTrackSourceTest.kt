package com.pbm.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.pbm.player.testing.FakeDocuments
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

/**
 * Runs the real [FolderTrackSource] against an in-memory folder tree served by [FakeDocuments]
 * (a document provider, the kind behind the system folder picker).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolderTrackSourceTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val tree: Uri = FakeDocuments.treeUri("root")

    @Before
    fun setUp() {
        FakeDocuments.reset()
        FakeDocuments.dir("root", "Music", "b.mp3" to MP3, "Album" to DIR, "cover.jpg" to "image/jpeg",
            ".hidden.mp3" to MP3, ".stash" to DIR, "list.m3u" to "audio/x-mpegurl", "odd.ogg" to "application/ogg")
        FakeDocuments.dir("root/Album", "Album", "02 second.flac" to "audio/flac", "01 first.mp3" to MP3, "Disc 2" to DIR)
        FakeDocuments.dir("root/Album/Disc 2", "Disc 2", "x.m4a" to "audio/mp4")
        FakeDocuments.dir("root/.stash", ".stash", "secret.mp3" to MP3)
        FakeDocuments.install()
    }

    private fun load(onProgress: (ScanProgress) -> Unit = {}) = runBlocking { FolderTrackSource(context, tree).loadTracks(onProgress) }

    private fun docUri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    @Test
    fun findsAudioInSubfoldersInFolderOrderSkippingHiddenFilesPlaylistsAndImages() {
        val tracks = load()
        assertEquals(
            listOf("01 first", "02 second", "x", "b", "odd"),
            tracks.map { it.title },
        )
        assertEquals(docUri("root/Album/01 first.mp3"), tracks.first().uri)
        assertEquals(tracks.first().uri.toString(), tracks.first().id)
    }

    @Test
    fun readsTagsAndFallsBackToTheFileName() {
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(context, docUri("root/b.mp3")), MediaMetadataRetriever.METADATA_KEY_TITLE, "Real Title",
        )
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(context, docUri("root/b.mp3")), MediaMetadataRetriever.METADATA_KEY_ARTIST, "Real Artist",
        )
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(context, docUri("root/b.mp3")), MediaMetadataRetriever.METADATA_KEY_DURATION, "123000",
        )
        ShadowMediaMetadataRetriever.addMetadata(
            DataSource.toDataSource(context, docUri("root/odd.ogg")), MediaMetadataRetriever.METADATA_KEY_TITLE, "  ",
        )
        ShadowMediaMetadataRetriever.addException(
            DataSource.toDataSource(context, docUri("root/Album/01 first.mp3")), IllegalArgumentException("corrupt"),
        )
        val byName = load().associateBy { it.uri.lastPathSegment!!.substringAfterLast('/') }
        with(byName.getValue("b.mp3")) {
            assertEquals("Real Title", title)
            assertEquals("Real Artist", artist)
            assertEquals(123_000L, durationMs)
        }
        assertEquals("odd", byName.getValue("odd.ogg").title) // blank tag counts as missing
        assertEquals("01 first", byName.getValue("01 first.mp3").title) // unreadable file still listed
    }

    @Test
    fun survivesAFolderLoop() {
        FakeDocuments.link("root/Album/Disc 2", "root")
        assertEquals(listOf("01 first", "02 second", "x", "b", "odd"), load().map { it.title })
    }

    @Test
    fun skipsAnUnreadableSubfolder() {
        FakeDocuments.failing += "root/Album"
        assertEquals(listOf("b", "odd"), load().map { it.title })
    }

    @Test(expected = SecurityException::class)
    fun failsWhenTheFolderItselfCannotBeRead() {
        FakeDocuments.failing += "root"
        load()
    }

    @Test
    fun reportsProgressUpToTheTotal() {
        val reports = java.util.Collections.synchronizedList(mutableListOf<ScanProgress>())
        val tracks = load { reports += it }
        assertEquals(ScanProgress(0, tracks.size), reports.first())
        assertTrue(reports.contains(ScanProgress(tracks.size, tracks.size)))
        assertEquals(tracks.size + 1, reports.size)
    }

    @Test
    fun namesTheFolder() {
        assertEquals("Music", runBlocking { FolderTrackSource(context, tree).name() })
    }

    private fun tag(id: String, key: Int, value: String) =
        ShadowMediaMetadataRetriever.addMetadata(DataSource.toDataSource(context, docUri(id)), key, value)

    @Test
    fun readsTheNewTags() {
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, " Various ")
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, "3/12")
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER, "1/2")
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_YEAR, "1999")
        tag("root/odd.ogg", MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, "  ")
        tag("root/odd.ogg", MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, "0")
        tag("root/odd.ogg", MediaMetadataRetriever.METADATA_KEY_DATE, "20040101T000000.000Z")
        val byName = load().associateBy { it.title }
        with(byName.getValue("b")) {
            assertEquals("Various", albumArtist)
            assertEquals(3, trackNumber)
            assertEquals(1, discNumber)
            assertEquals(1999, year)
        }
        with(byName.getValue("odd")) {
            assertNull(albumArtist)
            assertNull(trackNumber)
            assertNull(discNumber)
            assertEquals(2004, year)
        }
    }

    @Test
    fun fillsPathAndDateFromTheLastModifiedTime() {
        FakeDocuments.modified("root/Album/Disc 2/x.m4a", 1_700_000_000_000L)
        val byName = load().associateBy { it.title }
        assertEquals("Album/Disc 2/x.m4a", byName.getValue("x").path)
        assertEquals("b.mp3", byName.getValue("b").path)
        assertEquals(1_700_000_000_000L, byName.getValue("x").dateAddedMs)
        assertEquals(0L, byName.getValue("b").dateAddedMs)
    }

    private fun covers(): Map<String, Uri?> = load().associate { it.title to it.artworkUri }

    @Test
    fun usesTheFoldersOwnCoverAndTheHighestPriorityName() {
        FakeDocuments.dir("root", "Music", "b.mp3" to MP3, "Album" to DIR)
        FakeDocuments.dir(
            "root/Album", "Album", "01 first.mp3" to MP3,
            "Album.png" to "image/png", "FOLDER.JPEG" to "image/jpeg", "Front.webp" to "image/webp", "notes.jpg" to "image/jpeg",
        )
        val covers = covers()
        assertEquals(docUri("root/Album/FOLDER.JPEG"), covers["01 first"])
        assertNull(covers["b"])
    }

    @Test
    fun acceptsEveryNameAndExtension() {
        listOf("Cover.JPG", "folder.png", "front.webp", "album.jpeg", "AlbumArt.jpg").forEach { image ->
            FakeDocuments.dir("root", "Music", "a.mp3" to MP3, image to "image/jpeg")
            assertEquals(image, docUri("root/$image"), covers()["a"])
        }
        FakeDocuments.dir("root", "Music", "a.mp3" to MP3, "cover.gif" to "image/gif", "cover.jpg.txt" to "text/plain")
        assertNull(covers()["a"])
    }

    @Test
    fun discFolderFallsBackToTheParentCoverButOnlyOneLevel() {
        FakeDocuments.dir("root", "Music", "Artist" to DIR, "folder.jpg" to "image/jpeg")
        FakeDocuments.dir("root/Artist", "Artist", "Album" to DIR, "Single" to DIR)
        FakeDocuments.dir("root/Artist/Album", "Album", "CD1" to DIR, "cd 2" to DIR, "Bonus" to DIR, "cover.png" to "image/png")
        FakeDocuments.dir("root/Artist/Album/CD1", "CD1", "one.mp3" to MP3)
        FakeDocuments.dir("root/Artist/Album/cd 2", "cd 2", "two.mp3" to MP3, "front.jpg" to "image/jpeg")
        FakeDocuments.dir("root/Artist/Album/Bonus", "Bonus", "bonus.mp3" to MP3)
        FakeDocuments.dir("root/Artist/Single", "Single", "single.mp3" to MP3)
        val covers = covers()
        assertEquals(docUri("root/Artist/Album/cover.png"), covers["one"]) // disc folder inherits
        assertEquals(docUri("root/Artist/Album/cd 2/front.jpg"), covers["two"]) // own cover wins
        assertNull(covers["bonus"]) // not a disc folder name
        assertNull(covers["single"]) // the artist's folder.jpg is not inherited
    }

    @Test
    fun coverFilesAreNotTracks() {
        FakeDocuments.dir("root", "Music", "a.mp3" to MP3, "cover.jpg" to "image/jpeg")
        assertEquals(listOf("a"), load().map { it.title })
    }

    @Test
    fun discFolderNamesAreRecognised() {
        listOf("CD1", "cd 2", "Disc 01", "Disk2 (bonus)", "DISC3").forEach { assertTrue(it, FolderTrackSource.isDiscFolderName(it)) }
        listOf("Discography", "CD", "Album CD1", "Disc", "Bonus").forEach { assertFalse(it, FolderTrackSource.isDiscFolderName(it)) }
    }

    @Test
    fun parsesTagNumbersLeniently() {
        assertEquals(3, FolderTrackSource.parseNumber("3"))
        assertEquals(3, FolderTrackSource.parseNumber(" 3/12 "))
        assertNull(FolderTrackSource.parseNumber(null))
        assertNull(FolderTrackSource.parseNumber(""))
        assertNull(FolderTrackSource.parseNumber("abc"))
        assertNull(FolderTrackSource.parseNumber("0"))
        assertNull(FolderTrackSource.parseNumber("-2"))
        assertNull(FolderTrackSource.parseNumber("/12"))
    }

    @Test
    fun parsesYearsWithFallbackToTheDate() {
        assertEquals(1999, FolderTrackSource.parseYear("1999", null))
        assertEquals(2004, FolderTrackSource.parseYear(null, "20040101T000000.000Z"))
        assertEquals(2004, FolderTrackSource.parseYear("0", "2004-05-06"))
        assertEquals(2004, FolderTrackSource.parseYear(" ", " 2004"))
        assertNull(FolderTrackSource.parseYear(null, "abcd"))
        assertNull(FolderTrackSource.parseYear(null, "20"))
        assertNull(FolderTrackSource.parseYear("-5", "0000"))
        assertNull(FolderTrackSource.parseYear(null, null))
    }

    private companion object {
        const val MP3 = "audio/mpeg"
        const val DIR = Document.MIME_TYPE_DIR
    }
}
