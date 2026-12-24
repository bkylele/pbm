package com.pbm.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Scale
import coil3.size.pxOrElse
import coil3.toBitmap
import coil3.toCoilUri
import com.pbm.player.data.ArtworkSource
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/**
 * The app's single Coil [ImageLoader], teaching it to load [ArtworkSource]s. Defaults (memory
 * cache, decoding at the displayed size) are otherwise kept; there is no network. Its disk cache
 * holds small copies of embedded pictures (see [EmbeddedArtworkFetcher]).
 *
 * Extension point: a new [ArtworkSource] kind gets a mapper (if it is just another uri) or a
 * keyer and fetcher registered here, like the two kinds below.
 */
fun artworkImageLoader(
    context: PlatformContext,
    pictures: EmbeddedPictures = EmbeddedPictures(retrieverReader(context)),
): ImageLoader = ImageLoader.Builder(context)
    .crossfade(true)
    .components {
        // Image files are plain content:// uris; Coil's built-in content fetcher loads them.
        add(Mapper<ArtworkSource.ImageFile, coil3.Uri> { source, _ -> source.uri.toCoilUri() })
        // Memory-cache embedded pictures by value, so equal sources share one entry.
        add(Keyer<ArtworkSource.Embedded> { source, options -> embeddedKey(source, options) })
        add(EmbeddedArtworkFetcher.Factory(pictures))
    }
    // Only embedded pictures use it: Coil's own fetchers write to disk for network images alone.
    .diskCache {
        DiskCache.Builder()
            .directory(File(context.cacheDir, "artwork-thumbnails").toOkioPath())
            .maxSizeBytes(THUMBNAIL_CACHE_BYTES)
            .build()
    }
    .build()

/**
 * Memory-cache key of an embedded picture loaded with [options]. Small copies get their own key:
 * a small copy decoded whole looks complete to Coil, which would show it, blurred, wherever the
 * picture is needed larger.
 */
internal fun embeddedKey(source: ArtworkSource.Embedded, options: Options): String =
    (if (usesThumbnail(source, options)) "embedded-small:" else "embedded:") + source.modifiedMs + ":" + source.audioUri

/** Whether a small copy from the disk cache can serve [options]; not for files that may have changed unnoticed. */
private fun usesThumbnail(source: ArtworkSource.Embedded, options: Options): Boolean =
    source.modifiedMs != 0L &&
        options.size.width.pxOrElse { Int.MAX_VALUE } <= THUMBNAIL_PX &&
        options.size.height.pxOrElse { Int.MAX_VALUE } <= THUMBNAIL_PX

/** Thrown when an audio file has no picture (or cannot be read); the request then fails. */
class NoEmbeddedPictureException(uri: Uri) : Exception("No embedded picture in $uri")

/**
 * Reads embedded pictures with bounded parallelism. Keep recent encoded pictures so a cover,
 * thumbnail and tint can decode at different sizes without reopening the same file.
 *
 * Opening an audio file is slow on SAF storage, so a fast fling over thousands of rows must not
 * open them all at once: at most [maxConcurrent] reads run together, and a request that is
 * cancelled while waiting (its row scrolled away) simply never starts. [read] is the seam for
 * tests; it returns the picture bytes, or null when there is none.
 */
class EmbeddedPictures(
    private val read: (Uri) -> ByteArray?,
    maxConcurrent: Int = 4,
) {
    /** What was read from a file while it had this last-modified time (0 when unknown). */
    private class Picture(val modifiedMs: Long, val bytes: ByteArray)

    private val permits = Semaphore(maxConcurrent)
    // Requests for the same URI share one extraction. Unrelated URIs can load in parallel.
    private val readLocks = Array(16) { Mutex() }
    private val recentPictures = object : LruCache<Uri, Picture>(8 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: Picture) = value.bytes.size
    }

    // Files without a picture (and their last-modified time), so scrolling back does not reopen
    // them. Held in memory only; at ~150 bytes per file even a 10,000 song library stays around
    // a megabyte.
    private val withoutPicture = ConcurrentHashMap<Uri, Long>()

    /**
     * The picture in the file at [uri]. What was read before is used again, unless [modifiedMs]
     * says the file has changed since; callers that don't know its last-modified time pass 0.
     */
    suspend fun load(uri: Uri, modifiedMs: Long = 0L): ByteArray {
        fun isCurrent(readAtMs: Long?) = readAtMs != null && (modifiedMs == 0L || modifiedMs == readAtMs)
        val readLock = readLocks[(uri.hashCode() and Int.MAX_VALUE) % readLocks.size]
        return readLock.withLock {
            recentPictures.get(uri)?.takeIf { isCurrent(it.modifiedMs) }?.let { return@withLock it.bytes }
            if (isCurrent(withoutPicture[uri])) throw NoEmbeddedPictureException(uri)
            permits.withPermit {
                withContext(Dispatchers.IO) {
                    val bytes = runCatching { read(uri) }.getOrNull()
                    if (bytes == null || bytes.isEmpty()) {
                        withoutPicture[uri] = modifiedMs
                        throw NoEmbeddedPictureException(uri)
                    }
                    withoutPicture.remove(uri)
                    if (bytes.size <= recentPictures.maxSize()) recentPictures.put(uri, Picture(modifiedMs, bytes))
                    bytes
                }
            }
        }
    }
}

