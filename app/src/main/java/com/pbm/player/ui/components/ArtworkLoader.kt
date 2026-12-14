package com.pbm.player.ui.components

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.request.Options
import coil3.request.crossfade
import coil3.toCoilUri
import com.pbm.player.data.ArtworkSource
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem

/**
 * The app's single Coil [ImageLoader], teaching it to load [ArtworkSource]s. Defaults (memory
 * cache, decoding at the displayed size) are otherwise kept; there is no network.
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
        add(Keyer<ArtworkSource.Embedded> { source, _ -> embeddedKey(source) })
        add(EmbeddedArtworkFetcher.Factory(pictures))
    }
    .build()

/** Cache key of an embedded picture. */
internal fun embeddedKey(source: ArtworkSource.Embedded): String = "embedded:" + source.audioUri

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
    private val permits = Semaphore(maxConcurrent)
    // Requests for the same URI share one extraction. Unrelated URIs can load in parallel.
    private val readLocks = Array(16) { Mutex() }
    private val recentPictures = object : LruCache<Uri, ByteArray>(8 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: ByteArray) = value.size
    }

    // Files without a picture, so scrolling back does not reopen them. Held in memory only; at
    // ~150 bytes per file even a 10,000 song library stays around a megabyte.
    private val withoutPicture: MutableSet<Uri> = ConcurrentHashMap.newKeySet()

    suspend fun load(uri: Uri): ByteArray {
        val readLock = readLocks[(uri.hashCode() and Int.MAX_VALUE) % readLocks.size]
        return readLock.withLock {
            recentPictures.get(uri)?.let { return@withLock it }
            if (uri in withoutPicture) throw NoEmbeddedPictureException(uri)
            permits.withPermit {
                withContext(Dispatchers.IO) {
                    val bytes = runCatching { read(uri) }.getOrNull()
                    if (bytes == null || bytes.isEmpty()) {
                        withoutPicture += uri
                        throw NoEmbeddedPictureException(uri)
                    }
                    if (bytes.size <= recentPictures.maxSize()) recentPictures.put(uri, bytes)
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

/** Fetches the picture inside an audio file as image bytes for Coil's decoders. */
internal class EmbeddedArtworkFetcher(
    private val source: ArtworkSource.Embedded,
    private val options: Options,
    private val pictures: EmbeddedPictures,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bytes = pictures.load(source.audioUri)
        return SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), FileSystem.SYSTEM),
            mimeType = null, // Decoders sniff JPEG/PNG from the bytes.
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val pictures: EmbeddedPictures) : Fetcher.Factory<ArtworkSource.Embedded> {
        override fun create(
            data: ArtworkSource.Embedded,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = EmbeddedArtworkFetcher(data, options, pictures)
    }
}
