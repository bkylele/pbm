package com.pbm.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Folder-based [TrackSource]: scans the SAF tree [treeUri] (granted via OpenDocumentTree) for
 * audio files using only ContentResolver + DocumentsContract.
 *
 * Extension points: [isAudioFile] decides which files count as audio, [readTags] reads metadata.
 */
class FolderTrackSource(context: Context, private val treeUri: Uri) : TrackSource {

    private val context = context.applicationContext

    private class Entry(val path: String, val documentId: String, val name: String)

    override suspend fun loadTracks(onProgress: (ScanProgress) -> Unit): List<Track> = coroutineScope {
        val entries = withContext(Dispatchers.IO) { scan() }
        onProgress(ScanProgress(0, entries.size))
        val done = AtomicInteger()
        val metadataDispatcher = Dispatchers.IO.limitedParallelism(4)
        entries
            .map { entry ->
                async(metadataDispatcher) {
                    readTags(entry).also { onProgress(ScanProgress(done.incrementAndGet(), entries.size)) }
                }
            }
            .awaitAll()
    }

    /** Display name of the picked folder, or null if it cannot be read. */
    override suspend fun name(): String? = withContext(Dispatchers.IO) {
        try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri, DocumentsContract.getTreeDocumentId(treeUri),
            )
            context.contentResolver.query(
                uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Walks the tree and returns audio entries sorted by relative path. */
    private suspend fun scan(): List<Entry> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val found = mutableListOf<Entry>()
        // Pairs of (document id, relative folder path prefix).
        val pending = ArrayDeque<Pair<String, String>>()
        pending.add(rootId to "")
        // Providers with links can contain folder loops; list each folder once.
        val visited = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dirId, prefix) = pending.removeFirst()
            if (!visited.add(dirId)) continue
            try {
                listChildren(dirId, prefix, found, pending)
            } catch (e: SecurityException) {
                if (dirId == rootId) throw e
            } catch (e: IllegalArgumentException) {
                if (dirId == rootId) throw e
            }
        }
        return found.sortedWith(compareBy(PATH_ORDER) { it.path })
    }

    private suspend fun listChildren(
        dirId: String,
        prefix: String,
        found: MutableList<Entry>,
        pending: ArrayDeque<Pair<String, String>>,
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        // The Bundle-based query is what document providers implement since Android 8 (minSdk).
        val cursor = context.contentResolver.query(childrenUri, projection, null, null)
            ?: throw IllegalArgumentException("No cursor for $childrenUri")
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val mime = it.getString(2)
                if (name.startsWith(".")) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    pending.add(id to "$prefix$name/")
                } else if (isAudioFile(name, mime)) {
                    found.add(Entry("$prefix$name", id, name))
                }
            }
        }
    }

    /** Reads tags for one file; falls back to the file name if tags are unavailable. */
    private fun readTags(entry: Entry): Track {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (e: RuntimeException) {
            // Unreadable tags: keep fallback values.
        } finally {
            retriever.release()
        }
        return Track(
            id = uri.toString(),
            uri = uri,
            title = title?.takeIf { it.isNotBlank() } ?: entry.name.substringBeforeLast('.'),
            artist = artist?.takeIf { it.isNotBlank() },
            album = album?.takeIf { it.isNotBlank() },
            durationMs = duration,
        )
    }

    internal companion object {
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "mka", "amr",
        )

        /**
         * Folder-by-folder, case-insensitive order ("Album/x" before "Album 2/y", like a file
         * browser), compared segment by segment rather than as one string.
         */
        internal val PATH_ORDER = Comparator<String> { a, b ->
            val left = a.split('/')
            val right = b.split('/')
            for (i in 0 until minOf(left.size, right.size)) {
                val c = String.CASE_INSENSITIVE_ORDER.compare(left[i], right[i])
                if (c != 0) return@Comparator c
            }
            left.size - right.size
        }

        /** Playlist formats report audio mime types (e.g. audio/x-mpegurl) but are not songs. */
        private val PLAYLIST_EXTENSIONS = setOf("m3u", "m3u8", "pls", "wpl", "xspf", "cue")

        /** Audio detection rule: audio mime type, or a known audio extension as fallback. */
        internal fun isAudioFile(name: String, mimeType: String?): Boolean {
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension in PLAYLIST_EXTENSIONS) return false
            return mimeType?.startsWith("audio/") == true || extension in AUDIO_EXTENSIONS
        }
    }
}
