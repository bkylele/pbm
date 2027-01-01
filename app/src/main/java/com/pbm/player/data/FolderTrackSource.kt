package com.pbm.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext

/**
 * Folder-based [TrackSource]: scans the SAF tree [treeUri] (granted via OpenDocumentTree) for
 * audio files using only ContentResolver + DocumentsContract.
 *
 * Rescans are cheap: every folder is listed again (that is how new, removed and changed files
 * are found), but a file whose size and last-modified time match the previous scan keeps its
 * tags instead of being opened again. Opening and parsing files is what makes a scan of
 * thousands of songs take minutes; listing folders takes seconds.
 *
 * Extension points: [isAudioFile] decides which files count as audio, [readTags] reads metadata.
 */
class FolderTrackSource(context: Context, private val treeUri: Uri) : TrackSource {

    private val context = context.applicationContext

    /** The folders of the last [scan], those nearest to the top first, and how many entries each has. */
    private val listings = MutableSharedFlow<Map<String, Int>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A listed folder; [cover] is its best cover image (see [coverPriority]). */
    private class Folder(val name: String, val parent: Folder?) {
        var cover: String? = null
        var coverPriority = Int.MAX_VALUE

        /**
         * The artwork of the songs in this folder (see [findCover]). Set once by [scan] when the
         * whole tree is listed, before anything reads it; one object shared by all those songs.
         */
        var coverUri: Uri? = null

        /** The lyrics files in this folder, by lowercase name without the extension. */
        val lyrics = HashMap<String, String>()
    }

    private class Entry(
        val path: String,
        val name: String,
        val folder: Folder,
        val lastModifiedMs: Long,
        /** File size in bytes, or -1 when the provider doesn't say. */
        val sizeBytes: Long,
        /** Where the player opens the file; its string form is the track's id. */
        val uri: Uri,
    )

    override suspend fun loadTracks(
        previous: List<Track>,
        onProgress: (ScanProgress) -> Unit,
    ): List<Track> = load(previous, mayReadAgain = true, onProgress)

    override suspend fun updateTracks(previous: List<Track>): List<Track> = load(previous, mayReadAgain = false) {}

    // Listing is IO; matching the files to [previous] goes through every one of them, thousands
    // at each launch, and the caller is usually the main thread: it runs on Dispatchers.Default.
    private suspend fun load(
        previous: List<Track>,
        mayReadAgain: Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): List<Track> = withContext(Dispatchers.Default) {
        val entries = withContext(Dispatchers.IO) { scan() }
        val known = previous.associateBy { it.id }
        // Unchanged files keep the tags read last time; only new or changed ones are opened.
        val tracks = arrayOfNulls<Track>(entries.size)
        val toRead = ArrayList<Int>()
        entries.forEachIndexed { index, entry ->
            val reused = known[entry.uri.toString()]?.takeIf { isUnchanged(it, entry, mayReadAgain) }?.withListing(entry)
            if (reused != null) tracks[index] = reused else toRead += index
        }
        onProgress(ScanProgress(0, toRead.size))
        val done = AtomicInteger()
        val metadataDispatcher = Dispatchers.IO.limitedParallelism(4)
        toRead
            .map { index ->
                async(metadataDispatcher) {
                    tracks[index] = readTags(entries[index])
                    onProgress(ScanProgress(done.incrementAndGet(), toRead.size))
                }
            }
            .awaitAll()
        tracks.map { checkNotNull(it) }
    }

    /**
     * True when [entry] is the same file [track] was read from: same last-modified time and
     * size. Where the provider doesn't know the time (0), only reading the file again can tell,
     * which is done if [mayReadAgain].
     */
    private fun isUnchanged(track: Track, entry: Entry, mayReadAgain: Boolean): Boolean {
        val isSameTime = if (entry.lastModifiedMs > 0) track.modifiedMs == entry.lastModifiedMs else !mayReadAgain
        return isSameTime && track.sizeBytes == entry.sizeBytes
    }

    /**
     * [this] with the details that come from listing rather than from the file's tags: the
     * path (the file may have moved), the folder's cover image and the song's lyrics file (they
     * may have been added).
     * Returns the same object when nothing changed, so an unchanged library compares cheaply.
     */
    private fun Track.withListing(entry: Entry): Track {
        val artwork = entry.folder.coverUri
        val lyrics = findLyrics(entry)
        return if (path == entry.path && artworkUri == artwork && lyricsUri == lyrics) this else {
            copy(path = entry.path, artworkUri = artwork, lyricsUri = lyrics)
        }
    }

