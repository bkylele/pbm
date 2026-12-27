package com.pbm.player

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.provider.DocumentsContract
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.test.core.app.ActivityScenario
import com.pbm.player.data.FavoritesStore
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.playback.HistoryVisit
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.QueueStore
import com.pbm.player.testing.FakeDocuments
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * Opening the app when something it saved, or a song it was about to play, is gone or damaged:
 * after the battery died, a memory card was removed, or files were deleted. The real activity
 * and playback service start with a saved library and a queue of real (silent) songs. A crash
 * here would come back at every launch, leaving no way into the app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LaunchTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private var service: ServiceController<PlaybackService>? = null
    private val names = List(6) { "Song $it.wav" }

    @Before
    fun setUp() {
        FakeDocuments.reset()
        FakeDocuments.dir("music", "My Music", *names.map { it to "audio/x-wav" }.toTypedArray())
        FakeDocuments.install()
        val folder = FakeDocuments.treeUri("music")
        val audio = silentSong(File(app.cacheDir, "silence.wav"))
        val tracks = names.map { name ->
            FakeDocuments.content("music/$name", audio)
            val uri = DocumentsContract.buildDocumentUriUsingTree(folder, "music/$name")
            Track(uri.toString(), uri, name.removeSuffix(".wav"), artist = null, album = null, durationMs = 4_000)
        }
        LibraryPreferences(app).folderUri = folder
        runBlocking { TrackCache(app).save(folder, "My Music", tracks) }
        FavoritesStore(app).run {
            set(tracks.take(2), true)
            runBlocking { current() } // Saved.
        }
        QueueStore(app).apply {
            saveTracks(tracks, tracks.indices.toList())
            saveHistory(listOf(HistoryVisit("history:1", "context:1", tracks.last())))
            savePosition(tracks[0].id, index = 0, positionMs = 1_000)
        }
    }

    @After
    fun tearDown() {
        service?.destroy()
    }

    /** Opens the app and waits for [ready], then a little longer for work that follows it. */
    private fun launch(ready: (Player) -> Boolean) {
        service = startBindablePlaybackService(app)
        val anyController = MediaSession.ControllerInfo.createTestOnlyControllerInfo(app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true)
        val player = service!!.get().onGetSession(anyController)!!.player
        ActivityScenario.launch(MainActivity::class.java).use {
            val state = { "not ready: ${player.mediaItemCount} songs, state ${player.playbackState}, ${player.playerError}" }
            waitUntil(step = PLAYER_STEP, tries = 600, state = state) { ready(player) }
            repeat(40) { runPendingWork() }
        }
        assertEquals("crash reports", emptyList<String>(), CrashLog(app).reports().map { it.readText() })
    }

    private fun runPendingWork() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(5)
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun songIsReady(player: Player) = player.playbackState == Player.STATE_READY && shows("6 songs")

    @Test
    fun opensWithTheNextSongDeleted() {
        FakeDocuments.remove("music/${names[1]}")
        launch(::songIsReady)
    }

    @Test
    fun opensWithTheMemoryCardRemoved() {
        FakeDocuments.remove("music")
        names.forEach { FakeDocuments.remove("music/$it") }
        launch { player -> player.playerError != null && shows("6 songs") }
    }

    /** Half-finished writes: the preload cache and its database, with the queue that uses them intact. */
    @Test
    fun opensWithADamagedAudioCache() {
        val database = "SQLite format 3\u0000".toByteArray().copyOf(8 * 4096)
        app.getDatabasePath("exoplayer_internal.db").apply { parentFile!!.mkdirs() }.writeBytes(database)
        File(app.cacheDir, "audio-preload/0").mkdirs()
        File(app.cacheDir, "audio-preload/5f.uid").writeBytes(ByteArray(0))
        File(app.cacheDir, "audio-preload/0/0.0.1798110900244.v3.exo").writeBytes(ByteArray(100))
        launch(::songIsReady)
    }

    /** Inside the app, the report would be gone with the next crash before anyone could share it. */
    @Test
    fun offersTheReportFirstWhenTheAppKeepsCrashingAtLaunch() {
        repeat(2) { crashAtLaunch() }
        service = startBindablePlaybackService(app)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(5_000) { shows("PBM keeps stopping") }
            compose.onNodeWithText("Share report").performClick()
            compose.waitUntil(5_000) { shadowOf(app).peekNextStartedActivity() != null }
            assertEquals(Intent.ACTION_CHOOSER, shadowOf(app).nextStartedActivity.action)
            assertFalse("the app itself hasn't started", shows("6 songs"))

            compose.onNodeWithText("Open PBM").performClick()
            compose.waitUntil(5_000) { shows("6 songs") }
            assertFalse("offered once", shows("PBM stopped unexpectedly"))
            assertTrue("not yet known to work", CrashLog(app).keepsCrashingAtLaunch())
            compose.mainClock.advanceTimeBy(CrashLog.LAUNCH_MS)
            compose.waitForIdle()
            assertFalse("it works again", CrashLog(app).keepsCrashingAtLaunch())
        }
    }

    private fun crashAtLaunch() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            CrashLog(app, recentLog = { null }).install()
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    @Test
    fun opensWithEverySavedFileEmpty() = opensWithDamagedFiles { ByteArray(0) }

    @Test
    fun opensWithEverySavedFileFullOfZeros() = opensWithDamagedFiles { ByteArray(it.size) }

    @Test
    fun opensWithEverySavedFileCutShort() = opensWithDamagedFiles { it.copyOf(it.size / 2) }

    private fun opensWithDamagedFiles(damage: (ByteArray) -> ByteArray) {
        val files = app.filesDir.listFiles().orEmpty().filter { it.isFile }
        assertEquals(setOf("favorites.json", "library_cache.json", "queue.json", "queue_history.json"), files.mapTo(HashSet()) { it.name })
        files.forEach { it.writeBytes(damage(it.readBytes())) }
        // The folder is still known, so the library comes back; the queue is lost.
        launch { shows("6 songs") }
    }
}
