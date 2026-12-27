package com.pbm.player.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Immutable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.Track
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.ui.library.LibraryViewModel
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.performPlayerGesture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What the song rows and selections of the library and its pages can do. One value that never
 * changes, so keep the same instance while it means the same: a new one recomposes the rows.
 */
@Immutable
class TrackActions(
    /** What swiping a row each way does; [onSwipe] does it. */
    val swipeLeft: PlayerGestureAction = PlayerGestureAction.QueueBack,
    val swipeRight: PlayerGestureAction = PlayerGestureAction.QueueFront,
    val onSwipe: (Track, PlayerGestureAction) -> Unit = { _, _ -> },
    val playSelected: (List<Track>) -> Unit = {},
    val queueSelected: (List<Track>) -> Unit = {},
    /** Hearts the songs, or takes their hearts off. */
    val setFavorite: (List<Track>, Boolean) -> Unit = { _, _ -> },
) {
    companion object {
        /** The usual swipes, with nothing behind them: for previews and tests of the screens. */
        val None = TrackActions()
    }
}

/** Shows [message] in place of the one on screen, so that quick actions don't line their messages up. */
internal suspend fun SnackbarHostState.showNow(
    message: String,
    actionLabel: String? = null,
    duration: SnackbarDuration = SnackbarDuration.Short,
): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, actionLabel, duration = duration)
}

/** What the app does with the songs picked in lists, pages and the queue, and the messages that confirm it. */
internal class SongActions(
    private val player: PlayerViewModel,
    private val library: LibraryViewModel,
    private val resources: Resources,
    private val haptic: HapticFeedback,
    private val messages: SnackbarHostState,
    private val scope: CoroutineScope,
    private val openPlayer: () -> Unit,
    private val openAlbum: (Album) -> Unit,
    private val openArtist: (Artist) -> Unit,
) {
    /** [TrackActions] for rows that swipe to [swipeLeft] and [swipeRight]. */
    fun trackActions(swipeLeft: PlayerGestureAction, swipeRight: PlayerGestureAction) =
        TrackActions(swipeLeft, swipeRight, ::swipe, ::playSelection, ::queueSelection, ::setFavorite)

    /** Runs [play] with [contextName] as the name of what is playing; null keeps the name. */
    fun playNamed(contextName: String?, play: () -> Unit) {
        contextName?.let(player::setPlaybackContextName)
        play()
    }

    /** Adds [tracks] to the queue and confirms it with [message]. */
    fun queue(tracks: List<Track>, @StringRes message: Int) {
        if (tracks.isNotEmpty()) {
            player.enqueueAll(tracks)
            confirmQueued(resources.getString(message))
        }
    }

    /**
     * Hearts songs, or takes their hearts off. Says how many it was, since an album or a selection
     * may hold songs that had theirs already, and offers to undo exactly that.
     */
    fun setFavorite(tracks: List<Track>, favorite: Boolean) {
        val favorites = library.state.value.favoriteSongs
        val changed = tracks.filter { (it.id in favorites) != favorite }
        if (changed.isEmpty()) return
        val removed = favorites.of(changed)
        library.setFavorite(changed, favorite)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val message = if (favorite) R.plurals.favorites_added else R.plurals.favorites_removed
            val result = messages.showNow(
                resources.getQuantityString(message, changed.size, changed.size),
                actionLabel = resources.getString(R.string.favorite_undo),
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (favorite) library.setFavorite(changed, false) else library.restoreFavorites(removed)
            }
        }
    }

    fun toggleFavorite(track: Track) = setFavorite(listOf(track), track.id !in library.state.value.favoriteSongs)

    private fun playSelection(tracks: List<Track>) =
        playNamed(resources.getString(R.string.library_selection_context)) { player.playAll(tracks) }

    private fun queueSelection(tracks: List<Track>) = queue(tracks, R.string.queue_selection_added)

    private fun swipe(track: Track, action: PlayerGestureAction) {
        when (action) {
            PlayerGestureAction.QueueBack -> enqueue(track, atFront = false, R.string.queue_added_end)
            PlayerGestureAction.QueueFront -> enqueue(track, atFront = true, R.string.queue_added_next)
            PlayerGestureAction.Favorite -> toggleFavorite(track)
            else -> performPlayerGesture(
                action, player,
                onOpenPlayer = openPlayer,
                // Song rows are never on Now Playing: there is no player to close.
                onClosePlayer = {},
                onShowAlbum = { library.state.value.library.albumOf(track)?.let(openAlbum) },
                onShowArtist = { library.state.value.library.artistNamed(track.artist)?.let(openArtist) },
            )
        }
    }

    private fun enqueue(track: Track, atFront: Boolean, @StringRes message: Int) {
        player.enqueue(track, atFront)
        confirmQueued(resources.getString(message).format(track.title))
    }

    private fun confirmQueued(message: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { messages.showNow(message) }
    }
}
