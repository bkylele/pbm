package com.pbm.player.playback

import android.app.Application
import android.content.ComponentName
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.pbm.player.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Bridge between the UI and [PlaybackService]: connects a Media3 [MediaController], mirrors the
 * player into [state] and implements every [PlayerActions] command.
 *
 * Extension point: new player features add a field to [PlayerUiState], fill it in [refresh],
 * and add a command to [PlayerActions] implemented here.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerActions {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var progressJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) updateProgressTicker()
        }
    }

    private val controllerFuture = MediaController.Builder(
        application,
        SessionToken(application, ComponentName(application, PlaybackService::class.java)),
    ).buildAsync()

    init {
        viewModelScope.launch {
            val connected = try {
                controllerFuture.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not connect to the playback service", e)
                return@launch
            }
            controller = connected
            connected.addListener(listener)
            refresh()
            updateProgressTicker()
        }
    }

    // region PlayerActions

    override fun playTracks(tracks: List<Track>, startIndex: Int) {
        val player = controller ?: return
        if (tracks.isEmpty()) return
        player.setMediaItems(tracks.map { it.toMediaItem() }, startIndex.coerceIn(tracks.indices), 0L)
        player.prepare()
        player.play()
    }

    override fun shufflePlay(tracks: List<Track>) {
        val player = controller ?: return
        if (tracks.isEmpty()) return
        player.shuffleModeEnabled = true
        // The service's shuffle order puts the start item first, so every track plays once.
        playTracks(tracks, Random.nextInt(tracks.size))
    }

    override fun togglePlayPause() {
        Util.handlePlayPauseButtonAction(controller)
    }

    override fun skipToNext() {
        controller?.seekToNext()
    }

    override fun skipToPrevious() {
        controller?.seekToPrevious()
    }

    override fun seekTo(positionMs: Long) {
        val player = controller ?: return
        player.seekTo(positionMs)
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    override fun cycleRepeatMode() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    // endregion

    /** Copies the controller's current state into [state]. */
    private fun refresh() {
        val player = controller ?: return
        val metadata = player.mediaMetadata
        _state.value = PlayerUiState(
            currentTrackId = player.currentMediaItem?.mediaId,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            artworkData = metadata.artworkData,
            isPlaying = !Util.shouldShowPlayButton(player),
            positionMs = player.currentPosition,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.All
                Player.REPEAT_MODE_ONE -> RepeatMode.One
                else -> RepeatMode.Off
            },
        )
    }

    /** The controller doesn't push position changes, so poll while playing. */
    private fun updateProgressTicker() {
        progressJob?.cancel()
        if (controller?.isPlaying != true) return
        progressJob = viewModelScope.launch {
            while (isActive) {
                controller?.let { _state.value = _state.value.copy(positionMs = it.currentPosition) }
                delay(PROGRESS_INTERVAL_MS)
            }
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller = null
        // Releases the controller, or cancels the connection if it is still pending.
        MediaController.releaseFuture(controllerFuture)
    }

    private companion object {
        const val TAG = "PlayerViewModel"
        const val PROGRESS_INTERVAL_MS = 500L
    }
}

/** Builds the Media3 item for a [Track]; the media id round-trips back as [PlayerUiState.currentTrackId]. */
fun Track.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setDurationMs(durationMs.takeIf { it > 0 })
                .build(),
        )
        .build()
