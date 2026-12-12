package com.pbm.player.data

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

/**
 * Runs the real [FolderTrackSource] against an in-memory folder tree served by a fake
 * [DocumentsProvider] (the kind of provider behind the system folder picker).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolderTrackSourceTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root")

    @Before
    fun setUp() {
        FakeDocuments.reset()
        FakeDocuments.dir("root", "Music", "b.mp3" to MP3, "Album" to DIR, "cover.jpg" to "image/jpeg",
            ".hidden.mp3" to MP3, ".stash" to DIR, "list.m3u" to "audio/x-mpegurl", "odd.ogg" to "application/ogg")
        FakeDocuments.dir("root/Album", "Album", "02 second.flac" to "audio/flac", "01 first.mp3" to MP3, "Disc 2" to DIR)
        FakeDocuments.dir("root/Album/Disc 2", "Disc 2", "x.m4a" to "audio/mp4")
        FakeDocuments.dir("root/.stash", ".stash", "secret.mp3" to MP3)
        val info = ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        }
        Robolectric.buildContentProvider(FakeDocuments::class.java).create(info)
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

    /** An in-memory document tree. Document ids are paths like "root/Album/01 first.mp3". */
    class FakeDocuments : DocumentsProvider() {
        companion object {
            private class Doc(val name: String, val mime: String, val children: List<String>)
            private val docs = mutableMapOf<String, Doc>()
            val failing = mutableSetOf<String>()

            fun reset() {
                docs.clear()
                failing.clear()
            }

            fun dir(id: String, name: String, vararg children: Pair<String, String>) {
                docs[id] = Doc(name, Document.MIME_TYPE_DIR, children.map { "$id/${it.first}" })
                children.filter { it.second != Document.MIME_TYPE_DIR }.forEach { (child, mime) ->
                    docs["$id/$child"] = Doc(child, mime, emptyList())
                }
            }
        }

        override fun onCreate() = true

        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: arrayOf(Root.COLUMN_ROOT_ID))

        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
            cursor(projection, listOf(documentId))

        override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
            if (parentDocumentId in failing) throw SecurityException("no access to $parentDocumentId")
            return cursor(projection, docs.getValue(parentDocumentId).children)
        }

        override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith("$parentDocumentId/")

        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
            throw FileNotFoundException(documentId)

        private fun cursor(projection: Array<out String>?, ids: List<String>): Cursor {
            val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
            return MatrixCursor(columns).apply {
                ids.forEach { id ->
                    val doc = docs[id] ?: Doc(id.substringAfterLast('/'), Document.MIME_TYPE_DIR, emptyList())
                    addRow(columns.map { column ->
                        when (column) {
                            Document.COLUMN_DOCUMENT_ID -> id
                            Document.COLUMN_DISPLAY_NAME -> doc.name
                            Document.COLUMN_MIME_TYPE -> doc.mime
                            else -> null
                        }
                    })
                }
            }
        }
    }

    private companion object {
        const val AUTHORITY = "com.pbm.player.test.documents"
        const val MP3 = "audio/mpeg"
        const val DIR = Document.MIME_TYPE_DIR
    }
}
