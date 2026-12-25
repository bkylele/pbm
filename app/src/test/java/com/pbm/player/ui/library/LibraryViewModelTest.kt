package com.pbm.player.ui.library

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import com.pbm.player.R
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.data.TrackSource
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The library's scan states, with a fake [TrackSource] whose scans finish when the test says so. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryViewModelTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val folder = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
    private val tracks = (1..3).map { Track("content://test/$it", Uri.parse("content://test/$it"), "Song $it") }

    /** Each scan returns whatever [next] holds at that moment. */
    private var next = CompletableDeferred<List<Track>>()

    /** What the view model passed as the previous scan, each time it scanned. */
    private val previousScans = mutableListOf<List<Track>>()

    private val source = object : TrackSource {
        override suspend fun loadTracks(previous: List<Track>, onProgress: (ScanProgress) -> Unit): List<Track> {
            previousScans += previous
            onProgress(ScanProgress(0, tracks.size))
            return next.await()
        }

        override suspend fun name() = "Music"
    }

    @Before
    fun setUp() {
        app.getSharedPreferences("library", Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "library_cache.json").delete()
        File(app.filesDir, "favorites.json").delete()
    }

    private fun viewModel(scanFolder: Boolean = true): LibraryViewModel {
        if (scanFolder) LibraryPreferences(app).folderUri = folder
        return LibraryViewModel(app) { source }
    }

    private fun cachedTracks() = runBlocking { TrackCache(app).load(folder) }?.tracks

    /** Lets background work and main-thread callbacks run until [condition] holds. */
    private fun waitUntil(condition: () -> Boolean) {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met in time")
    }

    @Test
    fun theFolderPickerStartsAtTheCurrentFolderOrMusic() {
        assertEquals(
            "content://com.android.externalstorage.documents/document/primary%3AMusic",
            viewModel(scanFolder = false).folderPickerStart().toString(),
        )
        next.complete(tracks)
        assertEquals(folder, viewModel().folderPickerStart())
    }

    @Test
    fun withoutAFolderShowsTheEmptyState() {
        val vm = viewModel(scanFolder = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(vm.state.value.folderName)
        assertFalse(vm.state.value.isLoading)
    }

    @Test
    fun aLibraryWithoutSongsYetIsAlwaysLoadingThem() {
        // Until the scan is done, no state may look like a folder without music.
        val vm = viewModel()
        val states = mutableListOf<LibraryUiState>()
        val collector = CoroutineScope(Dispatchers.Unconfined).launch { vm.state.collect(states::add) }
        waitUntil { vm.state.value.scanProgress != null }
        next.complete(tracks)
        waitUntil { vm.state.value.tracks == tracks }
        collector.cancel()
        assertEquals(emptyList<LibraryUiState>(), states.filter { it.tracks.isEmpty() && !it.isLoading })
    }

    @Test
    fun aSavedFolderStartsInTheLoadingStateWithoutFlashingTheNoFolderScreen() {
        val vm = viewModel()
        // Nothing has run on the main thread yet.
        assertTrue(vm.state.value.isLoading)
        next.complete(tracks)
        waitUntil { vm.state.value.tracks == tracks }
    }

    @Test
    fun duplicateIdsAreListedOnce() {
        next.complete(tracks + tracks.first().copy(title = "Same file, other folder"))
        val vm = viewModel()
        waitUntil { !vm.state.value.isLoading }
        assertEquals(tracks, vm.state.value.tracks)
    }

    @Test
    fun firstScanShowsProgressThenTracksAndCachesThem() {
        val vm = viewModel()
        waitUntil { vm.state.value.isLoading && vm.state.value.scanProgress != null }
        assertEquals(ScanProgress(0, 3), vm.state.value.scanProgress)
        next.complete(tracks)
        waitUntil { vm.state.value.tracks == tracks }
        with(vm.state.value) {
            assertFalse(isLoading)
            assertFalse(isRefreshing)
            assertNull(scanProgress)
            assertEquals("Music", folderName)
        }
        waitUntil { cachedTracks() == tracks }
    }

    @Test
    fun launchWithACacheShowsItWhileRefreshing() {
        runBlocking { TrackCache(app).save(folder, "Music", tracks.take(2)) }
        val vm = viewModel()
        waitUntil { vm.state.value.isRefreshing }
        assertEquals(tracks.take(2), vm.state.value.tracks)
        assertFalse(vm.state.value.isLoading)
        val before = System.currentTimeMillis()
        next.complete(tracks)
        waitUntil { vm.state.value.tracks.map { it.id } == tracks.map { it.id } && !vm.state.value.isRefreshing }
        // The song that wasn't in the cache joined the library just now; the others keep theirs.
        val (first, second, third) = vm.state.value.tracks
        assertEquals(listOf(0L, 0L), listOf(first.dateAddedMs, second.dateAddedMs))
        assertTrue(third.dateAddedMs >= before)
    }

    @Test
    fun rescanKeepsTheListVisible() {
        next.complete(tracks)
        val vm = viewModel()
        waitUntil { vm.state.value.tracks == tracks }
        next = CompletableDeferred()
        vm.rescan()
        waitUntil { vm.state.value.isRefreshing }
        assertEquals(tracks, vm.state.value.tracks)
        next.complete(tracks.take(1))
        waitUntil { vm.state.value.tracks == tracks.take(1) && !vm.state.value.isRefreshing }
    }

    @Test
    fun aHeartedSongIsAFavoriteAndKeepsItsHeartWhenItsFileMoves() {
        next.complete(tracks)
        val vm = viewModel()
        waitUntil { vm.state.value.tracks == tracks }
        assertEquals(emptyList<Track>(), vm.state.value.favorites)
        vm.setFavorite(listOf(tracks[1]), true)
        waitUntil { vm.state.value.favorites == listOf(tracks[1]) }

        // The next scan finds the same song under another address.
        val moved = tracks[1].copy(id = "content://test/moved")
        next = CompletableDeferred(listOf(tracks[0], moved))
        vm.rescan()
        waitUntil { vm.state.value.favorites.map { it.id } == listOf(moved.id) }

        // An empty scan (a memory card that isn't mounted yet) takes no hearts.
        next = CompletableDeferred(emptyList())
        vm.rescan()
        waitUntil { vm.state.value.tracks.isEmpty() && !vm.state.value.isRefreshing }
        assertTrue(moved.id in vm.state.value.favoriteSongs)
        vm.restoreFavorites(vm.state.value.favoriteSongs.songs)
    }

    @Test
    fun theFavoritesOrderIsRemembered() {
        val oldestFirst = SortOrder(FavoriteSortKey.DateHearted, reversed = false)
        next.complete(tracks)
        val vm = viewModel()
        waitUntil { vm.state.value.tracks == tracks }
        assertEquals(SortOrder(FavoriteSortKey.DateHearted, reversed = true), vm.state.value.favoriteSort)
        tracks.forEach { vm.setFavorite(listOf(it), true) }
        waitUntil { vm.state.value.favorites.map { it.id } == tracks.reversed().map { it.id } }
        vm.setFavoriteSort(oldestFirst)
        waitUntil { vm.state.value.favorites.map { it.id } == tracks.map { it.id } }
        assertEquals(oldestFirst, viewModel().state.value.favoriteSort)
    }

    @Test
    fun lostAccessShowsAReadableError() {
        next.completeExceptionally(SecurityException("Permission Denial: reading com.android.externalstorage"))
        val vm = viewModel()
        waitUntil { vm.state.value.errorMessage != null }
        assertEquals(app.getString(R.string.library_error_no_access), vm.state.value.errorMessage)
        assertFalse(vm.state.value.isLoading)
        assertFalse(vm.state.value.isRefreshing)
    }

    @Test
    fun otherScanErrorsShowAReadableMessage() {
        next.completeExceptionally(IllegalArgumentException("No cursor for content://something"))
        val vm = viewModel()
        waitUntil { vm.state.value.errorMessage != null }
        assertEquals(app.getString(R.string.library_error_scan_failed), vm.state.value.errorMessage)
    }

    @Test
    fun anEmptyScanDoesNotReplaceTheCache() {
        runBlocking { TrackCache(app).save(folder, "Music", tracks) }
        next.complete(emptyList())
        val vm = viewModel()
        waitUntil { !vm.state.value.isRefreshing && vm.state.value.tracks.isEmpty() }
        assertTrue(vm.state.value.errorMessage == null)
        assertEquals(tracks, cachedTracks())
    }

    @Test
    fun aRescanAfterAnEmptyScanStartsFromTheCacheSoSongsKeepTheirDates() {
        val dated = tracks.map { it.copy(dateAddedMs = 1_000L) }
        runBlocking { TrackCache(app).save(folder, "Music", dated) }
        next.complete(emptyList())
        val vm = viewModel()
        waitUntil { !vm.state.value.isRefreshing && vm.state.value.tracks.isEmpty() }

        // The files are back: the rescan reuses the cached songs and their dates.
        next = CompletableDeferred(tracks)
        vm.rescan()
        waitUntil { vm.state.value.tracks.size == tracks.size }
        assertEquals(dated, previousScans.last())
        assertEquals(listOf(1_000L, 1_000L, 1_000L), vm.state.value.tracks.map { it.dateAddedMs })
    }

    @Test
    fun aFolderWhoseAccessCannotBeKeptDoesNotReplaceTheSavedFoldersCache() {
        runBlocking { TrackCache(app).save(folder, "Music", tracks) }
        LibraryPreferences(app).folderUri = folder
        next.complete(tracks)
        // The provider refuses lasting access to the folder picked next.
        val vm = LibraryViewModel(app, sourceFor = { source }, keepAccess = { false })
        waitUntil { vm.state.value.tracks == tracks }

        val other = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APodcasts")
        val episodes = listOf(Track("content://test/episode", Uri.parse("content://test/episode"), "Episode"))
        next = CompletableDeferred(episodes)
        vm.onFolderSelected(other)
        waitUntil { vm.state.value.tracks == episodes }
        // The saved folder and its cache are untouched, ready for the next launch.
        assertEquals(folder, LibraryPreferences(app).folderUri)
        assertEquals(tracks, cachedTracks())
    }

    @Test
    fun aSortChosenWhileAScanReportsProgressShowsBeforeTheScanEnds() {
        // Big enough that sorting takes far longer than the gap between progress reports.
        val many = (0 until 40_000).map { n ->
            Track("content://test/m$n", Uri.parse("content://test/m$n"), "Song %05d".format(n), path = "a/$n.mp3")
        }
        runBlocking { TrackCache(app).save(folder, "Music", many) }
        val scanning = CompletableDeferred<List<Track>>()
        val reporting = object : TrackSource {
            override suspend fun loadTracks(previous: List<Track>, onProgress: (ScanProgress) -> Unit): List<Track> {
                val reporter = Thread {
                    var done = 0
                    while (!scanning.isCompleted) {
                        onProgress(ScanProgress(++done, 1_000_000))
                        Thread.sleep(2)
                    }
                }.apply { start() }
                return scanning.await().also { reporter.join() }
            }

            override suspend fun name() = "Music"
        }
        LibraryPreferences(app).folderUri = folder
        val vm = LibraryViewModel(app) { reporting }
        try {
            waitUntil { vm.state.value.tracks.size == many.size && vm.state.value.scanProgress != null }
            vm.setSongSort(SortOrder(SongSortKey.Title, reversed = true))
            // Ten seconds of progress reports, or until the new order shows.
            for (attempt in 0 until 1_000) {
                shadowOf(Looper.getMainLooper()).idle()
                if (vm.state.value.tracks.firstOrNull() == many.last()) break
                Thread.sleep(10)
            }
            assertEquals(many.last(), vm.state.value.tracks.first())
            assertTrue("still scanning", !scanning.isCompleted)
        } finally {
            scanning.complete(many)
        }
    }

    @Test
    fun songsAlbumsAndArtistsFollowTheChosenSortOrdersWhichAreRemembered() {
        fun song(n: Int, title: String, artist: String, album: String, year: Int) =
            Track("content://test/s$n", Uri.parse("content://test/s$n"), title, artist, album, year = year, path = "$album/$n.mp3")
        val songs = listOf(
            song(1, "Bravo", "Zed", "Late", 2020),
            song(2, "Alpha", "Amy", "Early", 1999),
            song(3, "Charlie", "Amy", "Middle", 2010),
        )
        val vm = viewModel()
        next.complete(songs)
        waitUntil { vm.state.value.tracks.size == 3 }
        with(vm.state.value) {
            assertEquals(listOf("Alpha", "Bravo", "Charlie"), tracks.map { it.title })
            assertEquals(listOf("Early", "Late", "Middle"), albums.map { it.title })
            assertEquals(listOf("Amy", "Zed"), artists.map { it.name })
            assertEquals(3, library.tracks.size)
        }

        vm.setSongSort(SortOrder(SongSortKey.Year, reversed = true))
        vm.setAlbumSort(SortOrder(AlbumSortKey.Year))
        vm.setArtistSort(SortOrder(ArtistSortKey.SongCount, reversed = true))
        // Each order may show on its own before the next one is applied: wait for all three.
        waitUntil {
            with(vm.state.value) {
                songSort.key == SongSortKey.Year && albumSort.key == AlbumSortKey.Year && artistSort.key == ArtistSortKey.SongCount
            }
        }
        with(vm.state.value) {
            assertEquals(listOf("Bravo", "Charlie", "Alpha"), tracks.map { it.title })
            assertEquals(listOf("Early", "Middle", "Late"), albums.map { it.title })
            assertEquals(listOf("Amy", "Zed"), artists.map { it.name })
        }

        // A new view model (e.g. after the app restarts) starts with the same orders.
        val restarted = LibraryViewModel(app) { source }
        with(restarted.state.value) {
            assertEquals(SortOrder(SongSortKey.Year, reversed = true), songSort)
            assertEquals(SortOrder(AlbumSortKey.Year), albumSort)
            assertEquals(SortOrder(ArtistSortKey.SongCount, reversed = true), artistSort)
        }
    }

    @Test
    fun aRescanStartsFromWhatIsShownAndAnUnchangedLibraryIsNotSavedAgain() {
        runBlocking { TrackCache(app).save(folder, "Music", tracks) }
        next.complete(tracks)
        val vm = viewModel()
        waitUntil { !vm.state.value.isRefreshing && vm.state.value.tracks == tracks }
        // The launch scan was handed the cached songs, so it could skip unchanged files.
        assertEquals(listOf(tracks), previousScans)
        // Nothing changed, so the cache wasn't rewritten.
        val cacheFile = File(app.filesDir, "library_cache.json")
        cacheFile.delete()
        vm.rescan()
        waitUntil { previousScans.size == 2 && !vm.state.value.isRefreshing }
        assertFalse(cacheFile.exists())

        // A changed library is saved.
        next = CompletableDeferred(tracks.take(2))
        vm.rescan()
        waitUntil { cachedTracks() == tracks.take(2) }
        assertEquals(tracks, previousScans.last())
    }
}
