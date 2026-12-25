package com.pbm.player.playback.browse

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.pbm.player.playback.ManualQueue
import com.pbm.player.playback.toMediaItem
import com.pbm.player.ui.settings.SettingsPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets cars and assistants look through the library ([BrowseTree]) and play from it. Everything
 * else about the session is up to [queue].
 */
@OptIn(UnstableApi::class)
internal class LibraryCallback(
    private val context: Context,
    /** Of the main thread, where the session and its player live. */
    private val scope: CoroutineScope,
    private val browsing: Browsing,
    private val queue: ManualQueue,
    /** Hears the name of the list a car started, for the queue's header. */
    private val onPlayFrom: (name: String?) -> Unit,
) : MediaLibrarySession.Callback {

    /** Tells whoever looks at the library when it changes. */
    fun follow(session: MediaLibrarySession) = scope.launch {
        combine(browsing.library.state, browsing.favorites.state) { library, favorites -> library to favorites }.drop(1).collect {
            for (tab in BrowseTree.TABS) session.notifyChildrenChanged(tab, Int.MAX_VALUE, null)
        }
    }

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val result = queue.onConnect(session, controller)
        if (session.isCar(controller)) {
            // Media3 trusts cars on its own only if they are allowed to read notifications.
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .build()
        }
        if (controller.isTrusted) return result
        // Any app can connect. What music someone has is none of its business.
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> = queue.onCustomCommand(session, controller, customCommand, args)

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val picked = mediaItems.singleOrNull()?.takeIf { it.localConfiguration == null }
            ?: return queue.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        return answer {
            // An entry of the library, or something said to an assistant.
            val (request, items) = withContext(Dispatchers.Default) {
                val tree = browsing.tree()
                val search = picked.requestMetadata.searchQuery
                val request = if (search != null || picked.mediaId.isEmpty()) {
                    tree.playRequestFor(search, picked.requestMetadata.extras)
                } else {
                    tree.playRequest(picked.mediaId)
                }
                request ?: throw UnsupportedOperationException("Nothing to play for ${picked.mediaId.ifEmpty { "a search" }}")
                request to request.tracks.map { it.toMediaItem() }
            }
            onPlayFrom(request.name)
            queue.startFrom(items, request.startIndex, request.shuffle, SettingsPreferences(context).read().clearQueueOnShufflePlay)
        }
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (browser.packageName != context.packageName) ArtworkProvider.allow(context, browser.packageName)
        // At once: for Android's own browsers, which cars use, Media3 blocks the main thread until
        // the answer is there, so it must not wait for the library or for that thread.
        return Futures.immediateFuture(LibraryResult.ofItem(BrowseTree.root(context), params))
    }

    override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String) =
        answer { itemResult(mediaId, null) }

    private suspend fun itemResult(id: String, params: LibraryParams?): LibraryResult<MediaItem> = withContext(Dispatchers.Default) {
        browsing.tree().item(id)?.let { LibraryResult.ofItem(it, params) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
        withContext(Dispatchers.Default) {
            browsing.tree().children(parentId)?.let { LibraryResult.ofItemList(it.page(page, pageSize), params) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = answer {
        val count = withContext(Dispatchers.Default) { browsing.tree().search(query).size }
        session.notifySearchResultChanged(browser, query, count, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
        withContext(Dispatchers.Default) { LibraryResult.ofItemList(browsing.tree().search(query).page(page, pageSize), params) }
    }

    private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> {
        val from = (page.toLong() * size).coerceIn(0L, this.size.toLong()).toInt()
        return subList(from, (from.toLong() + size).coerceAtMost(this.size.toLong()).toInt())
    }

    private fun <T> answer(block: suspend () -> T): ListenableFuture<T> {
        val answer = SettableFuture.create<T>()
        scope.launch {
            try {
                answer.set(block())
            } catch (e: CancellationException) {
                answer.cancel(false)
                throw e
            } catch (e: Exception) {
                answer.setException(e)
            }
        }
        return answer
    }

    private fun MediaSession.isCar(controller: MediaSession.ControllerInfo) =
        isAutoCompanionController(controller) || isAutomotiveController(controller)
}
