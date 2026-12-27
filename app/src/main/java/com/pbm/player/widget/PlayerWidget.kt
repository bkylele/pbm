package com.pbm.player.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.PbmApplication
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.playOrPause
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The home-screen widget: what Android and its buttons tell it. [PlayerWidgets] draws it.
 *
 * A playback button works like the ones on the lock screen, also when PBM isn't running: it connects
 * to [PlaybackService], which then starts and puts the last queue back.
 */
class PlayerWidget : AppWidgetProvider() {
    internal enum class Button(val action: String) {
        PlayPause("com.pbm.player.widget.PLAY_PAUSE"),
        Previous("com.pbm.player.widget.PREVIOUS"),
        Next("com.pbm.player.widget.NEXT"),
        Shuffle("com.pbm.player.widget.SHUFFLE"),
        Favorite("com.pbm.player.widget.FAVORITE"),
    }

    override fun onReceive(context: Context, intent: Intent) {
        val button = Button.entries.find { it.action == intent.action } ?: return super.onReceive(context, intent)
        inBackground { if (button == Button.Favorite) toggleFavorite(context.applicationContext) else press(context.applicationContext, button) }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        inBackground { (context.applicationContext as PbmApplication).widgets.refresh().join() }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))

    /** Android may end the app as soon as a broadcast is handled, so it is told when that is. */
    private fun inBackground(work: suspend () -> Unit) {
        val broadcast: PendingResult? = goAsync()
        MainScope().launch {
            try {
                withTimeoutOrNull(BROADCAST_MS) { work() }
            } finally {
                broadcast?.finish()
            }
        }
    }

    /** Needs no player, so none is started. Returns once the change is on disk and on the widgets. */
    private suspend fun toggleFavorite(context: Context) {
        val app = context as PbmApplication
        val track = app.widgets.shownTrack() ?: return
        app.favorites.toggle(track)
        app.favorites.current()
        app.widgets.redraw()
    }

    private suspend fun press(context: Context, button: Button) {
        val connection = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        try {
            val player = connection.await()
            // If the service has just started, it is still reading the last queue.
            player.waitUntil { mediaItemCount > 0 }
            when (button) {
                Button.PlayPause -> player.playOrPause()
                Button.Previous -> player.seekToPrevious()
                Button.Next -> player.seekToNext()
                Button.Shuffle -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                Button.Favorite -> Unit // See toggleFavorite.
            }
            if (player.playWhenReady) {
                // Without this connection the service goes on only once it shows its notification,
                // which it does when the music starts.
                player.waitUntil { isPlaying }
                delay(NOTIFICATION_MS)
            }
        } catch (e: ExecutionException) {
            Log.w(TAG, "The player can't be reached", e)
        } finally {
            MediaController.releaseFuture(connection)
        }
    }

    private suspend fun <T> ListenableFuture<T>.await(): T {
        suspendCancellableCoroutine { waiting -> addListener({ waiting.resume(Unit) }, Runnable::run) }
        return get()
    }

    private suspend fun Player.waitUntil(condition: Player.() -> Boolean) {
        if (condition()) return
        var listener: Player.Listener? = null
        try {
            suspendCancellableCoroutine { waiting ->
                listener = object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        if (waiting.isActive && condition()) waiting.resume(Unit)
                    }
                }.also(::addListener)
            }
        } finally {
            listener?.let(::removeListener)
        }
    }

    private companion object {
        const val TAG = "PlayerWidget"

        /** Android allows 10 seconds. */
        const val BROADCAST_MS = 9_000L
        const val NOTIFICATION_MS = 1_000L
    }
}
