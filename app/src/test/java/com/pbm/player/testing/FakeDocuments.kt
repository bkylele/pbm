package com.pbm.player.testing

import android.content.pm.ProviderInfo
import android.database.ContentObserver
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CopyOnWriteArrayList
import org.robolectric.Robolectric

/** An in-memory document tree. Document ids are paths like "root/Album/01 first.mp3". */
class FakeDocuments : DocumentsProvider() {
    companion object {
        const val AUTHORITY = "com.pbm.player.test.documents"

        private class Doc(val name: String, val mime: String, val children: List<String>)
        private val docs = mutableMapOf<String, Doc>()
        /** Folders that may not be read. */
        val failing = mutableSetOf<String>()
        /** Folders whose storage doesn't answer, such as a memory card that is out. */
        val offline = mutableSetOf<String>()
        private val lastModified = mutableMapOf<String, Long>()

        private val sizes = mutableMapOf<String, Long>()
        private val contents = mutableMapOf<String, File>()
        private val gone = mutableSetOf<String>()

        /** The listings of folders that nobody has closed yet. */
        private val open = CopyOnWriteArrayList<Listing>()

        val openListings: List<String> get() = open.map { it.folder }

        /** The folders that somebody is told about when they change. */
        val watched: List<String> get() = open.filter { it.isWatched }.map { it.folder }

        /** Gives the document [id] a last-modified time; others report none. */
        fun modified(id: String, ms: Long) {
            lastModified[id] = ms
        }

        /** Gives the document [id] a size in bytes; others report none. */
        fun size(id: String, bytes: Long) {
            sizes[id] = bytes
        }

        /** Opening the document [id] reads [file]; others can't be opened. */
        fun content(id: String, file: File) {
            contents[id] = file
        }

        /**
         * The file behind the document [id] no longer exists, or its volume isn't mounted. Any
         * use of its uri then throws what Android's storage provider throws: see [isChildDocument].
         */
        fun remove(id: String) {
            gone += id
        }

        fun reset() {
            docs.clear()
            lastModified.clear()
            sizes.clear()
            contents.clear()
            gone.clear()
            failing.clear()
            offline.clear()
            open.clear()
        }

        /** The tree uri the folder picker would return for the folder with id [rootId]. */
        fun treeUri(rootId: String): Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, rootId)

        /** Registers the provider with Robolectric's content resolver. */
        fun install() {
            val info = ProviderInfo().apply {
                authority = AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            }
            Robolectric.buildContentProvider(FakeDocuments::class.java).create(info)
        }

        /** Also lists the existing document [targetId] inside folder [parentId] (a link). */
        fun link(parentId: String, targetId: String) {
            val parent = docs.getValue(parentId)
            docs[parentId] = Doc(parent.name, parent.mime, parent.children + targetId)
        }

        /** A new file or folder arrives in the folder [parentId], which Android's storage provider announces. */
        fun arrives(parentId: String, name: String, mime: String) {
            val parent = docs.getValue(parentId)
            docs["$parentId/$name"] = Doc(name, mime, emptyList())
            docs[parentId] = Doc(parent.name, parent.mime, parent.children + "$parentId/$name")
            changed(parentId)
        }

        /** Something happens in the folder [id], such as the end of a copy. */
        fun changed(id: String) = open.filter { it.folder == id }.forEach(Listing::tell)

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
        require(parentDocumentId !in offline) { "Missing file for $parentDocumentId" }
        return cursor(projection, docs.getValue(parentDocumentId).children, folder = parentDocumentId)
    }

    /**
     * Like `FileSystemProvider.DirectoryCursor` of Android: as long as the listing of a folder is
     * open, those who registered with it are told of changes in the folder.
     */
    private class Listing(columns: Array<out String>, val folder: String) : MatrixCursor(columns) {
        var isWatched = false
            private set

        init {
            open += this
        }

        override fun registerContentObserver(observer: ContentObserver) {
            super.registerContentObserver(observer)
            isWatched = true
        }

        fun tell() = onChange(false)

        override fun close() {
            super.close()
            open -= this
        }
    }

    /**
     * Android checks this before every access through a picked folder. For a missing file its
     * storage provider (FileSystemProvider) doesn't answer false or throw FileNotFoundException:
     * it throws this IllegalArgumentException, which reaches the app as is.
     */
    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        require(documentId !in gone) {
            "Failed to determine if $documentId is child of $parentDocumentId: java.io.FileNotFoundException: Missing file for $documentId"
        }
        return documentId.startsWith("$parentDocumentId/")
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val file = contents[documentId] ?: throw FileNotFoundException(documentId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun cursor(projection: Array<out String>?, ids: List<String>, folder: String? = null): Cursor {
        val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        return (if (folder == null) MatrixCursor(columns) else Listing(columns, folder)).apply {
            ids.forEach { id ->
                val doc = docs[id] ?: Doc(id.substringAfterLast('/'), Document.MIME_TYPE_DIR, emptyList())
                addRow(columns.map { column ->
                    when (column) {
                        Document.COLUMN_DOCUMENT_ID -> id
                        Document.COLUMN_DISPLAY_NAME -> doc.name
                        Document.COLUMN_MIME_TYPE -> doc.mime
                        Document.COLUMN_LAST_MODIFIED -> lastModified[id]
                        Document.COLUMN_SIZE -> sizes[id]
                        else -> null
                    }
                })
            }
        }
    }
}
