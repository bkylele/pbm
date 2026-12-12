package com.pbm.player.playback

import com.pbm.player.data.Track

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
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** Encoded embedded artwork (JPEG/PNG bytes) of the current item, if any. */
    val artworkData: ByteArray? = null,
    /** Image file of the current item, used when there is no embedded [artworkData]. */
    val artworkUri: android.net.Uri? = null,
    /** True when the play/pause button should show "pause" (playing or about to play). */
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    /** Duration of the current item in milliseconds, or 0 when unknown. */
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
) {
    val hasTrack: Boolean get() = currentTrackId != null
}

enum class RepeatMode { Off, All, One }

/**
 * Every command the UI can send to the player. Screens receive this interface instead of a
 * concrete player, so they stay previewable and testable.
 *
 * Extension point: add new commands (play next, add to queue, set speed, ...) here and
 * implement them in [PlayerViewModel].
 */
interface PlayerActions {
    /** Replaces the queue with [tracks] and starts playing at [startIndex]. */
    fun playTracks(tracks: List<Track>, startIndex: Int)

    /** Replaces the queue with [tracks], enables shuffle and starts playing a random track. */
    fun shufflePlay(tracks: List<Track>)

    /** Replaces the queue with [tracks], turns shuffle off and plays them in order. */
    fun playAll(tracks: List<Track>)

    fun togglePlayPause()
    fun skipToNext()

    /** Restarts the current track, or goes to the previous one when near its start. */
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
    fun toggleShuffle()

    /** Cycles Off -> All -> One -> Off. */
    fun cycleRepeatMode()
}

/** Does nothing. For previews and tests. */
object NoOpPlayerActions : PlayerActions {
    override fun playTracks(tracks: List<Track>, startIndex: Int) = Unit
    override fun shufflePlay(tracks: List<Track>) = Unit
    override fun playAll(tracks: List<Track>) = Unit
    override fun togglePlayPause() = Unit
    override fun skipToNext() = Unit
    override fun skipToPrevious() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun toggleShuffle() = Unit
    override fun cycleRepeatMode() = Unit
}
