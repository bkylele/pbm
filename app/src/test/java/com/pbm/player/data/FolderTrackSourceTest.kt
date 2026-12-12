package com.pbm.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.pbm.player.testing.FakeDocuments
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

    private companion object {
        const val MP3 = "audio/mpeg"
        const val DIR = Document.MIME_TYPE_DIR
    }
}
