package com.pbm.player.data

import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.provider.MediaStore
import com.pbm.player.testing.FakeDocuments
import com.pbm.player.testing.waitUntil
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContentResolver

/** What a folder tells while it is watched, with a storage provider that announces changes like Android's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class FolderWatchTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val source = FolderTrackSource(context, FakeDocuments.treeUri("root"))

    /** Unconfined: a change is counted before the call that announced it returns. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val told = AtomicInteger()

    @Before
    fun setUp() {
        FakeDocuments.reset()
        FakeDocuments.install()
        FakeDocuments.dir("root", "Music", "Album" to MIME_TYPE_DIR, "a.mp3" to MP3)
        FakeDocuments.dir("root/Album", "Album", "Disc 2" to MIME_TYPE_DIR, "b.mp3" to MP3)
        FakeDocuments.dir("root/Album/Disc 2", "Disc 2", "c.mp3" to MP3)
    }

    @After
    fun tearDown() = scope.cancel()

    private fun scan() = runBlocking { source.loadTracks() }
    private fun watch() = scope.launch { source.changes().collect { told.incrementAndGet() } }
    private fun watches(vararg folders: String) = waitUntil(state = FakeDocuments::watched) { FakeDocuments.watched.sorted() == folders.sorted() }

    /** How often something was told while [change] ran. */
    private fun toldBy(change: () -> Unit): Int {
        val before = told.get()
        change()
        return told.get() - before
    }

    @Test
    fun aChangeInAnyFolderIsTold() {
        scan()
        watch()
        watches("root", "root/Album", "root/Album/Disc 2")
        assertEquals("nothing has changed yet", 0, told.get())
        assertEquals(1, toldBy { FakeDocuments.arrives("root", "new.mp3", MP3) })
        assertEquals(1, toldBy { FakeDocuments.arrives("root/Album/Disc 2", "new.mp3", MP3) })
        assertEquals("a copy has ended", 1, toldBy { FakeDocuments.changed("root/Album") })
    }

    @Test
    fun watchingBeginsWithTheFirstScanAndFollowsTheFolders() {
        watch()
        scan()
        watches("root", "root/Album", "root/Album/Disc 2")

        FakeDocuments.dir("root", "Music", "Other" to MIME_TYPE_DIR, "a.mp3" to MP3)
        FakeDocuments.dir("root/Other", "Other", "d.mp3" to MP3)
        scan()
        watches("root", "root/Other")
        assertEquals(1, toldBy { FakeDocuments.arrives("root/Other", "e.mp3", MP3) })
    }

    /** Between the scan's look at a folder and the watch, which can be a while with many folders. */
    @Test
    fun whatArrivedBeforeTheWatchBeganIsTold() {
        scan()
        FakeDocuments.arrives("root/Album", "late.mp3", MP3)
        assertEquals(0, told.get())
        watch()
        watches("root", "root/Album", "root/Album/Disc 2")
        waitUntil { told.get() == 1 }
    }

    @Test
    fun nothingStaysOpenWhenNobodyWatches() {
        scan()
        assertEquals("a scan closes its listings", emptyList<String>(), FakeDocuments.openListings)
        val watch = watch()
        watches("root", "root/Album", "root/Album/Disc 2")
        watch.cancel()
        waitUntil(state = FakeDocuments::openListings) { FakeDocuments.openListings.isEmpty() }
        assertEquals(0, toldBy { FakeDocuments.arrives("root", "new.mp3", MP3) })
    }

    @Test
    fun aFolderThatCannotBeWatchedIsTriedAgainAfterTheNextScan() {
        scan()
        FakeDocuments.failing += "root/Album"
        FakeDocuments.offline += "root/Album/Disc 2"
        watch()
        watches("root")
        FakeDocuments.failing.clear()
        FakeDocuments.offline.clear()
        scan()
        watches("root", "root/Album", "root/Album/Disc 2")
    }

    /** Android refuses the connection when the last access to anything of the provider was taken away. */
    @Test
    @Config(shadows = [NoAccess::class])
    fun withoutAnyAccessThereIsNothingToWatch() {
        val watch = scope.launch { FolderWatch(context, FakeDocuments.treeUri("root")).changes(MutableStateFlow(mapOf("root" to 2))).collect {} }
        Thread.sleep(100)
        assertTrue("it ended, or brought the app down", watch.isActive)
        assertEquals(emptyList<String>(), FakeDocuments.openListings)
    }

    @Implements(ContentResolver::class)
    class NoAccess : ShadowContentResolver() {
        @Implementation
        override fun acquireUnstableContentProviderClient(uri: Uri): ContentProviderClient = throw SecurityException("Permission Denial: opening provider")
    }

    @Test
    fun aHugeLibraryIsWatchedFromTheTop() {
        val folders = List(FolderWatch.MAX_FOLDERS + 200) { "Album ${it.toString().padStart(4, '0')}" }
        FakeDocuments.dir("root", "Music", *folders.map { it to MIME_TYPE_DIR }.toTypedArray())
        folders.forEach { FakeDocuments.dir("root/$it", it, "song.mp3" to MP3) }
        assertEquals(folders.size, scan().size)
        watch()
        waitUntil { FakeDocuments.watched.size == FolderWatch.MAX_FOLDERS }
        assertEquals("root", FakeDocuments.watched.first())
        // A new album is a change at the top.
        assertEquals(1, toldBy { FakeDocuments.arrives("root", "New album", MIME_TYPE_DIR) })
    }

    /** Songs copied over USB reach the phone's media index, but not the storage provider. */
    @Test
    fun theMediaIndexTellsOfSongsOnThePhone() {
        val song = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "7")
        fun notify() = context.contentResolver.notifyChange(song, null)
        val onThePhone = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
        val watch = scope.launch { FolderWatch(context, onThePhone).changes(emptyFlow()).collect { told.incrementAndGet() } }
        assertEquals(1, toldBy(::notify))
        assertEquals("a photo", 0, toldBy { context.contentResolver.notifyChange(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null) })
        watch.cancel()
        waitUntil { watch.isCompleted }
        assertEquals(0, toldBy(::notify))

        // A cloud drive has nothing to do with it.
        scope.launch { FolderWatch(context, FakeDocuments.treeUri("root")).changes(MutableStateFlow(mapOf("root" to 2))).collect { told.incrementAndGet() } }
        watches("root")
        assertEquals(0, toldBy(::notify))
    }

    private companion object {
        const val MP3 = "audio/mpeg"
    }
}
