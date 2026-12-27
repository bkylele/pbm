package com.pbm.player.playback

import androidx.media3.common.C
import com.pbm.player.data.Album
import com.pbm.player.data.Track
import com.pbm.player.data.ArtworkSource

/**
 * Snapshot of the player, rendered by every player-related UI component (mini player,
 * now playing screen, highlighted row in the library, ...).
 *
 * Extension point: expose more player state here (playback speed, ...) as features need it; the
 * UI reads it without knowing about Media3.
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
    /** Where Previous goes: the song heard last or, before any was, the one before this in the list. */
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
 * Extension point: add new commands (set speed, ...) here and implement them in
 * [PlayerViewModel]; what a `MediaController` has no words for goes through [QueueCommands].
 */
interface PlayerActions {
    /**
     * Selects [tracks] as the playback context and starts playing at [startIndex]. The queue shows
     * [contextName] as the place they are from, here and in the commands below.
     */
    fun playTracks(tracks: List<Track>, startIndex: Int, contextName: String? = null)

    /** Starts [tracks] in shuffle, discarding pending requests and history when [clearQueue] is true. */
    fun shufflePlay(tracks: List<Track>, clearQueue: Boolean = true, contextName: String? = null)

    /** Selects [tracks] as the playback context, turns shuffle off and plays them in order. */
    fun playAll(tracks: List<Track>, contextName: String? = null)

    /**
     * Plays [albums] in a random order, each album's songs in album order, so the player's own
     * shuffle (which mixes songs) is turned off. Discards pending requests and history when
     * [clearQueue] is true, like [shufflePlay].
     */
    fun shuffleAlbums(albums: List<Album>, clearQueue: Boolean = true, contextName: String? = null) {}

    /** Adds [tracks] to Up next as one ordered block, at its end or right after the current song. */
    fun enqueue(tracks: List<Track>, atFront: Boolean = false) {}
    /** Gives a row the place of another row of its [section]. */
    fun moveWithinSection(section: QueueSection, entryId: String, toEntryId: String) {}
    /** Places a row in another [section], before or [after] the row [anchorId], or at its edge. */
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

    /** Restarts the current track or, near its start, goes back to the song heard last ([PlayerUiState.previous]). */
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
    override fun playTracks(tracks: List<Track>, startIndex: Int, contextName: String?) = Unit
    override fun shufflePlay(tracks: List<Track>, clearQueue: Boolean, contextName: String?) = Unit
    override fun playAll(tracks: List<Track>, contextName: String?) = Unit
    override fun togglePlayPause() = Unit
    override fun skipToNext() = Unit
    override fun skipToPrevious() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun toggleShuffle() = Unit
    override fun cycleRepeatMode() = Unit
}
