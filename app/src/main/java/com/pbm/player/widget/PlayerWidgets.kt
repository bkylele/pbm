package com.pbm.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.pbm.player.MainActivity
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.Track
import com.pbm.player.playback.QueueStore
import com.pbm.player.playback.toTrack
import com.pbm.player.ui.components.loadCover
import com.pbm.player.ui.components.withRoundCorners
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Draws the home-screen widgets: the player's current song or, while the player isn't running,
 * the one it will continue with. Used on the main thread.
 */
internal class PlayerWidgets(private val context: Context) {
    data class NowPlaying(val track: Track?, val isPlaying: Boolean, val shuffle: Boolean = false, val isFavorite: Boolean = false)

    /** One at a time, so that an older state can't overwrite a newer one. Outlives the player. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private var update: Job? = null

    /** What the player says, null until it has run. Its heart is only filled in when drawn. */
    private var live: NowPlaying? = null

    /** What the widgets were last drawn with, null while there are none. Only used on [scope]. */
    private var drawn: NowPlaying? = null
    private var cover: Pair<Track, Bitmap?>? = null

    /** Keeps the widgets up to date with the player. */
    @OptIn(UnstableApi::class)
    fun follow(player: Player) = player.addListener(object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val track = player.currentMediaItem?.toTrack()
            val now = NowPlaying(track, isPlaying = !Util.shouldShowPlayButton(player), shuffle = player.shuffleModeEnabled)
            // A player that has just started is empty until it has read the last queue.
            if (now != live && (live != null || now.track != null)) show(now)
        }
    })

    /** Draws again when the shown song gets or loses its heart, also without a player. Other songs' hearts don't show. */
    fun followFavorites(favorites: StateFlow<FavoriteSongs?>) {
        scope.launch {
            favorites.collect { songs ->
                val shown = drawn ?: return@collect
                val track = shown.track ?: return@collect
                if (songs != null && (track.id in songs) != shown.isFavorite) withContext(Dispatchers.Main) { refresh() }
            }
        }
    }

    /** The song the widgets show: the player's or, while it hasn't run, the saved queue's. */
    suspend fun shownTrack(): Track? {
        live?.let { return it.track }
        return withContext(Dispatchers.IO) { savedTrack() }
    }

    private fun savedTrack(): Track? = QueueStore(context).load()?.run { tracks.getOrNull(index) }

    /** Draws all widgets again and waits for it, also if something else asks for a newer drawing meanwhile. */
    suspend fun redraw() {
        var job = refresh()
        while (true) {
            job.join()
            job = update?.takeIf { it !== job } ?: return
        }
    }

    /** The player ends; the song stays. */
    fun playerStopped() {
        live?.takeIf { it.isPlaying }?.let { show(it.copy(isPlaying = false)) }
    }

    private fun show(state: NowPlaying) {
        live = state
        refresh()
    }

    /** Draws all widgets again. */
    fun refresh(): Job {
        update?.cancel()
        val known = live
        return scope.launch {
            // Null on devices without widgets.
            val manager: AppWidgetManager = AppWidgetManager.getInstance(context) ?: return@launch
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return@launch
            val unhearted = known ?: NowPlaying(savedTrack(), isPlaying = false, shuffle = QueueStore(context).loadModes().shuffle)
            val favorites = (context.applicationContext as PbmApplication).favorites
            if (favorites.state.value == null) favorites.current()
            // Nothing suspends from reading the heart to noting it in [drawn], so [followFavorites] can't miss a change.
            val state = unhearted.copy(isFavorite = unhearted.track?.let { favorites.state.value?.contains(it.id) } == true)
            drawn = state
            val picture = state.track?.let { track ->
                cover?.takeIf { it.first == track }?.second
                    ?: withTimeoutOrNull(COVER_MS) { track.loadCover(context, COVER_PX)?.withRoundCorners() }.also { cover = track to it }
            }
            for (id in ids) manager.updateAppWidget(id, views(manager.getAppWidgetOptions(id), state, picture))
        }.also { update = it }
    }

    /** The widget in every shape it can take, or in the best one where Android can't choose. */
    private fun views(options: Bundle, state: NowPlaying, cover: Bitmap?): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(Shape.entries.associate { SizeF(it.width, it.height) to views(it, state, cover) })
        }
        fun size(key: String, unknown: Int) = options.getInt(key).takeIf { it > 0 } ?: unknown
        val upright = Shape.of(size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250), size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 40))
        val lying = Shape.of(size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250), size(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40))
        return if (upright == lying) views(upright, state, cover) else RemoteViews(views(lying, state, cover), views(upright, state, cover))
    }

    /**
     * The layouts, each with the smallest size (in dp) it is made for. Some are listed twice, so that they win at that size too.
     * [extras] is whether shuffle and the heart fit too, with every button at least 40 dp wide.
     */
    enum class Shape(@param:LayoutRes val layout: Int, val width: Float, val height: Float, val extras: Boolean = false) {
        Compact(R.layout.widget_compact, 110f, 40f),
        Short(R.layout.widget_short, 170f, 40f),
        Row(R.layout.widget_row, 270f, 40f),
        Square(R.layout.widget_square, 140f, 120f),
        WideSquare(R.layout.widget_square, 250f, 120f),
        Big(R.layout.widget_big, 300f, 130f),
        /** Four buttons in a row need 172 dp beside a cover that, in a higher widget, is up to 128 dp wide, and 38 dp of space. */
        WideBig(R.layout.widget_big, 340f, 130f, extras = true),
        Tall(R.layout.widget_tall, 180f, 220f),
        /** Five in a row need 216 dp, and 32 dp of space. */
        BroadTall(R.layout.widget_tall, 250f, 220f, extras = true),
        WideTall(R.layout.widget_tall, 300f, 230f, extras = true),
        /** Or [WideBig] would win over the big cover in a widget that is both very wide and high. */
        WidestTall(R.layout.widget_tall, 380f, 230f, extras = true);

        companion object {
            /** Chooses like Android does since version 12: the closest one that fits. */
            fun of(width: Int, height: Int): Shape = entries.filter { it.width <= width + 1 && it.height <= height + 1 }
                .minByOrNull { (width - it.width) * (width - it.width) + (height - it.height) * (height - it.height) } ?: Compact
        }
    }

    fun views(shape: Shape, state: NowPlaying, cover: Bitmap?) = RemoteViews(context.packageName, shape.layout).apply {
        val track = state.track
        setTextViewText(R.id.widget_title, track?.title ?: context.getString(R.string.widget_empty_title))
        setTextViewText(R.id.widget_artist, if (track == null) context.getString(R.string.widget_empty_text) else track.artist ?: context.getString(R.string.player_unknown_artist))
        if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.drawable.widget_no_cover)
        // Where there is no text, the cover says what plays.
        if (shape == Shape.Compact || shape == Shape.Short) setContentDescription(R.id.widget_cover, track?.title ?: context.getString(R.string.widget_empty_text))
        setImageViewResource(R.id.widget_play, if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
        setContentDescription(R.id.widget_play, context.getString(if (state.isPlaying) R.string.player_pause else R.string.player_play))
        setViewVisibility(R.id.widget_buttons, if (track == null) View.GONE else View.VISIBLE)
        // Buttons that the layout lacks are ignored.
        setOnClickPendingIntent(R.id.widget_play, press(PlayerWidget.Button.PlayPause))
        setOnClickPendingIntent(R.id.widget_previous, press(PlayerWidget.Button.Previous))
        setOnClickPendingIntent(R.id.widget_next, press(PlayerWidget.Button.Next))
        val extras = if (shape.extras && track != null) View.VISIBLE else View.GONE
        setViewVisibility(R.id.widget_shuffle, extras)
        setViewVisibility(R.id.widget_favorite, extras)
        // Like the app's buttons: shuffle says how it is, the heart what a tap does.
        setImageViewResource(R.id.widget_shuffle, if (state.shuffle) R.drawable.ic_widget_shuffle_on else R.drawable.ic_widget_shuffle)
        setContentDescription(R.id.widget_shuffle, context.getString(if (state.shuffle) R.string.player_shuffle_enabled else R.string.player_shuffle_disabled))
        setImageViewResource(R.id.widget_favorite, if (state.isFavorite) R.drawable.ic_widget_favorite else R.drawable.ic_widget_favorite_border)
        setContentDescription(R.id.widget_favorite, context.getString(if (state.isFavorite) R.string.favorite_remove else R.string.favorite_add))
        setOnClickPendingIntent(R.id.widget_shuffle, press(PlayerWidget.Button.Shuffle))
        setOnClickPendingIntent(R.id.widget_favorite, press(PlayerWidget.Button.Favorite))
        val openApp = Intent(context, MainActivity::class.java)
        setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0, openApp, FLAGS))
    }

    private fun press(button: PlayerWidget.Button): PendingIntent {
        // In the foreground: someone is waiting for it.
        val intent = Intent(button.action, null, context, PlayerWidget::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        return PendingIntent.getBroadcast(context, 0, intent, FLAGS)
    }

    private companion object {
        const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        /** All widgets together may take up one and a half screens of pixels. */
        const val COVER_PX = 384
        const val COVER_MS = 2_000L
    }
}