/** Reads the picture with the platform's tag parser; the retriever is always released. */
private fun retrieverReader(context: Context): (Uri) -> ByteArray? = { uri ->
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        retriever.embeddedPicture
    } finally {
        retriever.release()
    }
}

/**
 * Fetches the picture inside an audio file as image bytes for Coil's decoders.
 *
 * Lists show hundreds of covers, and finding each inside an audio file is slow (a phone opens the
 * file through its storage provider and media service), so a copy of at most [THUMBNAIL_PX] is
 * kept in the loader's disk cache and used from then on, also after a restart. Larger requests
 * (the player's cover) always read the file.
 */
internal class EmbeddedArtworkFetcher(
    private val source: ArtworkSource.Embedded,
    private val options: Options,
    private val pictures: EmbeddedPictures,
    private val imageLoader: ImageLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val thumbnails = imageLoader.diskCache
        if (thumbnails == null || !usesThumbnail(source, options)) return result(pictures.load(source.audioUri, source.modifiedMs))
        val key = "${source.modifiedMs}:${source.audioUri}"
        thumbnails.readChecked(key)?.let { return result(it) }
        val picture = pictures.load(source.audioUri, source.modifiedMs)
        val thumbnail = thumbnailOf(picture) ?: return result(picture)
        thumbnails.writeChecked(key, thumbnail)
        return result(thumbnail)
    }

    private fun result(bytes: ByteArray) = SourceFetchResult(
        source = ImageSource(Buffer().write(bytes), FileSystem.SYSTEM),
        mimeType = null, // Decoders sniff JPEG/PNG from the bytes.
        dataSource = DataSource.DISK,
    )

    /**
     * [picture] scaled so that its shorter side is [THUMBNAIL_PX] (lists crop covers to a
     * square), or as it is when it's no larger. Null when it can't be decoded.
     */
    private suspend fun thumbnailOf(picture: ByteArray): ByteArray? {
        val request = ImageRequest.Builder(options.context)
            .data(picture)
            .size(THUMBNAIL_PX)
            .scale(Scale.FILL)
            .allowHardware(false) // Its pixels are read below.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val decoded = imageLoader.execute(request) as? SuccessResult ?: return null
        if (!decoded.isSampled) return picture
        val bitmap = decoded.image.toBitmap()
        val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        return Buffer().also { bitmap.compress(format, THUMBNAIL_QUALITY, it.outputStream()) }.readByteArray()
    }

    class Factory(private val pictures: EmbeddedPictures) : Fetcher.Factory<ArtworkSource.Embedded> {
        override fun create(
            data: ArtworkSource.Embedded,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = EmbeddedArtworkFetcher(data, options, pictures, imageLoader)
    }
}

/**
 * The bytes [writeChecked] stored under [key], or null. A phone that loses power can leave files
 * empty or full of zeros, which would hide that cover for good, so damaged ones are dropped.
 */
private fun DiskCache.readChecked(key: String): ByteArray? = try {
    val stored = openSnapshot(key)?.use { entry -> fileSystem.read(entry.data) { readByteArray() } }
    val bytes = stored?.takeIf { it.size > Long.SIZE_BYTES }?.copyOf(stored.size - Long.SIZE_BYTES)
    if (bytes != null && Buffer().write(stored, bytes.size, Long.SIZE_BYTES).readLong() == checksum(bytes)) {
        bytes
    } else {
        if (stored != null) remove(key)
        null
    }
} catch (e: IOException) {
    Log.w(TAG, "Could not read a thumbnail", e)
    null
}

/** Stores [bytes] followed by their checksum. A failure (such as a full disk) only means they're made again. */
private fun DiskCache.writeChecked(key: String, bytes: ByteArray) {
    try {
        val editor = openEditor(key) ?: return // Another request is storing the same picture.
        try {
            fileSystem.write(editor.data) { write(bytes).writeLong(checksum(bytes)) }
            editor.commit()
        } catch (e: IOException) {
            editor.abort()
            throw e
        }
    } catch (e: IOException) {
        Log.w(TAG, "Could not store a thumbnail", e)
    }
}

private fun checksum(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

private const val TAG = "ArtworkLoader"

/** Enough for an album card in a phone's two-column grid; larger covers read the file. */
internal const val THUMBNAIL_PX = 640
private const val THUMBNAIL_QUALITY = 85
/** Around 1,000 covers. In the cache folder, so Android may delete them when space runs out. */
private const val THUMBNAIL_CACHE_BYTES = 100L * 1024 * 1024
