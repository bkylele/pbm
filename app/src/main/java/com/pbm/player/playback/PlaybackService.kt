package com.pbm.player.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.pbm.player.MainActivity
import com.pbm.player.PbmApplication
import com.pbm.player.playback.browse.LibraryCallback
import com.pbm.player.playback.sound.CrossfadeLoadControl
import com.pbm.player.playback.sound.CrossfadePlanner
import com.pbm.player.playback.sound.SoundControls
import com.pbm.player.playback.sound.SoundRenderersFactory
import com.pbm.player.playback.sound.announceAudioSession
import com.pbm.player.ui.settings.SettingsPreferences
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

/**
 * Owns the actual player. Running it in a [MediaLibraryService] gives background playback, the
 * media notification, lock-screen controls and headset/Bluetooth buttons for free, and lets cars
 * browse the library ([LibraryCallback]).
 *
 * What the service adds to ExoPlayer lives in classes of its own, put together in [onCreate]:
 * - shuffling starts from the chosen song ([CurrentFirstShuffleOrder]),
 * - songs added to the queue play before the rest of the list ([ManualQueue]),
 * - files that fail to play are skipped instead of stopping the queue ([SkipFailedTracks]),
 * - the queue is saved, and restored, paused, the next time the service starts ([QueueKeeper]),
 * - songs can be made equally loud, equalized and faded into each other ([SoundControls]),
 * - a seek doesn't look like a pause to other apps ([SteadyPlayer]).
 *
 * The UI talks to this service through a Media3 `MediaController` (see [PlayerViewModel]); what a
 * controller has no words for is shared through [PbmApplication].
 *
 * Extension points: a [Player.Listener] of its own for new behavior, `setMediaNotificationProvider`
 * for the notification, and [QueueCommands] for commands of the UI.
 */
class PlaybackService : MediaLibraryService() {

    private val app get() = application as PbmApplication
    private val scope = MainScope()
    private var mediaSession: MediaLibrarySession? = null
    private var soundSettings: AutoCloseable? = null
    private var queueKeeper: QueueKeeper? = null
    @VisibleForTesting internal var manualQueue: ManualQueue? = null
        private set
    @VisibleForTesting internal lateinit var sound: SoundControls
        private set

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val preferences = SettingsPreferences(this)
        val sound = SoundControls(preferences.read().sound).also { sound = it }
        val player = ExoPlayer.Builder(this, SoundRenderersFactory(this, sound))
            .setLoadControl(CrossfadeLoadControl(sound))
            .setMediaSourceFactory(DefaultMediaSourceFactory(app.playbackCache.playbackDataSource))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()
        player.audioSessionId = app.audioSessionId
        announceAudioSession(player.audioSessionId, isOpen = true)
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(NEXT_AUDIO_PRELOAD_US)

        player.setShuffleOrder(CurrentFirstShuffleOrder())
        player.addListener(ShuffleFromCurrent(player))
        val manualQueue = ManualQueue(player, app.playbackHistory).also { this.manualQueue = it }
        player.addListener(manualQueue)
        player.addListener(SkipFailedTracks(player, app.playbackFailures))
        val queueKeeper = QueueKeeper(player, QueueStore(this), app.playbackHistory, app.playbackContextName, scope, app.playbackFiles)
            .also { this.queueKeeper = it }
        player.addListener(queueKeeper)
        player.addListener(app.playbackCache.preloadUpcoming(scope))
        app.tagLyrics.follow(player)
        app.widgets.follow(player)
        val crossfadePlanner = CrossfadePlanner(player, sound)
        player.addListener(crossfadePlanner)
        soundSettings = preferences.follow {
            sound.settings = it.sound
            crossfadePlanner.update()
        }

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val callback = LibraryCallback(this, scope, app.browsing, manualQueue, onPlayFrom = { app.playbackContextName.value = it })
        mediaSession = MediaLibrarySession.Builder(this, SteadyPlayer(player), callback)
            .setSessionActivity(openApp)
            .build()
            .also(callback::follow)

        queueKeeper.restore()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    /**
     * Called when the user swipes the app away from recent apps. Media3's default keeps the
     * service alive while playback is ongoing, so by default we stop it (which also pauses the
     * player and runs [onDestroy] to save the position). The "keep playing" setting restores
     * the default behavior.
     */
    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (SettingsPreferences(this).read().keepPlayingWhenClosed) {
            super.onTaskRemoved(rootIntent)
        } else {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        soundSettings?.close()
        app.widgets.playerStopped()
        announceAudioSession(app.audioSessionId, isOpen = false)
        queueKeeper?.close()
        mediaSession?.run {
            manualQueue?.let(player::removeListener)
            player.release()
            release()
        }
        mediaSession = null
        manualQueue = null
        queueKeeper = null
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val NEXT_AUDIO_PRELOAD_US = 3_000_000L

        /** For headsets and other controllers that ask to rewind, as far as the app's own gestures seek. */
        const val SEEK_STEP_MS = 10_000L
    }
}
