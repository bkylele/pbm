package com.pbm.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.pbm.player.testing.FakeDocuments
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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

    private fun load(previous: List<Track> = emptyList(), onProgress: (ScanProgress) -> Unit = {}) =
        runBlocking { FolderTrackSource(context, tree).loadTracks(previous, onProgress) }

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

    /** Gives [id] a last-modified time and size, which is what lets a rescan skip it. */
    private fun fingerprint(id: String, modifiedMs: Long, size: Long) {
        FakeDocuments.modified(id, modifiedMs)
        FakeDocuments.size(id, size)
    }

    @Test
    fun aRescanKeepsTheTagsOfUnchangedFilesAndReadsOnlyNewOrChangedOnes() {
        fingerprint("root/b.mp3", 1_000, 5_000)
        fingerprint("root/odd.ogg", 1_000, 7_000)
        fingerprint("root/Album/01 first.mp3", 1_000, 9_000)
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE, "Old B")
        tag("root/odd.ogg", MediaMetadataRetriever.METADATA_KEY_TITLE, "Old Odd")
        tag("root/Album/01 first.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE, "Old First")
        val first = load()
        assertEquals(1_000L, first.single { it.path == "b.mp3" }.modifiedMs)
        assertEquals(5_000L, first.single { it.path == "b.mp3" }.sizeBytes)

        // The tags change on disk, but only some files show it: odd.ogg has a new time,
        // 01 first.mp3 a new size. b.mp3 looks untouched, so its old tags are kept.
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE, "New B")
        tag("root/odd.ogg", MediaMetadataRetriever.METADATA_KEY_TITLE, "New Odd")
        tag("root/Album/01 first.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE, "New First")
        FakeDocuments.modified("root/odd.ogg", 2_000)
        FakeDocuments.size("root/Album/01 first.mp3", 9_001)
        val progress = mutableListOf<ScanProgress>()
        val second = load(previous = first) { progress += it }

        assertEquals(first.map { it.id }, second.map { it.id })
        assertSame(first.single { it.path == "b.mp3" }, second.single { it.path == "b.mp3" })
        assertEquals("Old B", second.single { it.path == "b.mp3" }.title)
        assertEquals("New Odd", second.single { it.path == "odd.ogg" }.title)
        assertEquals(2_000L, second.single { it.path == "odd.ogg" }.modifiedMs)
        assertEquals("New First", second.single { it.path == "Album/01 first.mp3" }.title)
        // Five songs; b.mp3 skipped. The other two never report a time, so they're always read.
        assertEquals(ScanProgress(0, 4), progress.first())
        assertEquals(ScanProgress(4, 4), progress.last())
    }

    /** PBM looks for changes by itself, and some cloud drives don't say when a file was changed. */
    @Test
    fun aLookThatNobodyAskedForOnlyReadsWhatIsCertainlyNew() {
        listOf("root/b.mp3" to 1_000L, "root/odd.ogg" to 1_000L).forEach { (id, time) -> fingerprint(id, time, 5_000) }
        FakeDocuments.size("root/Album/01 first.mp3", 5_000)
        val first = load()
        fun look() = runBlocking { FolderTrackSource(context, tree).updateTracks(first) }
        look().zip(first).forEach { (now, before) -> assertSame(before, now) }

        listOf("root/b.mp3", "root/odd.ogg", "root/Album/01 first.mp3", "root/Album/02 second.flac").forEach {
            tag(it, MediaMetadataRetriever.METADATA_KEY_TITLE, "New")
        }
        FakeDocuments.modified("root/b.mp3", 2_000)
        FakeDocuments.size("root/Album/01 first.mp3", 6_000)
        // Another time, and another size where there is no time. Not the one that looks the same.
        assertEquals(setOf("b.mp3", "Album/01 first.mp3"), look().filter { it.title == "New" }.map { it.path }.toSet())
        assertEquals("New", load(previous = first).single { it.path == "Album/02 second.flac" }.title)
    }

    @Test
    fun anUnchangedLibraryIsNotReadAgainAndComesBackAsTheSameSongs() {
        listOf("root/b.mp3", "root/odd.ogg", "root/Album/01 first.mp3", "root/Album/02 second.flac", "root/Album/Disc 2/x.m4a")
            .forEachIndexed { i, id -> fingerprint(id, 1_000L + i, 100L + i) }
        val first = load()
        val progress = mutableListOf<ScanProgress>()
        val second = load(previous = first) { progress += it }
        assertEquals(listOf(ScanProgress(0, 0)), progress)
        first.zip(second).forEach { (a, b) -> assertSame(a, b) }
    }

    @Test
    fun aFileWhoseTagsCouldNotBeReadIsTriedAgainNextTime() {
        fingerprint("root/b.mp3", 1_000, 5_000)
        ShadowMediaMetadataRetriever.addException(
            DataSource.toDataSource(context, docUri("root/b.mp3")), IllegalArgumentException("busy"),
        )
        val first = load()
        assertEquals("b", first.single { it.path == "b.mp3" }.title)

        ShadowMediaMetadataRetriever.reset()
        tag("root/b.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE, "Real B")
        assertEquals("Real B", load(previous = first).single { it.path == "b.mp3" }.title)
    }

    @Test
    fun aKeptSongPicksUpACoverAddedToItsFolder() {
        fingerprint("root/Album/02 second.flac", 1_000, 5_000)
        val first = load()
        assertNull(first.single { it.path == "Album/02 second.flac" }.artworkUri)

        FakeDocuments.dir("root/Album", "Album", "02 second.flac" to "audio/flac", "01 first.mp3" to MP3, "Disc 2" to DIR, "folder.png" to "image/png")
        val second = load(previous = first).single { it.path == "Album/02 second.flac" }
        assertEquals(docUri("root/Album/folder.png"), second.artworkUri)
        assertEquals(first.single { it.path == "Album/02 second.flac" }.copy(artworkUri = second.artworkUri), second)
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
    fun discFolderNamesAreRecognised() {
        listOf("CD1", "cd 2", "Disc 01", "Disk2 (bonus)", "DISC3").forEach { assertTrue(it, FolderTrackSource.isDiscFolderName(it)) }
        listOf("Discography", "CD", "Album CD1", "Disc", "Bonus").forEach { assertFalse(it, FolderTrackSource.isDiscFolderName(it)) }
        assertEquals(listOf(1, 2, 1, 2, 3), listOf("CD1", "cd 2", "Disc 01", "Disk2 (bonus)", "DISC3").map { FolderTrackSource.discFolderNumber(it) })
        assertEquals(null, FolderTrackSource.discFolderNumber("Discography"))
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

    @Test
    fun findsTheLyricsFileNamedLikeTheSongAlsoOnARescan() {
        listOf("a.mp3", "b.mp3").forEach { FakeDocuments.modified("root/$it", 1_000) }
        FakeDocuments.dir("root", "Music", "a.mp3" to MP3, "A.LRC" to "audio/x-lrc", "b.mp3" to MP3, "other.lrc" to "text/plain", "CD1" to DIR)
        FakeDocuments.dir("root/CD1", "CD1", "b.mp3" to MP3)
        fun lyrics(tracks: List<Track>) = tracks.associate { it.path to it.lyricsUri }
        val first = load()
        assertEquals(mapOf("CD1/b.mp3" to null, "a.mp3" to docUri("root/A.LRC"), "b.mp3" to null), lyrics(first))
        // Added and removed lyrics are noticed though the songs themselves are unchanged.
        FakeDocuments.dir("root", "Music", "a.mp3" to MP3, "b.mp3" to MP3, "b.lrc" to "application/octet-stream")
        assertEquals(mapOf("a.mp3" to null, "b.mp3" to docUri("root/b.lrc")), lyrics(load(first)))
    }

    private companion object {
        const val MP3 = "audio/mpeg"
        const val DIR = Document.MIME_TYPE_DIR
    }
}
