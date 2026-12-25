package com.pbm.player.playback

import androidx.media3.common.C
import com.pbm.player.data.Album
import com.pbm.player.data.Track
import com.pbm.player.data.ArtworkSource

/**
 * Snapshot of the player, rendered by every player-related UI component (mini player,
 * now playing screen, highlighted row in the library, ...).
 *
 * Extension point: expose more player state here (queue, playback speed, ...) as features
 * need it; the UI reads it without knowing about Media3.
 */
data class PlayerUiState(
    /** Media id of the current item, equal to [Track.id]; null when nothing is loaded. */
    val currentTrackId: String? = null,
    /** Unique occurrence ID, including repeated copies of the same media item. */
    val currentEntryId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** Whether the current song is hearted. */
    val isFavorite: Boolean = false,
    /** Artwork resolved from the current media item, matching [currentTrackId] exactly. */
    val currentArtwork: ArtworkSource? = null,
    /** True when the play/pause button should show "pause" (playing or about to play). */
    val isPlaying: Boolean = false,
    /**
     * Position at the last refresh (a seek, play/pause, song change, ...). It doesn't follow
     * playback: [PlayerViewModel.position] does, so the screens that take this whole state don't
     * recompose twice a second while playing.
     */
    val positionMs: Long = 0L,
    /** Duration of the current item in milliseconds, or 0 when unknown. */
    val durationMs: Long = 0L,
    /** A previous command above this position restarts the current track. */
    val maxSeekToPreviousPositionMs: Long = C.DEFAULT_MAX_SEEK_TO_PREVIOUS_POSITION_MS,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
    /**
     * Which way the last change of [currentTrackId] went, so the UI can slide the old song out
     * and the new one in from the matching side. Stays as it was while the song doesn't change.
     */
    val skipDirection: SkipDirection = SkipDirection.Forward,
    /** Manually queued songs, followed in playback by the remaining album or library selection. */
    val queued: List<QueueEntry> = emptyList(),
    val upcomingContext: List<QueueEntry> = emptyList(),
    /** The item the controller will skip to, before splitting the queue into sections. */
    val next: QueueEntry? = null,
    /** The immediately previous item in the controller's playback order, when available. */
    val previous: QueueEntry? = null,
    /** Name of the source whose remaining tracks follow manually queued songs. */
    val upcomingContextName: String? = null,
    /** Artwork for the next distinct queue occurrences that a manual skip can reach. */
    val upcomingArtwork: List<ArtworkSource> = emptyList(),
    /** Songs already visited in playback, oldest first. */
    val playbackHistory: List<QueueEntry> = emptyList(),
) {
    val hasTrack: Boolean get() = currentTrackId != null
    val hasPlayback: Boolean get() = hasTrack || queued.isNotEmpty() || upcomingContext.isNotEmpty()
}

data class QueueEntry(
    val entryId: String,
    val trackId: String,
    val title: String,
    val artist: String?,
    /** Artwork source for the queue row and the next-track preview. */
    val artwork: ArtworkSource? = null,
    /** The player occurrence that produced a historical visit. */
    val originalEntryId: String? = null,
)

enum class RepeatMode { Off, All, One }

enum class QueueSection { Played, UpNext, Playlist }

/** Direction of a song change in play order (honouring shuffle and repeat-all wrap-around). */
enum class SkipDirection { Forward, Backward }

/**
 * Every command the UI can send to the player. Screens receive this interface instead of a
 * concrete player, so they stay previewable and testable.
 *
 * Extension point: add new commands (play next, add to queue, set speed, ...) here and
 * implement them in [PlayerViewModel].
 */
interface PlayerActions {
    /** Updates the displayed name of the selected playback source. */
    fun setPlaybackContextName(name: String) {}
    /** Selects [tracks] as the playback context and starts playing at [startIndex]. */
    fun playTracks(tracks: List<Track>, startIndex: Int)

    /** Starts [tracks] in shuffle, discarding pending requests and history when [clearQueue] is true. */
    fun shufflePlay(tracks: List<Track>, clearQueue: Boolean = true)

    /** Selects [tracks] as the playback context, turns shuffle off and plays them in order. */
    fun playAll(tracks: List<Track>)

    /**
     * Plays [albums] in a random order, each album's songs in album order, so the player's own
     * shuffle (which mixes songs) is turned off. Discards pending requests and history when
     * [clearQueue] is true, like [shufflePlay].
     */
    fun shuffleAlbums(albums: List<Album>, clearQueue: Boolean = true) {}

    fun enqueue(track: Track, atFront: Boolean) {}
    /** Adds a group of tracks as one ordered block at the end of the manual queue. */
    fun enqueueAll(tracks: List<Track>) {
        tracks.forEach { enqueue(it, atFront = false) }
    }
    fun moveQueued(entryId: String, toEntryId: String) {}
    fun moveContext(entryId: String, toEntryId: String) {}
    fun moveHistory(entryId: String, toEntryId: String) {}
    /** Places this occurrence relative to a row, or at the edge of another section. */
    fun moveQueueEntry(entryId: String, section: QueueSection, anchorId: String?, after: Boolean) {}
    /** Moves an editable row to the front or back of Up next. Copies the current row. */
    fun queueEntry(entryId: String, atFront: Boolean) {}
    fun skipToQueueEntry(entryId: String) {}
    /** Removes any selected history or upcoming occurrences that are still editable. */
    fun removeQueueEntries(entryIds: Set<String>) {}
    /** Moves selected occurrences to the end of the manual requests in their displayed order. */
    fun moveQueueEntriesToEnd(entryIds: Set<String>) {}
    fun clearQueue() {}
    /** Stops playback and clears the current song, its playback context, and all requests. */
    fun dismissPlayback() {}

    fun togglePlayPause()
    fun skipToNext()

    /** Restarts the current track, or goes to the previous one when near its start. */
    fun skipToPrevious()
    fun seekTo(positionMs: Long)

    /** Seeks by an offset from the current position, bounded to the current track. */
    fun seekBy(positionOffsetMs: Long) {}
    fun toggleShuffle()

    /** Hearts the current song, or takes its heart off. */
    fun toggleFavorite() {}

    /** Cycles Off -> All -> One -> Off. */
    fun cycleRepeatMode()
}

/** Does nothing. For previews and tests. */
object NoOpPlayerActions : PlayerActions {
    override fun playTracks(tracks: List<Track>, startIndex: Int) = Unit
    override fun shufflePlay(tracks: List<Track>, clearQueue: Boolean) = Unit
    override fun playAll(tracks: List<Track>) = Unit
    override fun togglePlayPause() = Unit
    override fun skipToNext() = Unit
    override fun skipToPrevious() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun toggleShuffle() = Unit
    override fun cycleRepeatMode() = Unit
}
