package com.pbm.player.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import com.pbm.player.data.Track
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.QueueStore
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.ownSession
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import kotlinx.coroutines.launch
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
        File(context.filesDir, "queue.json").delete()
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
        waitUntil(PLAYER_STEP) { songOn(widget) == "Tap to choose music" }
        assertEquals(View.GONE, shown(widget, R.id.widget_buttons).visibility)
        press(widget, android.R.id.background)
        assertEquals(MainActivity::class.java.name, shadowOf(context).nextStartedActivity.component?.className)
    }

    @Test
    fun playsWhereTheLastRunEndedAndSkips() {
        saveQueue()
        val widget = addWidget()
        waitUntil(PLAYER_STEP) { songOn(widget) == "Song 1" }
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

    @Test
    fun choosesTheLayoutThatFits() {
        fun of(width: Int, height: Int) = PlayerWidgets.Shape.of(width, height)
        assertEquals(PlayerWidgets.Shape.Row, of(330, 80))
        assertEquals(PlayerWidgets.Shape.Compact, of(130, 80))
        assertEquals(PlayerWidgets.Shape.Short, of(200, 80))
        assertEquals(PlayerWidgets.Shape.Square, of(160, 180))
        assertEquals(PlayerWidgets.Shape.Big, of(340, 180))
        assertEquals(PlayerWidgets.Shape.Tall, of(200, 300))
        assertEquals(PlayerWidgets.Shape.WideTall, of(340, 300))
        assertEquals("smaller than anything", PlayerWidgets.Shape.Compact, of(60, 30))
    }

    /** What the widget is told in each state, and what it must then say: title and artist, and the song where only the cover is shown. */
    private enum class Says(val track: Int?, val playing: Boolean, val title: String, val artist: String, val cover: String) {
        Playing(0, true, "Song 0", "Artist 0", "Song 0"),
        Paused(2, false, "Song 2", "Unknown artist", "Song 2"),
        Nothing(null, false, "PBM", "Tap to choose music", "Tap to choose music"),
    }

    @Test
    @Config(sdk = [30, 36])
    fun everyLayoutSaysWhatPlaysAndItsButtonsDoTheirJobs() {
        val asked = mapOf(R.id.widget_play to "PLAY_PAUSE", R.id.widget_previous to "PREVIOUS", R.id.widget_next to "NEXT")
        for (shape in PlayerWidgets.Shape.entries) for (says in Says.entries) {
            val where = "$shape $says"
            val state = PlayerWidgets.NowPlaying(says.track?.let(tracks::get), says.playing)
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
