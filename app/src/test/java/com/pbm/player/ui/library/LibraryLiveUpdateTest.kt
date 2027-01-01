package com.pbm.player.ui.library

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.viewModelScope
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.data.TrackSource
import com.pbm.player.testing.waitUntil
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The library follows its folder while the app is on screen, with a fake folder that says when it changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryLiveUpdateTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val folder = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
    private fun song(n: Int) = Track("content://test/$n", Uri.parse("content://test/$n"), "Song $n")

    private inner class Folder : TrackSource {
        /** What is in it, or why it can't be read. */
        var songs: () -> List<Track> = { List(3, ::song) }
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 100)
        var scans = 0
        var looks = 0

        /** Holds up the next looks until it completes. */
        var slow = CompletableDeferred(Unit)
        /** What a look at the folder sets off. */
        var onLook = {}

        override suspend fun name() = "Music"
        override fun changes() = changes

        override suspend fun loadTracks(previous: List<Track>, onProgress: (ScanProgress) -> Unit): List<Track> {
            scans++
            onProgress(ScanProgress(0, 1))
            return songs()
        }

        override suspend fun updateTracks(previous: List<Track>): List<Track> {
            looks++
            onLook()
            slow.await()
            return songs()
        }

        fun add(n: Int) {
            val before = songs()
            songs = { before + song(n) }
            changes.tryEmit(Unit)
        }
    }

    private val music = Folder()
    private lateinit var vm: LibraryViewModel

    @Before
    fun setUp() {
        app.getSharedPreferences("library", Context.MODE_PRIVATE).edit().clear().commit()
        listOf("library_cache.json", "favorites.json").forEach { File(app.filesDir, it).delete() }
        LibraryPreferences(app).folderUri = folder
        vm = LibraryViewModel(app) { music }
        vm.setOnScreen(true)
        waitUntil { ids() == listOf(0, 1, 2) && music.changes.subscriptionCount.value == 1 }
    }

    @After
    fun tearDown() = vm.viewModelScope.cancel()

    private fun ids() = vm.state.value.tracks.map { it.id.substringAfterLast('/').toInt() }.sorted()

    /** Lets [ms] pass, to see what does not happen meanwhile. */
    private fun pass(ms: Long) = repeat((ms / STEP_MS).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MS))
        Thread.sleep(1)
    }

    /** Lets time pass, at most [ms], until [condition] holds. Other threads get more time for their work than in [pass]. */
    private fun within(ms: Long, condition: () -> Boolean) =
        waitUntil(step = Duration.ofMillis(STEP_MS), sleepMs = 10, tries = (ms / STEP_MS).toInt(), state = { "${ids()}, ${music.looks} looks" }, condition)

    @Test
    fun aNewSongAppearsWithoutAnySignOfTheScan() {
        val states = mutableListOf<LibraryUiState>()
        val watching = CoroutineScope(Dispatchers.Unconfined).launch { vm.state.collect(states::add) }
        music.add(3)
        within(20_000) { ids() == listOf(0, 1, 2, 3) }
        watching.cancel()
        assertEquals("the lists changed once", 2, states.size)
        assertTrue(states.none { it.isLoading || it.isRefreshing || it.scanProgress != null || it.error != null })
        assertEquals("only the scan at launch", 1, music.scans)
        // It is there at the next launch too, with the date it came in.
        waitUntil { runBlocking { TrackCache(app).load(folder) }?.tracks?.size == 4 }
        assertEquals("only the new one", listOf(3), vm.state.value.tracks.filter { it.dateAddedMs > 0 }.map { it.id.last().digitToInt() })
    }

    @Test
    fun anAlbumIsOneLookAndALongCopyShowsSongsAsTheyCome() {
        for (n in 3..14) { music.add(n); pass(300) }
        within(20_000) { ids() == (0..14).toList() }
        assertEquals(1, music.looks)

        // A song each second, for more than a minute.
        val shown = mutableSetOf<Int>()
        for (n in 15..84) { music.add(n); pass(1_000); shown += ids().size }
        within(20_000) { ids() == (0..84).toList() }
        assertTrue("grew in steps: $shown", shown.size in 3..8)
    }

    @Test
    fun theFolderIsOnlyWatchedWhileTheAppIsOnScreen() {
        // Turning the phone doesn't count.
        vm.setOnScreen(false)
        pass(1_000)
        vm.setOnScreen(true)
        pass(10_000)
        assertEquals(0, music.looks)
        assertEquals(1, music.changes.subscriptionCount.value)

        vm.setOnScreen(false)
        pass(6_000)
        assertEquals("nobody listens", 0, music.changes.subscriptionCount.value)
        music.add(3)
        pass(60_000)
        assertEquals(0, music.looks)
        assertEquals(listOf(0, 1, 2), ids())

        // What happened meanwhile is there shortly after the app is back.
        vm.setOnScreen(true)
        within(20_000) { ids() == listOf(0, 1, 2, 3) }
        assertEquals(1, music.looks)
    }

    @Test
    fun whenTheFolderIsSuddenlyEmptyOrUnreadableTheSongsStay() {
        val before = vm.state.value
        for (trouble in listOf<() -> List<Track>>({ emptyList() }, { throw IllegalArgumentException("card is out") }, { throw SecurityException("no access") })) {
            music.songs = trouble
            val looks = music.looks
            music.changes.tryEmit(Unit)
            within(30_000) { music.looks == looks + 1 }
            pass(5_000)
            assertSame("nothing is said about it", before, vm.state.value)
        }
        assertEquals(3, runBlocking { TrackCache(app).load(folder) }?.tracks?.size)
        // Somebody who asks gets an answer.
        vm.rescan()
        waitUntil { vm.state.value.error == ScanError.NoAccess }
        // And with the card back in, the folder goes on where it was.
        vm.errorShown()
        music.songs = { List(4, ::song) }
        music.changes.tryEmit(Unit)
        within(60_000) { ids() == listOf(0, 1, 2, 3) }
        assertNull(vm.state.value.error)
    }

    @Test
    fun anEmptyFolderFillsUpByItself() {
        music.songs = { emptyList() }
        vm.rescan()
        waitUntil { vm.state.value.body() == LibraryBody.NoTracks }
        music.songs = { listOf(song(7)) }
        music.changes.tryEmit(Unit)
        within(20_000) { ids() == listOf(7) }
        assertEquals(LibraryBody.Tabs, vm.state.value.body())
    }

    /** Such as a cloud drive that refreshes a folder whenever it is listed, and then says so. */
    @Test
    fun aFolderThatAnnouncesChangesForNothingIsAskedLessAndLess() {
        val before = vm.state.value
        music.onLook = { music.changes.tryEmit(Unit) }
        music.changes.tryEmit(Unit)
        pass(600_000)
        assertTrue("${music.looks} looks in 10 minutes", music.looks in 4..16)
        assertSame("nothing to draw", before, vm.state.value)

        // A song that does come in is there after a minute at most, and then the pauses are short again.
        music.onLook = {}
        music.add(3)
        within(80_000) { ids() == listOf(0, 1, 2, 3) }
        music.add(4)
        within(20_000) { ids() == listOf(0, 1, 2, 3, 4) }
    }

    @Test
    fun aScanSomebodyAsksForReplacesALook() {
        music.slow = CompletableDeferred()
        music.add(3)
        within(20_000) { music.looks == 1 }
        vm.rescan()
        waitUntil { ids() == listOf(0, 1, 2, 3) && !vm.state.value.isRefreshing }
        assertEquals(2, music.scans)
        // The look was given up, and the next change is noticed all the same.
        music.slow.complete(Unit)
        music.add(4)
        within(20_000) { ids() == listOf(0, 1, 2, 3, 4) }
    }

    private companion object {
        const val STEP_MS = 100L
    }
}
