package com.pbm.player.playback

import android.app.Application
import android.content.ComponentName
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.pbm.player.data.Track
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/**
 * Bridge between the UI and [PlaybackService]: connects a Media3 [MediaController], mirrors the
 * player into [state] and implements every [PlayerActions] command.
 *
 * Commands issued before the controller has connected (for example a tap right after launch)
 * are queued and run once it connects, so no tap is lost.
 *
 * Extension point: new player features add a field to [PlayerUiState], fill it in [refresh],
 * and add a command to [PlayerActions] implemented here.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application), PlayerActions {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** Mirrors [PlayerUiState.isPlaying]; separate so the position ticker doesn't subscribe to [state]. */
    private val isPlaying = MutableStateFlow(false)

    private var controller: MediaController? = null
    private val pendingCommands = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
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
            pendingCommands.forEach { it(connected) }
            pendingCommands.clear()
            refresh()
        }
        viewModelScope.launch { tickPosition() }
    }

    // region PlayerActions

    override fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val items = tracks.map { it.toMediaItem() }
        val start = startIndex.coerceIn(tracks.indices)
        withController {
            it.setMediaItems(items, start, 0L)
            it.prepare()
            it.play()
        }
    }

    override fun shufflePlay(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { it.shuffleModeEnabled = true }
        // The service's shuffle order puts the start item first, so every track plays once.
        playTracks(tracks, Random.nextInt(tracks.size))
    }

    override fun playAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { it.shuffleModeEnabled = false }
        playTracks(tracks, 0)
    }

    override fun togglePlayPause() = withController { player ->
        if (player.playbackState == Player.STATE_ENDED) {
            // The queue finished: start it over from the top (like Spotify / YouTube Music)
            // instead of replaying only the last song.
            val first = player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled)
            if (first != C.INDEX_UNSET) player.seekTo(first, 0L)
            player.play()
        } else {
            Util.handlePlayPauseButtonAction(player)
        }
    }

    override fun skipToNext() = withController { it.seekToNext() }

    override fun skipToPrevious() = withController { it.seekToPrevious() }

    override fun seekTo(positionMs: Long) {
        withController { it.seekTo(positionMs) }
        _state.update { it.copy(positionMs = positionMs) }
    }

    override fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    override fun cycleRepeatMode() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // endregion

    /** Runs [command] now if connected, otherwise as soon as the controller connects. */
    private fun withController(command: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) command(connected) else pendingCommands += command
    }

    /** Copies the controller's current state into [state]. */
    private fun refresh() {
        val player = controller ?: return
        val metadata = player.mediaMetadata
        isPlaying.value = player.isPlaying
        _state.value = PlayerUiState(
            currentTrackId = player.currentMediaItem?.mediaId,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            artworkData = metadata.artworkData,
            artworkUri = metadata.artworkUri,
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

    /**
     * The controller doesn't push position changes, so poll it — but only while something is
     * playing and the UI is collecting [state] (it stops collecting when the app is in the
     * background).
     */
    private suspend fun tickPosition() {
        combine(isPlaying, _state.subscriptionCount) { playing, subscribers -> playing && subscribers > 0 }
            .distinctUntilChanged()
            .collectLatest { active ->
                while (active) {
                    delay(PROGRESS_INTERVAL_MS)
                    controller?.let { player -> _state.update { it.copy(positionMs = player.currentPosition) } }
                }
            }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller = null
        pendingCommands.clear()
        // Releases the controller, or cancels the connection if it is still pending.
        MediaController.releaseFuture(controllerFuture)
    }

    companion object {
        /** Creates the view model from the [Application] in its creation extras. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { PlayerViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }

        private const val TAG = "PlayerViewModel"
        private const val PROGRESS_INTERVAL_MS = 500L
    }
}
