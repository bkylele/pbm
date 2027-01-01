package com.pbm.player.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.navigation.NavDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.Track
import com.pbm.player.data.TrackSource
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import com.pbm.player.ui.library.LibraryViewModel
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * Measures what the whole app recomposes, with a 3,000-song library, when the library state or
 * the playing song changes: the navigation graph must not be rebuilt, and only what shows the
 * change may recompose. The counts are printed for comparison across changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MusicAppRecompositionTest {
    @get:Rule
    val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private val viewModels = ViewModelStore()
    private val counter = CompositionCounter()
    private lateinit var nav: NavHostController
    private lateinit var song: File

    /** 3,000 songs over 300 albums by 100 artists, all playing one silent file. */
    private val songs by lazy {
        val uri = Uri.fromFile(song)
        List(SONG_COUNT) { n ->
            val letter = 'A' + n % 26
            Track(
                id = "song$n", uri = uri, title = "$letter song ${n.toString().padStart(4, '0')}",
                artist = "Artist ${n % 100}", album = "Album ${n % 300}", durationMs = 120_000,
                trackNumber = n / 300 + 1, path = "Artist ${n % 100}/Album ${n % 300}/$n.wav",
            )
        }
    }

    /** Lists [songs] at once, or, while [stepped], reports one more file read per [steps] element. */
    private inner class SteppedSource : TrackSource {
        val steps = Channel<Boolean>(Channel.UNLIMITED)
        var stepped = false
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        var looks = 0

        override suspend fun name() = "Music"

        override fun changes() = changes

        override suspend fun updateTracks(previous: List<Track>): List<Track> {
            looks++
            return List(songs.size) { songs[it].copy() } // Equal songs, not the same ones.
        }

        override suspend fun loadTracks(previous: List<Track>, onProgress: (ScanProgress) -> Unit): List<Track> {
            if (stepped) {
                var done = 0
                while (steps.receive()) onProgress(ScanProgress(++done, SONG_COUNT))
            }
            return songs
        }
    }

    private val source = SteppedSource()
    private lateinit var library: LibraryViewModel
    private lateinit var player: PlayerViewModel

    @Before
    fun setUp() {
        listOf("library_cache.json", "queue.json").forEach { File(app.filesDir, it).delete() }
        listOf("library", "playback", "settings").forEach {
            app.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        song = silentSong(File(app.cacheDir, "recomposition.wav"), durationSeconds = 120)
        service = startBindablePlaybackService(app)
        val extras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        player = ViewModelProvider(viewModels, PlayerViewModel.Factory, extras)[PlayerViewModel::class.java]
        library = LibraryViewModel(app, keepAccess = { true }, sourceFor = { source })
        library.onFolderSelected(Uri.parse("content://test/tree/music"))
        compose.setContent {
            counter.Install()
            nav = rememberNavController()
            PbmTheme { MusicApp(libraryViewModel = library, playerViewModel = player, navController = nav) }
        }
        waitFor { library.state.value.tracks.size == SONG_COUNT }
        compose.onNodeWithText("$SONG_COUNT songs").assertExists()
    }

    /**
     * Waits for [condition], running the main looper (where the view models work) as well as
     * the composition, which runs on the test dispatcher; then lets the screen settle.
     */
    private fun waitFor(condition: () -> Boolean) {
        compose.waitUntil(TIMEOUT_MS) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    @After
    fun tearDown() {
        viewModels.clear()
        service.destroy()
        song.delete()
    }

    /** Counts how often the destinations of the navigation graph are replaced, i.e. the graph rebuilt. */
    private inner class GraphRebuilds {
        private var last: NavDestination = nav.graph.findNode(Routes.LIBRARY)!!
        var count = 0
            private set

        fun check() {
            val now = nav.graph.findNode(Routes.LIBRARY)!!
            if (now !== last) count++
            last = now
        }
    }

    /** Runs of the Songs tab's item content (one per song row recomposed). */
    private val songRows get() = counter.sum { it.startsWith("λ LibraryTabsKt\$SongsTab") && "\$\$inlined\$items" in it }

    private fun report(what: String, rebuilds: Int) {
        println(
            "$what: NavGraph rebuilt $rebuilds times, MusicApp ${counter["MusicAppKt.MusicApp"]}, " +
                "LibraryScreen ${counter["LibraryScreenKt.LibraryScreen"]}, SongsTab ${counter["LibraryTabsKt.SongsTab"]}, " +
                "song rows $songRows, TrackRow ${counter["TrackRowKt.TrackRow"]}; all: ${counter.top(40)}",
        )
    }

    @Test
    fun aRescanRecomposesOnlyTheProgress() {
        source.stepped = true
        library.rescan()
        waitFor { library.state.value.isRefreshing }
        source.steps.trySend(true)
        waitFor { library.state.value.scanProgress?.done == 1 }
        val graph = GraphRebuilds()
        counter.reset()

        repeat(SCAN_STEPS) { step ->
            source.steps.trySend(true)
            waitFor { library.state.value.scanProgress?.done == step + 2 }
            graph.check()
        }
        report("$SCAN_STEPS scan progress updates", graph.count)

        assertEquals(0, graph.count)
        assertEquals(0, counter["MusicAppKt.MusicApp"])
        assertEquals(0, counter["LibraryScreenKt.LibraryScreen"])
        assertEquals(0, counter["LibraryTabsKt.SongsTab"])
        assertEquals(0, songRows)
        assertEquals(0, counter["TrackRowKt.TrackRow"])
        // The progress bar follows every step.
        assertEquals(SCAN_STEPS, counter["LibraryScreenKt.RefreshProgress"])
        source.steps.trySend(false)
        waitFor { !library.state.value.isRefreshing }
    }

    /** PBM looks for new songs by itself, which must cost nothing when there are none. */
    @Test
    fun aLookAtTheFolderThatFindsNothingNewRecomposesNothing() {
        waitFor { source.changes.subscriptionCount.value == 1 }
        val before = library.state.value
        counter.reset()
        source.changes.tryEmit(Unit)
        waitUntil(step = Duration.ofMillis(50)) { source.looks == 1 }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            Thread.sleep(10)
        }
        compose.waitForIdle()
        assertSame(before, library.state.value)
        assertEquals("${counter.top(5)}", 0, counter.sum { true })
    }

    @Test
    fun aSongChangeRecomposesOnlyTheRowsThatChange() {
        // The first songs on screen, so each change moves the "now playing" mark between visible rows.
        val shown = library.state.value.tracks.take(SONG_CHANGES + 1)
        val servicePlayer = service.get().sessions.single().player
        servicePlayer.playWhenReady = false
        servicePlayer.setMediaItems(shown.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.prepare()
        waitFor { player.state.value.currentTrackId == shown[0].id }
        val graph = GraphRebuilds()
        counter.reset()

        for (index in 1..SONG_CHANGES) {
            servicePlayer.seekTo(index, 0L)
            waitFor { player.state.value.currentTrackId == shown[index].id }
            graph.check()
        }
        report("$SONG_CHANGES song changes", graph.count)

        assertEquals(0, graph.count)
        assertEquals(0, counter["MusicAppKt.MusicApp"])
        assertEquals(0, counter["LibraryScreenKt.LibraryScreen"])
        assertEquals(0, counter["LibraryTabsKt.SongsTab"])
        // The row that stopped playing and the one that started.
        assertEquals(2 * SONG_CHANGES, counter["TrackRowKt.TrackRow"])
    }

    @Test
    fun changingASettingKeepsTheNavigationGraph() {
        compose.onNodeWithText("PBM").assertExists()
        nav.navigate(Routes.PLAYBACK_SETTINGS)
        compose.waitForIdle()
        val graph = GraphRebuilds()
        counter.reset()
        repeat(SETTING_CHANGES) {
            compose.onNodeWithText("Relative seeking").performClick()
            compose.waitForIdle()
            graph.check()
        }
        report("$SETTING_CHANGES setting changes", graph.count)
        // The page did follow each change, and was counted: the zeros below mean something.
        assertEquals(SETTING_CHANGES, counter["SettingsScreenKt.PlaybackSettingsScreen"])
        assertEquals(0, graph.count)
        assertEquals(0, counter["MusicAppKt.MusicApp"])
    }

    private companion object {
        const val SONG_COUNT = 3_000
        const val SCAN_STEPS = 30
        const val SONG_CHANGES = 6
        const val SETTING_CHANGES = 4
        const val TIMEOUT_MS = 20_000L
    }
}
