package com.pbm.player.playback

import android.content.Context
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.playback.browse.ArtworkProvider
import com.pbm.player.playback.browse.BrowseTree
import com.pbm.player.playback.browse.Browsing
import com.pbm.player.ui.settings.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Who may do what with the player, and what the session does for them: it plays lists and edits
 * the queue ([queue]) for the app, and lets cars and assistants look through the library
 * ([BrowseTree]) and play from it.
 */
@OptIn(UnstableApi::class)
internal class SessionCallback(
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
        val accepted = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        when {
            // Media3 trusts cars on its own only if they are allowed to read notifications.
            session.isCar(controller) -> accepted
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            // Any app can connect. What music someone has is none of its business.
            !controller.isTrusted -> accepted
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS)
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_PLAYER_COMMANDS.withoutQueue())
            session.isMediaNotificationController(controller) -> accepted.setAvailablePlayerCommands(PLATFORM_SESSION_PLAYER_COMMANDS)
            controller.uid == Process.myUid() -> accepted.setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .apply { QueueCommands.all.forEach(::add) }.build(),
            )
            else -> return super.onConnect(session, controller)
        }
        return accepted.build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> =
        if (queue.run(customCommand, args)) Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        else super.onCustomCommand(session, controller, customCommand, args)

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> {
        val picked = mediaItems.singleOrNull()?.takeIf { it.localConfiguration == null }
        if (picked != null) return scope.future { startPicked(picked, mediaSession.player) }
        val selected = mediaItems.getOrNull(startIndex)
        if (selected == null || mediaItems.any { it.localConfiguration == null }) {
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
        if (!selected.requestsQueueClear) {
            return Futures.immediateFuture(queue.startFrom(mediaItems, startIndex, startPositionMs, clearQueue = false))
        }
        val items = mediaItems.toMutableList().apply { set(startIndex, selected.withoutQueueClearRequest()) }
        return Futures.immediateFuture(queue.startFrom(items, startIndex, startPositionMs, clearQueue = true))
    }

    /** Starts an entry of the library, or something said to an assistant, like the app starts its lists. */
    private suspend fun startPicked(picked: MediaItem, player: Player): MediaItemsWithStartPosition {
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
        request.shuffle?.let { player.shuffleModeEnabled = it }
        val shuffles = request.shuffle == true
        return queue.startFrom(
            items,
            startIndex = if (shuffles) items.indices.random() else request.startIndex,
            startPositionMs = 0L,
            clearQueue = shuffles && SettingsPreferences(context).read().clearQueueOnShufflePlay,
        )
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
        scope.future(Dispatchers.Default) {
            browsing.tree().item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.Default) {
        browsing.tree().children(parentId)?.let { LibraryResult.ofItemList(it.page(page, pageSize), params) }
            ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.future {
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
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.Default) {
        LibraryResult.ofItemList(browsing.tree().search(query).page(page, pageSize), params)
    }

    private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> {
        val from = (page.toLong() * size).coerceIn(0L, this.size.toLong()).toInt()
        return subList(from, (from.toLong() + size).coerceAtMost(this.size.toLong()).toInt())
    }

    private fun MediaSession.isCar(controller: MediaSession.ControllerInfo) =
        isAutoCompanionController(controller) || isAutomotiveController(controller)

    private companion object {
        /**
         * What the media notification's controller may do. Media3 also applies these commands
         * to the platform session (lock screen, system media controls, Bluetooth), so leaving
         * out the queue keeps Media3 from copying it to the system.
         *
         * Media3 copies the queue every time the timeline changes, and the timeline changes the
         * first time each song is opened (the player learns its exact length). With thousands
         * of songs, the copy (thousands of queue items, sent to the system in many blocking IPC
         * calls) ran on the main thread right as a skip to a song not played before took
         * effect, and stuttered the artwork swipe. The notification, lock screen and headset
         * controls don't need the queue: titles, artwork, play/pause, skip and seek still work.
         */
        val PLATFORM_SESSION_PLAYER_COMMANDS: Player.Commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.withoutQueue()

        fun Player.Commands.withoutQueue(): Player.Commands = buildUpon().remove(Player.COMMAND_GET_TIMELINE).build()
    }
}
