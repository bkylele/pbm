package com.pbm.player.ui.library

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.TrackSource
import com.pbm.player.data.medianMs
import com.pbm.player.data.realisticLibrary
import com.pbm.player.data.sortSongs
import com.pbm.player.data.withDatesAddedFrom
import java.io.File
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What [LibraryViewModel] works out off the main thread, for a library the size of a real one:
 * the step after a scan, and the alphabet rails that come with the sorted lists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryBackgroundWorkTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val folder = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
    private val songs = realisticLibrary(3_000)

    @Before
    fun setUp() {
        app.getSharedPreferences("library", Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "library_cache.json").delete()
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met in time")
    }

    private fun scannedViewModel(scanned: List<Track>): LibraryViewModel {
        val source = object : TrackSource {
            override suspend fun loadTracks(previous: List<Track>, onProgress: (ScanProgress) -> Unit) = scanned
        }
        LibraryPreferences(app).folderUri = folder
        val vm = LibraryViewModel(app) { source }
        waitUntil { vm.state.value.tracks.size == songs.size && !vm.state.value.isLoading }
        return vm
    }

    @Test
    fun theScannedSongsAreCheckedOffTheMainThread() {
        // Removing duplicates goes through every scanned song, so the threads that read them
        // are the threads that did it.
        val readers = Collections.synchronizedSet(HashSet<Thread>())
        val scanned = object : AbstractList<Track>() {
            override val size get() = songs.size
            override fun get(index: Int): Track {
                readers += Thread.currentThread()
                return songs[index]
            }
        }
        scannedViewModel(scanned)
        assertTrue(readers.isNotEmpty())
        assertFalse("the main thread went through the scanned songs", Looper.getMainLooper().thread in readers)
    }

    @Test
    fun theStateCarriesTheAlphabetRailOfEachSortedList() {
        val vm = scannedViewModel(songs)
        fun assertRailsMatchTheLists() {
            val state = vm.state.value
            val library = state.library
            assertSame(state.tracks, state.songSections.items)
            assertSame(state.albums, state.albumSections.items)
            assertSame(state.artists, state.artistSections.items)
            assertEquals(songSections(library, state.tracks, state.songSort.key).starts, state.songSections.starts)
            assertEquals(albumSections(library, state.albums, state.albumSort.key).starts, state.albumSections.starts)
            assertEquals(artistSections(library, state.artists, state.artistSort.key).starts, state.artistSections.starts)
        }
        assertRailsMatchTheLists()
        assertTrue(vm.state.value.songSections.starts.size > 10)

        vm.setSongSort(SortOrder(SongSortKey.Artist, reversed = true))
        vm.setAlbumSort(SortOrder(AlbumSortKey.Artist))
        vm.setArtistSort(SortOrder(ArtistSortKey.Name, reversed = true))
        waitUntil { vm.state.value.artistSections.items === vm.state.value.artists && vm.state.value.artistSort.reversed }
        assertRailsMatchTheLists()
        // Reversed: the last letter comes first, right after the header.
        val reversed = vm.state.value.songSections.starts
        assertEquals(1, reversed[reversed.keys.filter { it != "#" }.max()])
    }

    /**
     * Prints what used to cost the main thread: the view model's step after a launch rescan
     * (nothing changed), and the songs' alphabet rail, which the screen worked out each time it
     * showed the Songs tab.
     */
    @Test
    fun measureTheWorkMovedOffTheMainThread() {
        val rescanned = songs.map { it }
        lateinit var result: List<Track>
        val start = System.nanoTime()
        result = rescanned.distinctBy { it.id }.withDatesAddedFrom(songs, nowMs = 0L)
        val first = (System.nanoTime() - start) / 1e6
        val warm = medianMs { result = rescanned.distinctBy { it.id }.withDatesAddedFrom(songs, nowMs = 0L) }
        println("View model step after scanning 3,000 songs: dedupe + dates %.1f ms the first time, %.1f ms warmed up".format(first, warm))
        assertEquals(songs, result)

        for (count in listOf(3_000, 10_000)) {
            val library = MusicLibrary(realisticLibrary(count))
            val report = SongSortKey.entries.filter { it != SongSortKey.DateAdded && it != SongSortKey.Year }.joinToString("; ") { key ->
                val sorted = sortSongs(library.tracks, SortOrder(key), library.artistNames, library.titleSortPrefixes)
                "by ${key.name.lowercase()} %.1f ms".format(medianMs { songSections(library, sorted, key) })
            }
            println("Songs alphabet rail of $count songs: $report")
        }
    }
}
