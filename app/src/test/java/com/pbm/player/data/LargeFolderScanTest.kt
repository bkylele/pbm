package com.pbm.player.data

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.pbm.player.testing.FakeDocuments
import java.lang.management.ManagementFactory
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * [FolderTrackSource] on a folder the size of a real library: 3,000 songs in 300 album folders,
 * each with a cover image. The view model calls it from the main thread at every launch, with
 * the cached songs as the previous scan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LargeFolderScanTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val tree: Uri = FakeDocuments.treeUri("root")

    @Before
    fun setUp() {
        FakeDocuments.reset()
        val artists = List(30) { "Artist $it" }
        FakeDocuments.dir("root", "Music", *artists.map { it to DIR }.toTypedArray())
        for (artist in artists) {
            val albums = List(10) { "Album $it" }
            FakeDocuments.dir("root/$artist", artist, *albums.map { it to DIR }.toTypedArray())
            for (album in albums) {
                val songs = List(SONGS_PER_ALBUM) { "${(it + 1).toString().padStart(2, '0')} song.mp3" }
                FakeDocuments.dir("root/$artist/$album", album, *(songs.map { it to MP3 } + ("cover.jpg" to "image/jpeg")).toTypedArray())
                songs.forEachIndexed { index, song ->
                    // A known time and size: a rescan keeps the song instead of reading it again.
                    FakeDocuments.modified("root/$artist/$album/$song", 1_000L + index)
                    FakeDocuments.size("root/$artist/$album/$song", 5_000L + index)
                }
            }
        }
        FakeDocuments.install()
    }

    private fun load(previous: List<Track> = emptyList()) =
        runBlocking { FolderTrackSource(context, tree).loadTracks(previous) }

    @Test
    fun matchingTheFilesToThePreviousScanStaysOffTheCallingThread() {
        assertTrue("Robolectric runs tests on the main thread", Looper.getMainLooper().isCurrentThread)
        val first = load()
        assertEquals(3_000, first.size)
        // Matching goes through every previous song, so the threads that read them are the
        // threads that did the matching.
        val readers = Collections.synchronizedSet(HashSet<Thread>())
        val previous = object : AbstractList<Track>() {
            override val size get() = first.size
            override fun get(index: Int): Track {
                readers += Thread.currentThread()
                return first[index]
            }
        }
        val second = load(previous)
        assertTrue(readers.isNotEmpty())
        assertFalse("the main thread matched the files", Thread.currentThread() in readers)
        first.zip(second).forEach { (a, b) -> assertSame(a, b) }
    }

    @Test
    fun songsOfOneFolderShareOneCoverUri() {
        val first = load()
        for (folder in first.groupBy { it.folder }.values) {
            val cover = DocumentsContract.buildDocumentUriUsingTree(tree, "root/${folder.first().folder}/cover.jpg")
            assertEquals(cover, folder.first().artworkUri)
            folder.forEach { assertSame(folder.first().artworkUri, it.artworkUri) }
        }
        // A rescan that finds a new cover gives the kept songs the folder's one new uri too.
        FakeDocuments.dir(
            "root/Artist 0/Album 0", "Album 0",
            *(List(SONGS_PER_ALBUM) { "${(it + 1).toString().padStart(2, '0')} song.mp3" to MP3 } + ("folder.png" to "image/png")).toTypedArray(),
        )
        val kept = load(first).filter { it.folder == "Artist 0/Album 0" }
        assertEquals(DocumentsContract.buildDocumentUriUsingTree(tree, "root/Artist 0/Album 0/folder.png"), kept.first().artworkUri)
        kept.forEach { assertSame(kept.first().artworkUri, it.artworkUri) }
    }

    /**
     * Prints how long a launch rescan (nothing changed) keeps the calling thread busy: CPU time of
     * the thread that called [FolderTrackSource.loadTracks], against the whole call.
     */
    @Test
    fun aLaunchRescanBarelyUsesTheCallingThread() {
        val first = load()
        val threads = ManagementFactory.getThreadMXBean()
        val callerCpu = ArrayList<Double>()
        val wall = ArrayList<Double>()
        repeat(15) {
            val cpuStart = threads.currentThreadCpuTime
            val start = System.nanoTime()
            val again = load(first)
            wall += (System.nanoTime() - start) / 1e6
            callerCpu += (threads.currentThreadCpuTime - cpuStart) / 1e6
            assertEquals(first.size, again.size)
        }
        // A launch runs this once, before the JIT has warmed up: the first run is the realistic
        // one; the median of the last ten shows the steady cost.
        val caller = callerCpu.drop(5).sorted()[5]
        val total = wall.drop(5).sorted()[5]
        println(
            "Launch rescan of 3,000 unchanged songs: calling thread busy %.1f ms (CPU) of %.1f ms the first time; %.1f ms of %.1f ms warmed up"
                .format(callerCpu.first(), wall.first(), caller, total),
        )
        // Compared with the whole call, so that it holds on a slow machine and still means something on a fast one.
        assertTrue("the calling thread was busy for $caller ms of $total ms", caller < total / 20)
    }

    private companion object {
        const val MP3 = "audio/mpeg"
        const val DIR = Document.MIME_TYPE_DIR
        const val SONGS_PER_ALBUM = 10
    }
}
