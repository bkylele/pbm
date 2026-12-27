package com.pbm.player.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.pbm.player.MainActivity
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Favorite
import com.pbm.player.data.JsonFile
import com.pbm.player.data.Track
import com.pbm.player.data.readFavorites
import com.pbm.player.data.toFavoritesJson
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.QueueStore
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.ownSession
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** The widget on a (simulated) home screen, with the real [PlaybackService] behind it. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerWidgetTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val home = shadowOf(AppWidgetManager.getInstance(context))
    private var service: ServiceController<PlaybackService>? = null

    private val tracks = List(3) { n ->
        Track("$n", Uri.fromFile(silentSong(File(context.cacheDir, "widget$n.wav"))), "Song $n", if (n == 2) null else "Artist $n", "Album", 4_000)
    }

    @Before
    fun setUp() {
        listOf("queue.json", "favorites.json").forEach { File(context.filesDir, it).delete() }
        listOf("playback", "settings").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
    }

    @After
    fun tearDown() {
        service?.destroy()
    }

    /** The queue of an earlier run: paused in the second song. */
    private fun saveQueue() = QueueStore(context).run {
        saveTracks(tracks, shuffleOrder = listOf(0, 1, 2), entryIds = emptyMap(), contextEntryIds = emptyMap())
        savePosition("1", index = 1, positionMs = 1_500)
    }

    private fun start(): Player {
        service = startBindablePlaybackService(context)
        return service!!.ownSession().player
    }

    private fun addWidget(): Int = home.createWidget(PlayerWidget::class.java, R.layout.widget_compact)
    private fun shown(widget: Int, id: Int): View = home.getViewFor(widget).findViewById(id)
    private fun songOn(widget: Int) = shown(widget, R.id.widget_cover).contentDescription?.toString()
    private fun saysPlaying(widget: Int) = shown(widget, R.id.widget_play).contentDescription == "Pause"

    private fun press(widget: Int, button: Int) {
        // The home screen draws on another thread.
        waitUntil(PLAYER_STEP) { shown(widget, button).hasOnClickListeners() }
        assertTrue(shown(widget, button).performClick())
    }

    private fun send(button: PlayerWidget.Button) = context.sendBroadcast(Intent(button.action, null, context, PlayerWidget::class.java))

    @Test
    fun showsWhereTheLastRunEndedWithoutStartingThePlayer() {
        saveQueue()
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" }
        assertFalse(saysPlaying(widget))
        assertEquals(View.VISIBLE, shown(widget, R.id.widget_buttons).visibility)
        assertEquals(null, shadowOf(context).peekNextStartedService())
    }

    @Test
    fun withoutMusicItOnlyOpensTheApp() {
        val widget = addWidget()
        // Drawn on another thread, one part after the other.
        waitUntil(PLAYER_STEP) { songOn(widget) == "Tap to choose music" && shown(widget, R.id.widget_buttons).visibility == View.GONE }
        press(widget, android.R.id.background)
        assertEquals(MainActivity::class.java.name, shadowOf(context).nextStartedActivity.component?.className)
    }

    @Test
    fun playsWhereTheLastRunEndedAndSkips() {
        saveQueue()
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" }
        // The songs are short: without repeating, a busy machine could get to the next one first.
        QueueStore(context).saveModes(QueueStore.Modes(repeatMode = Player.REPEAT_MODE_ONE))
        val slowStorage = CountDownLatch(1)
        (context as PbmApplication).playbackFiles.launch { slowStorage.await() }
        val player = start() // Android does this when the button's code connects.
        press(widget, R.id.widget_play)
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)) }
        assertEquals("the last queue isn't there yet", 0, player.mediaItemCount)
        slowStorage.countDown()
        waitUntil(PLAYER_STEP) { player.isPlaying && saysPlaying(widget) }
        assertEquals(1, player.currentMediaItemIndex)
        assertTrue(player.currentPosition >= 1_500)

        send(PlayerWidget.Button.Next) // The smallest layout, which is shown here, has no button for it.
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 2" }
        assertEquals(2, player.currentMediaItemIndex)
        assertTrue(player.playWhenReady)

        press(widget, R.id.widget_play)
        waitUntil(PLAYER_STEP) { !saysPlaying(widget) }
        assertFalse(player.playWhenReady)

        // Wherever the pause fell: a few seconds into the song, Previous would start it over.
        player.seekTo(0L)
        send(PlayerWidget.Button.Previous)
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" }
        assertFalse(player.playWhenReady)
    }

    /** Like the app's own button. Android's would only play the last song again. */
    @Test
    fun playStartsAFinishedQueueFromTheTop() {
        val player = start()
        player.setMediaItems(tracks.map { it.toMediaItem() }, 2, 3_900)
        player.prepare()
        player.play()
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { player.playbackState == Player.STATE_ENDED && songOn(widget) == "Song 2" && !saysPlaying(widget) }
        // The first song is short: without repeating, a busy machine could get to the second one before it looks.
        player.repeatMode = Player.REPEAT_MODE_ONE
        press(widget, R.id.widget_play)
        waitUntil(PLAYER_STEP) { player.isPlaying && saysPlaying(widget) }
        assertEquals(0, player.currentMediaItemIndex)
    }

    @Test
    fun followsThePlayerAndRemembersTheSongWhenItEnds() {
        val player = start()
        player.setMediaItems(tracks.map { it.toMediaItem() })
        // The songs are short: without repeating, a busy machine could get to the next one first.
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.prepare()
        player.play()
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 0" && saysPlaying(widget) }
        player.seekToNext()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" && saysPlaying(widget) }
        service!!.destroy()
        service = null
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" && !saysPlaying(widget) }
    }

    @Test
    fun emptyingTheQueueEmptiesTheWidget() {
        val player = start()
        player.setMediaItems(tracks.map { it.toMediaItem() })
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 0" }
        player.clearMediaItems()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Tap to choose music" }
    }

    /** A widget large enough for shuffle and the heart. Before Android 12, it is given the one layout for its size. */
    private fun addLargeWidget(): Int {
        val widget = addWidget()
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 320)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 250)
        }
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(widget, options)
        (context as PbmApplication).widgets.refresh()
        waitUntil(PLAYER_STEP) { home.getViewFor(widget).findViewById<View>(R.id.widget_favorite) != null }
        return widget
    }

    /** The large layouts show the title; only the small ones describe the cover. */
    private fun titleOn(widget: Int) = (shown(widget, R.id.widget_title) as TextView).text.toString()

    private fun shuffleOn(widget: Int) = shown(widget, R.id.widget_shuffle).contentDescription == "Shuffle on"
    private fun hearted(widget: Int) = shown(widget, R.id.widget_favorite).contentDescription == "Remove from favorites"
    private val favorites get() = (context as PbmApplication).favorites
    private fun savedFavorites() = File(context.filesDir, "favorites.json").let { file ->
        if (file.exists()) readFavorites(JSONObject(file.readText())).map { it.id }.toSet() else emptySet()
    }

    /** Lets other threads and the main one get on, to see that something does not happen. */
    private fun settle() = repeat(50) {
        Thread.sleep(10)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    @Config(sdk = [30])
    fun shuffleSwitchesWithoutStartingToPlayAndStaysWhenThePlayerEnds() {
        saveQueue()
        val widget = addLargeWidget()
        waitUntil(PLAYER_STEP) { titleOn(widget) == "Song 1" }
        assertFalse(shuffleOn(widget))
        val player = start() // Android does this when the button's code connects.
        press(widget, R.id.widget_shuffle)
        waitUntil(PLAYER_STEP) { player.shuffleModeEnabled && shuffleOn(widget) }
        assertFalse(player.playWhenReady)
        assertTrue("saved at once", QueueStore(context).loadModes().shuffle)
        service!!.destroy()
        service = null
        settle()
        assertTrue(QueueStore(context).loadModes().shuffle)
        assertTrue(shuffleOn(widget))

        val next = start()
        waitUntil(PLAYER_STEP) { next.mediaItemCount == 3 && next.shuffleModeEnabled }
        press(widget, R.id.widget_shuffle)
        waitUntil(PLAYER_STEP) { !next.shuffleModeEnabled && !shuffleOn(widget) }
        assertFalse(next.playWhenReady)
        assertFalse(QueueStore(context).loadModes().shuffle)
    }

    @Test
    @Config(sdk = [30])
    fun withoutThePlayerItShowsTheSavedShuffleAndHeart() {
        saveQueue()
        QueueStore(context).saveModes(QueueStore.Modes(shuffle = true))
        favorites.set(listOf(tracks[1]), true)
        val widget = addLargeWidget()
        waitUntil(PLAYER_STEP) { titleOn(widget) == "Song 1" && shuffleOn(widget) && hearted(widget) }
    }

    @Test
    @Config(sdk = [30])
    fun theHeartNeedsNoPlayer() {
        saveQueue()
        val widget = addLargeWidget()
        waitUntil(PLAYER_STEP) { titleOn(widget) == "Song 1" }
        assertFalse(hearted(widget))
        press(widget, R.id.widget_favorite)
        waitUntil(PLAYER_STEP) { hearted(widget) && savedFavorites() == setOf("1") }
        press(widget, R.id.widget_favorite)
        waitUntil(PLAYER_STEP) { !hearted(widget) && savedFavorites() == emptySet<String>() }
        assertEquals(null, shadowOf(context).peekNextStartedService())
    }

    /** Android may end the app once the tap is reported handled. Here the process has only just started for it. */
    @Test
    fun theHeartIsOnDiskBeforeTheTapIsReportedHandled() {
        saveQueue()
        File(context.filesDir, "favorites.json").writeText(
            JSONObject().put("songs", listOf(Favorite.of(tracks[0], 1)).toFavoritesJson()).toString(),
        )
        // Holds up reading and writing the file, like a slow phone.
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slowStorage = thread {
            synchronized(JsonFile.locks.getOrPut("favorites.json") { Any() }) {
                held.countDown()
                release.await()
            }
        }
        held.await()
        var onDiskWhenHandled: Set<String>? = null
        val handled = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                onDiskWhenHandled = savedFavorites()
            }
        }
        try {
            val intent = Intent(PlayerWidget.Button.Favorite.action, null, context, PlayerWidget::class.java)
            context.sendOrderedBroadcast(intent, null, handled, null, 0, null, null)
            settle()
            assertEquals("handled before the file could be written", null, onDiskWhenHandled)
        } finally {
            release.countDown()
            slowStorage.join()
        }
        waitUntil(PLAYER_STEP) { onDiskWhenHandled != null }
        assertEquals(setOf("0", "1"), onDiskWhenHandled)
    }

    @Test
    fun theHeartDoesNothingWithoutASong() {
        send(PlayerWidget.Button.Favorite)
        settle()
        assertEquals(emptySet<String>(), savedFavorites())
        assertEquals(null, shadowOf(context).peekNextStartedService())
    }

    /** The saved queue can lag behind. */
    @Test
    @Config(sdk = [30])
    fun theHeartIsForTheSongThePlayerHas() {
        saveQueue()
        val player = start()
        waitUntil(PLAYER_STEP) { player.mediaItemCount == 3 }
        val widget = addLargeWidget()
        val slowStorage = CountDownLatch(1)
        (context as PbmApplication).playbackFiles.launch { slowStorage.await() }
        try {
            player.setMediaItems(listOf(tracks[2].toMediaItem()))
            waitUntil(PLAYER_STEP) { titleOn(widget) == "Song 2" }
            press(widget, R.id.widget_favorite)
            waitUntil(PLAYER_STEP) { hearted(widget) }
            assertEquals(setOf("2"), savedFavorites())
        } finally {
            slowStorage.countDown()
        }
    }

    /** Hearted in the app; and only a change that shows is worth a new drawing. */
    @Test
    @Config(sdk = [30])
    fun followsTheShownSongsHeart() {
        saveQueue()
        val widget = addLargeWidget()
        waitUntil(PLAYER_STEP) { titleOn(widget) == "Song 1" }
        settle()
        fun title() = shown(widget, R.id.widget_title) as TextView
        title().text = "not redrawn"
        favorites.set(listOf(tracks[0]), true)
        settle()
        assertEquals("another song's heart", "not redrawn", title().text.toString())
        favorites.set(listOf(tracks[1]), true)
        waitUntil(PLAYER_STEP) { hearted(widget) }
        assertEquals("Song 1", title().text.toString())
        favorites.set(listOf(tracks[1]), false)
        waitUntil(PLAYER_STEP) { !hearted(widget) }
    }

    @Test
    fun choosesTheLayoutThatFits() {
        fun of(width: Int, height: Int) = PlayerWidgets.Shape.of(width, height)
        assertEquals(PlayerWidgets.Shape.Row, of(330, 80))
        assertEquals(PlayerWidgets.Shape.Compact, of(130, 80))
        assertEquals(PlayerWidgets.Shape.Short, of(200, 80))
        assertEquals(PlayerWidgets.Shape.Square, of(160, 180))
        assertEquals(PlayerWidgets.Shape.Tall, of(200, 300))
        assertEquals(PlayerWidgets.Shape.WideTall, of(340, 300))
        assertEquals("too narrow for more buttons", PlayerWidgets.Shape.Big, of(330, 180))
        assertEquals("four of five columns on many phones", PlayerWidgets.Shape.BroadTall, of(276, 220))
        assertEquals("all four columns on others", PlayerWidgets.Shape.WideBig, of(350, 190))
        assertEquals("here too", PlayerWidgets.Shape.Tall, of(240, 240))
        assertEquals(PlayerWidgets.Shape.WideBig, of(420, 200))
        assertEquals("the big cover stays", PlayerWidgets.Shape.WidestTall, of(450, 260))
        assertEquals(PlayerWidgets.Shape.WidestTall, of(400, 240))
        assertEquals("smaller than anything", PlayerWidgets.Shape.Compact, of(60, 30))
    }

    /** What the widget is told in each state, and what it must then say: title and artist, and the song where only the cover is shown. */
    private enum class Says(
        val track: Int?,
        val playing: Boolean,
        val title: String,
        val artist: String,
        val cover: String,
        val on: Boolean = false,
    ) {
        Playing(0, true, "Song 0", "Artist 0", "Song 0", on = true),
        Paused(2, false, "Song 2", "Unknown artist", "Song 2"),
        Nothing(null, false, "PBM", "Tap to choose music", "Tap to choose music"),
    }

    @Test
    @Config(sdk = [30, 36])
    fun everyLayoutSaysWhatPlaysAndItsButtonsDoTheirJobs() {
        val asked = mapOf(
            R.id.widget_play to "PLAY_PAUSE", R.id.widget_previous to "PREVIOUS", R.id.widget_next to "NEXT",
            R.id.widget_shuffle to "SHUFFLE", R.id.widget_favorite to "FAVORITE",
        )
        for (shape in PlayerWidgets.Shape.entries) for (says in Says.entries) {
            val where = "$shape $says"
            val state = PlayerWidgets.NowPlaying(says.track?.let(tracks::get), says.playing, shuffle = says.on, isFavorite = says.on)
            val view = (context as PbmApplication).widgets.views(shape, state, null).apply(context, FrameLayout(context))
            fun <T : View> part(id: Int): T? = view.findViewById(id)
            val coverOnly = shape == PlayerWidgets.Shape.Compact || shape == PlayerWidgets.Shape.Short
            part<TextView>(R.id.widget_title)?.let { assertEquals(where, says.title, it.text.toString()) }
            part<TextView>(R.id.widget_artist)?.let { assertEquals(where, says.artist, it.text.toString()) }
            if (coverOnly) assertEquals(where, says.cover, part<View>(R.id.widget_cover)!!.contentDescription.toString())
            assertEquals(where, !coverOnly, part<View>(R.id.widget_title) != null)
            assertEquals(where, if (says.playing) "Pause" else "Play", part<View>(R.id.widget_play)!!.contentDescription.toString())
            assertEquals(where, if (says.track == null) View.GONE else View.VISIBLE, part<View>(R.id.widget_buttons)!!.visibility)
            assertEquals(where, shape != PlayerWidgets.Shape.Compact, part<View>(R.id.widget_next) != null)
            assertEquals(where, !coverOnly, part<View>(R.id.widget_previous) != null)
            val extras = shape in listOf(PlayerWidgets.Shape.WideBig, PlayerWidgets.Shape.BroadTall, PlayerWidgets.Shape.WideTall, PlayerWidgets.Shape.WidestTall)
            for (id in listOf(R.id.widget_shuffle, R.id.widget_favorite)) {
                assertEquals(where, extras && says.track != null, part<View>(id)?.visibility == View.VISIBLE)
            }
            if (extras) {
                assertEquals(where, if (says.on) "Shuffle on" else "Shuffle off", part<View>(R.id.widget_shuffle)!!.contentDescription.toString())
                val heart = if (says.on) "Remove from favorites" else "Add to favorites"
                assertEquals(where, heart, part<View>(R.id.widget_favorite)!!.contentDescription.toString())
            }
            for ((id, action) in asked) {
                val button = part<View>(id) ?: continue
                shadowOf(context).clearBroadcastIntents()
                button.performClick()
                assertEquals(where, listOf("com.pbm.player.widget.$action"), shadowOf(context).broadcastIntents.map { it.action })
            }
            part<View>(android.R.id.background)!!.performClick()
            assertEquals(where, MainActivity::class.java.name, shadowOf(context).nextStartedActivity.component?.className)
        }
    }

    /** Android 12 takes every layout at once; older versions are given the one for the widget's size. */
    @Test
    @Config(sdk = [30, 36])
    fun aWidgetOnTheHomeScreenOfEveryAndroidShowsTheSong() {
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Tap to choose music" }
        saveQueue()
        context.sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE, null, context, PlayerWidget::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widget)),
        )
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" }
        assertFalse(saysPlaying(widget))
    }
}
