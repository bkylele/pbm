package com.pbm.player.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal const val UPCOMING_PRELOAD_COUNT = 3

/** Shares a small cache of local audio file prefixes with ExoPlayer's normal playlist sources. */
@OptIn(UnstableApi::class)
internal class PlaybackPreloadCache(context: Context) {
    private val cache by lazy {
        SimpleCache(
            File(context.cacheDir, "audio-preload"),
            LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
            StandaloneDatabaseProvider(context),
        )
    }
    private val upstream = DefaultDataSource.Factory(context)
    private fun cacheFactory() = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    private val reader by lazy { cacheFactory().setCacheWriteDataSinkFactory(null) }
    private val writer by lazy {
        // Bound each cache reservation. The unbounded upstream request can report a file
        // larger than the entire cache, even though we stop after reading its first MiB.
        cacheFactory().setCacheWriteDataSinkFactory(
            CacheDataSink.Factory().setCache(cache).setFragmentSize(2 * PREFIX_BYTES),
        )
    }
    // ExoPlayer opens sources on its loader threads, so cache initialization also stays off main.
    val playbackDataSource = DataSource.Factory { reader.createDataSource() }

    private data class Target(val uri: Uri, val key: String)

    fun preloadUpcoming(scope: CoroutineScope): Player.Listener {
        val window = MutableStateFlow(emptyList<Target>())
        scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(32 * 1024)
            window.collectLatest { targets ->
                for (target in targets) {
                    try {
                        warmPrefix(target, buffer)
                    } catch (error: IOException) {
                        Log.d(TAG, "Could not warm an upcoming audio file", error)
                    } catch (error: SecurityException) {
                        Log.d(TAG, "Could not access an upcoming audio file", error)
                    }
                }
            }
        }
        return object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                window.value = if (player.playbackState == Player.STATE_READY && !player.isLoading) {
                    player.upcomingIndices(UPCOMING_PRELOAD_COUNT).mapNotNull { index ->
                        val source = player.getMediaItemAt(index).localConfiguration
                        source?.customCacheKey?.let { Target(source.uri, it) }
                    }
                } else emptyList()
            }
        }
    }

    private suspend fun warmPrefix(target: Target, buffer: ByteArray) {
        currentCoroutineContext().ensureActive()
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(target.key))
        val targetBytes = if (length >= 0L) minOf(length, PREFIX_BYTES) else PREFIX_BYTES
        if (targetBytes == 0L || cache.isCached(target.key, 0, targetBytes)) return
        val source = writer.createDataSource()
        try {
            // Open with the real file length so the cache can remember it for the extractor.
            // Closing after the prefix commits only the bytes we consumed.
            source.open(DataSpec.Builder()
                .setUri(target.uri)
                .setKey(target.key)
                .setFlags(DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
                .build())
            var remaining = targetBytes.toInt()
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val count = source.read(buffer, 0, minOf(remaining, buffer.size))
                if (count == C.RESULT_END_OF_INPUT) break
                remaining -= count
            }
        } finally {
            source.close()
        }
    }

    private companion object {
        const val TAG = "PlaybackPreloadCache"
        const val PREFIX_BYTES = 1024L * 1024
        const val CACHE_BYTES = 8 * PREFIX_BYTES
    }
}