    /** The lyrics file named like the song, such as "01 Song.lrc" beside "01 Song.mp3". */
    private fun findLyrics(entry: Entry): Uri? = entry.folder.lyrics.takeIf { it.isNotEmpty() }
        ?.get(entry.name.substringBeforeLast('.').lowercase())
        ?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }

    override fun changes(): Flow<Unit> = FolderWatch(context, treeUri).changes(listings)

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
        // Triples of (document id, relative folder path prefix, folder).
        val pending = ArrayDeque<Triple<String, String, Folder>>()
        pending.add(Triple(rootId, "", Folder("", null)))
        // Providers with links can contain folder loops; list each folder once.
        val visited = mutableSetOf<String>()
        val listed = LinkedHashMap<String, Int>()
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dirId, prefix, folder) = pending.removeFirst()
            if (!visited.add(dirId)) continue
            try {
                listed[dirId] = listChildren(dirId, prefix, folder, found, pending)
            } catch (e: SecurityException) {
                if (dirId == rootId) throw e
            } catch (e: IllegalArgumentException) {
                if (dirId == rootId) throw e
            }
        }
        // Before any file is opened, which can take a while: what arrives meanwhile must be noticed.
        listings.tryEmit(listed)
        // Now that every cover is known (a folder may list its songs before its cover), once per folder.
        for (folder in found.mapTo(HashSet()) { it.folder }) folder.coverUri = findCover(folder)
        return found.sortedWith(compareBy(PATH_ORDER) { it.path })
    }

    /** Adds what is in the folder [dirId] to [found] and [pending], and returns how many entries it has. */
    private suspend fun listChildren(
        dirId: String,
        prefix: String,
        folder: Folder,
        found: MutableList<Entry>,
        pending: ArrayDeque<Triple<String, String, Folder>>,
    ): Int {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        // The Bundle-based query is what document providers implement since Android 8 (minSdk).
        val cursor = context.contentResolver.query(childrenUri, projection, null, null)
            ?: throw IllegalArgumentException("No cursor for $childrenUri")
        return cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val mime = it.getString(2)
                if (name.startsWith(".")) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    pending.add(Triple(id, "$prefix$name/", Folder(name, folder)))
                } else if (name.endsWith(LYRICS_EXTENSION, ignoreCase = true)) {
                    folder.lyrics[name.dropLast(LYRICS_EXTENSION.length).lowercase()] = id
                } else if (isAudioFile(name, mime)) {
                    val modified = if (it.isNull(3)) 0L else it.getLong(3)
                    val size = if (it.isNull(4)) -1L else it.getLong(4)
                    val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    found.add(Entry("$prefix$name", name, folder, modified.coerceAtLeast(0L), size, uri))
                } else {
                    val priority = coverPriority(name)
                    if (priority < folder.coverPriority) {
                        folder.coverPriority = priority
                        folder.cover = id
                    }
                }
            }
            it.count
        }
    }

    /**
     * Reads tags for one file; falls back to the file name if tags are unavailable.
     *
     * Rescans keep the result for unchanged files, so when this starts reading something new,
     * bump `TrackCache.VERSION`: older caches are then dropped and every file is read again.
     */
    private fun readTags(entry: Entry): Track {
        val uri = entry.uri
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var albumArtist: String? = null
        var trackNumber: Int? = null
        var discNumber: Int? = null
        var year: Int? = null
        var readOk = false
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            trackNumber = parseNumber(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
            discNumber = parseNumber(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER))
            year = parseYear(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE),
            )
            readOk = true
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
            albumArtist = albumArtist?.trim()?.takeIf { it.isNotEmpty() },
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = year,
            path = entry.path,
            dateAddedMs = entry.lastModifiedMs,
            artworkUri = entry.folder.coverUri,
            lyricsUri = findLyrics(entry),
            // Without the file's time a rescan reads it again: a failed read (say the file was
            // busy) gets another chance instead of keeping the fallback values for good.
            modifiedMs = if (readOk) entry.lastModifiedMs else 0L,
            sizeBytes = entry.sizeBytes,
        )
    }

    /**
     * The cover image for songs in [folder]: its own cover, else (for "CD1"-style disc folders
     * only) the parent's. Resolved after the scan, so listing order does not matter.
     */
    private fun findCover(folder: Folder): Uri? =
        (folder.cover ?: folder.parent?.takeIf { isDiscFolderName(folder.name) }?.cover)
            ?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }

    internal companion object {
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "mka", "amr",
        )

        private const val LYRICS_EXTENSION = ".lrc"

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

        private val COVER_NAMES = listOf("cover", "folder", "front", "album", "albumart")
        private val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        private val DISC_FOLDER = Regex("^(cd|dis[ck])\\s*([0-9]+)", RegexOption.IGNORE_CASE)

        /** Index of [name] in [COVER_NAMES] (lower is better), or [Int.MAX_VALUE] if it is no cover image. */
        internal fun coverPriority(name: String): Int {
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension !in COVER_EXTENSIONS) return Int.MAX_VALUE
            val index = COVER_NAMES.indexOf(name.substringBeforeLast('.').lowercase())
            return if (index < 0) Int.MAX_VALUE else index
        }

        /** True for folders like "CD1", "disc 02" or "Disk2 (bonus)" that split one album. */
        internal fun isDiscFolderName(name: String): Boolean = discFolderMatch(name) != null

        /** The disc a "CD2" or "Disc 02" folder holds (2); null for other folders. */
        internal fun discFolderNumber(name: String): Int? =
            discFolderMatch(name)?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it > 0 }

        // Most folder names can't be disc folders; skip the regex for them.
        private fun discFolderMatch(name: String): MatchResult? =
            if (name.firstOrNull()?.lowercaseChar() in DISC_FOLDER_STARTS) DISC_FOLDER.find(name) else null

        private val DISC_FOLDER_STARTS = setOf('c', 'd')

        /** "3" or "3/12" -> 3; null for blank, garbage, zero or negative values. */
        internal fun parseNumber(value: String?): Int? =
            value?.trim()?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

        /** [year] if it is a positive number, else the leading 4-digit year of [date] ("20040101T..." -> 2004). */
        internal fun parseYear(year: String?, date: String?): Int? =
            year?.trim()?.toIntOrNull()?.takeIf { it > 0 }
                ?: date?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }?.toInt()?.takeIf { it > 0 }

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
