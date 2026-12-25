package com.pbm.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Why something couldn't be played. */
enum class PlaybackProblem {
    /** The file was moved, deleted, or can't be read. */
    Missing,

    /** The file was read, but its contents make no sense. */
    Damaged,

    /** The phone has no decoder for it. */
    Unsupported,

    /** Not the song's fault: the audio output didn't start, say. */
    Phone,
}

/** What went wrong since the user was last told. */
data class PlaybackFailure(
    /** The title of the song that failed last; null if it has none. */
    val title: String?,
    val problem: PlaybackProblem,
    /** How many songs failed. */
    val songs: Int = 1,
    /** Whether the player gave up, rather than going on with the next song. */
    val stopped: Boolean = false,
)

/**
 * Songs the player gave up on, for the app to say so. The player often runs without a screen, so
 * failures add up here until the user has [seen] them.
 */
class PlaybackFailures {
    private val _state = MutableStateFlow<PlaybackFailure?>(null)
    val state: StateFlow<PlaybackFailure?> = _state.asStateFlow()

    fun report(title: String?, problem: PlaybackProblem, stopped: Boolean) = _state.update { unseen ->
        PlaybackFailure(title, problem, songs = 1 + (unseen?.songs ?: 0), stopped)
    }

    /** The user was told about [failure]. Anything that happened since stays. */
    fun seen(failure: PlaybackFailure) {
        _state.compareAndSet(failure, null)
    }
}

/**
 * Skips a file that can't be played (corrupt, unsupported codec, deleted, access lost)
 * instead of stopping the whole queue — but only while the user wants playback, so a
 * restored, paused queue doesn't race through its songs on its own. Each is reported to
 * [failures], so that a song doesn't just vanish.
 *
 * Playback stops instead on a device error (such as the audio output failing to start),
 * which would fail for every song, and after [MAX_FAILED_IN_A_ROW] failed songs in a row:
 * with the memory card removed, a 3,000-song queue would otherwise race to its end.
 */
internal class SkipFailedTracks(private val player: Player, private val failures: PlaybackFailures) : Player.Listener {
    /** Songs that failed in a row while playing. */
    private var failedInARow = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) failedInARow = 0
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // A new queue starts a new count. Removing a passed request (failed too) doesn't.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) failedInARow = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!player.playWhenReady) return
        // Media3 reports an error only once its song is the current one, also when reading ahead.
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
        if (!error.isSourceError) return failures.report(title, PlaybackProblem.Phone, stopped = true)
        failedInARow++
        val givesUp = failedInARow >= minOf(player.mediaItemCount, MAX_FAILED_IN_A_ROW)
        failures.report(title, error.problem, stopped = givesUp)
        if (!givesUp && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    /**
     * The file is missing, unreadable or can't be decoded (IO, parsing and decoding errors).
     * Not the system reclaiming the decoder (4006), audio output (5xxx) or unexpected errors.
     */
    private val PlaybackException.isSourceError: Boolean
        get() = errorCode in
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

    private companion object {
        const val MAX_FAILED_IN_A_ROW = 10
    }
}

@get:OptIn(UnstableApi::class)
private val PlaybackException.problem: PlaybackProblem
    get() = when (errorCode) {
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> PlaybackProblem.Unsupported
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        -> PlaybackProblem.Damaged
        else -> PlaybackProblem.Missing
    }
