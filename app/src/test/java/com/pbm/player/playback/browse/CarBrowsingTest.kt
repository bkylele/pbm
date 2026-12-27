package com.pbm.player.playback.browse

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.browse.MediaBrowser as PlatformMediaBrowser
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.service.media.MediaBrowserService
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.PbmApplication
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.data.key
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.QueueCommands
import com.pbm.player.playback.SessionCallback
import com.pbm.player.playback.contextEntryId
import com.pbm.player.testing.ClockSpeedSpeaker
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import java.io.File
import java.io.FileNotFoundException
import java.time.Duration
import java.util.Timer
import kotlin.concurrent.schedule
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real service, browsed and played from the way a car does it. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [ClockSpeedSpeaker::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarBrowsingTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val app = context as PbmApplication
    private lateinit var service: ServiceController<PlaybackService>
    private var browser: ListenableFuture<MediaBrowser>? = null
    private val heard = mutableListOf<String>()

    private val tracks = List(6) { n ->
        val file = silentSong(File(context.cacheDir, "car$n.wav"))
        Track("$n", Uri.fromFile(file), "Song $n", "Artist", "Album ${n / 3}", 4_000, albumArtist = "Artist", trackNumber = n % 3 + 1)
    }

    @Before
    fun setUp() {
        listOf("library_cache.json", "queue.json", "favorites.json").forEach { File(context.filesDir, it).delete() }
        listOf("library", "playback", "settings").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        service = startBindablePlaybackService(context)
    }

    @After
    fun tearDown() {
        browser?.let(MediaBrowser::releaseFuture)
        service.destroy()
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (condition()) return
            Thread.sleep(5)
        }
        throw AssertionError("condition not met in time")
    }

    private fun <T> ListenableFuture<T>.await(): T {
        waitUntil { isDone }
        return get()
    }

    private fun connect(): MediaBrowser {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val listener = object : MediaBrowser.Listener {
            override fun onChildrenChanged(browser: MediaBrowser, parentId: String, itemCount: Int, params: LibraryParams?) {
                heard += parentId
            }
        }
        return MediaBrowser.Builder(context, token).setListener(listener).buildAsync().also { browser = it }.await()
    }

    private fun MediaBrowser.children(id: String): List<MediaItem> = getChildren(id, 0, Int.MAX_VALUE, null).await().value!!
    private fun MediaBrowser.titles() = List(mediaItemCount) { getMediaItemAt(it).mediaMetadata.title.toString() }

    @Test
    fun browsesToAnAlbumAndPlaysItFromASong() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        val root = browser.getLibraryRoot(null).await().value!!
        assertEquals(BrowseTree.TABS, browser.children(root.mediaId).map { it.mediaId })
        val album = browser.children("albums").last()
        val song = browser.children(album.mediaId)[1]
        assertEquals("Song 4", song.mediaMetadata.title)

        browser.shuffleModeEnabled = false
        browser.setMediaItem(song)
        browser.prepare()
        browser.play()
        waitUntil { browser.isPlaying }
        assertEquals(listOf("Song 3", "Song 4", "Song 5"), browser.titles())
        assertEquals(1, browser.currentMediaItemIndex)
        assertEquals("Album 1", app.playbackContextName.value)
        // Real songs of the app's: they can be saved, hearted and moved in the queue.
        assertEquals("4", browser.currentMediaItem?.mediaId)
        assertTrue(browser.currentMediaItem?.contextEntryId != null)
    }

    /**
     * Cars don't use Media3 but Android's own browser. Media3 answers its first question while the
     * main thread waits, so an answer that needs the main thread froze the app.
     */
    @Test
    fun androidsOwnBrowserConnectsWithoutFreezingTheApp() {
        app.library.show(MusicLibrary(tracks))
        val component = ComponentName(context, PlaybackService::class.java)
        val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setComponent(component)
        shadowOf(context).setComponentNameAndServiceForBindService(component, service.get().onBind(intent))
        var connected = false
        val children = mutableListOf<String?>()
        lateinit var browser: PlatformMediaBrowser
        browser = PlatformMediaBrowser(context, component, object : PlatformMediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                connected = true
                browser.subscribe(browser.root, object : PlatformMediaBrowser.SubscriptionCallback() {
                    override fun onChildrenLoaded(parentId: String, items: MutableList<PlatformMediaBrowser.MediaItem>) {
                        children += items.map { it.mediaId }
                    }
                })
            }
        }, null)
        val main = Thread.currentThread()
        var froze = false
        val watchdog = Timer().apply { schedule(10_000) { froze = true; main.interrupt() } }
        try {
            browser.connect()
            waitUntil { froze || children.isNotEmpty() }
        } finally {
            watchdog.cancel()
        }
        assertFalse("the main thread waited for itself", froze)
        assertTrue(connected)
        assertEquals(BrowseTree.TABS, children)
        browser.disconnect()
    }

    @Test
    fun aPickedSongKeepsTheShuffleSetting() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        for (shuffle in listOf(true, false)) {
            browser.shuffleModeEnabled = shuffle
            browser.setMediaItem(browser.children("songs").first { it.mediaMetadata.title == "Song ${if (shuffle) 2 else 3}" })
            browser.prepare()
            browser.play()
            waitUntil { browser.currentMediaItem?.mediaId == if (shuffle) "2" else "3" }
            assertEquals(shuffle, browser.shuffleModeEnabled)
        }
    }

    @Test
    fun shufflesEverythingAndKeepsSongsTheUserQueued() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        browser.sendCustomCommand(QueueCommands.add, QueueCommands.addArgs(listOf(tracks[0]), atFront = false)).await()
        browser.sendCustomCommand(QueueCommands.add, QueueCommands.addArgs(listOf(tracks[5]), atFront = false)).await()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("clear_queue_on_shuffle_play", false).commit()

        browser.setMediaItem(browser.children("songs").first { it.mediaId == "shuffle:songs" })
        browser.prepare()
        browser.play()
        waitUntil { browser.isPlaying && browser.mediaItemCount == 7 }
        assertTrue(browser.shuffleModeEnabled)
        browser.seekToNextMediaItem()
        waitUntil { browser.currentMediaItem?.mediaId == "5" && browser.mediaItemCount == 7 }
    }

    @Test
    fun playsWhatAnAssistantAsksFor() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        val said = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("album 1").build()).build()
        browser.shuffleModeEnabled = true
        browser.setMediaItem(said)
        browser.prepare()
        browser.play()
        waitUntil { browser.isPlaying }
        assertEquals(listOf("Song 3", "Song 4", "Song 5"), browser.titles())
        // An album asked for by name plays in order, like the app's Play button.
        waitUntil { !browser.shuffleModeEnabled }
        assertEquals(0, browser.currentMediaItemIndex)

        // Something PBM doesn't have leaves the music alone.
        browser.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("zzz").build()).build())
        waitUntil { browser.mediaItemCount == 3 }
        assertEquals(listOf("Song 3", "Song 4", "Song 5"), browser.titles())
    }

    @Test
    fun searches() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        assertEquals(LibraryResult.RESULT_SUCCESS, browser.search("song 2", null).await().resultCode)
        assertEquals(listOf("Song 2"), browser.getSearchResult("song 2", 0, 50, null).await().value!!.map { it.mediaMetadata.title })
        assertEquals(listOf("Song 1", "Song 2"), browser.getSearchResult("song", 1, 1, null).await().value!!.map { it.mediaMetadata.title } +
            browser.getSearchResult("song", 2, 1, null).await().value!!.map { it.mediaMetadata.title })
    }

    @Test
    fun withoutTheAppOnScreenTheLastScanIsShown() {
        val folder = Uri.parse("content://docs/tree/music")
        LibraryPreferences(context).folderUri = folder
        runBlocking { TrackCache(context).save(folder, "Music", tracks) }
        assertEquals(7, connect().children("songs").size)
    }

    @Test
    fun hearsOfNewFavorites() {
        app.library.show(MusicLibrary(tracks))
        val browser = connect()
        assertEquals(0, browser.children("favorites").size)
        assertEquals(LibraryResult.RESULT_SUCCESS, browser.subscribe("favorites", null).await().resultCode)
        waitUntil { heard.isNotEmpty() }
        heard.clear()
        app.favorites.set(listOf(tracks[2]), true)
        waitUntil { "favorites" in heard }
        assertEquals(listOf("Shuffle", "Song 2"), browser.children("favorites").map { it.mediaMetadata.title })
    }

    @Test
    fun onlyCarsAndTrustedAppsSeeTheLibraryAndTheQueue() {
        fun connected(packageName: String, trusted: Boolean): MediaSession.ConnectionResult {
            val uid = Process.myUid() + if (packageName == context.packageName) 0 else 1
            val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(packageName, 1, uid, 0, 0, trusted, Bundle.EMPTY, true)
            val session = service.get().onGetSession(controller)!!
            val callback = SessionCallback(context, MainScope(), app.browsing, checkNotNull(service.get().manualQueue)) {}
            val result = callback.onConnect(session, controller)
            // Media3 asks the second one when the first gives its default answer.
            return if (result.availableSessionCommands.commands.isEmpty() && trusted) callback.onConnectAsync(session, controller).get() else result
        }
        val browse = SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN
        val car = connected("com.google.android.projection.gearhead", trusted = false)
        assertTrue(car.availableSessionCommands.contains(browse))
        assertTrue(car.availablePlayerCommands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertTrue(connected("com.google.android.googlequicksearchbox", trusted = true).availableSessionCommands.contains(browse))
        val stranger = connected("com.example.stranger", trusted = false)
        assertFalse(stranger.availableSessionCommands.contains(browse))
        assertFalse(stranger.availablePlayerCommands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertFalse(stranger.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        assertFalse(stranger.availablePlayerCommands.contains(Player.COMMAND_GET_TIMELINE)) // The queue.
        assertFalse(QueueCommands.all.any { car.availableSessionCommands.contains(it) || stranger.availableSessionCommands.contains(it) })
        assertTrue(connected(context.packageName, trusted = true).availableSessionCommands.commands.containsAll(QueueCommands.all))
    }

    @Test
    fun handsOutCovers() {
        val picture = File(context.cacheDir, "cover.png")
        picture.outputStream().use { Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val covered = tracks[0].copy(artworkUri = Uri.fromFile(picture))
        app.library.show(MusicLibrary(listOf(covered, tracks[1])))
        val uri = ArtworkProvider.uriFor(context, covered.key)
        val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
            // The picture is written while it is being read.
            waitUntil { input.available() > 500 }
            Thread.sleep(100)
            input.readBytes()
        }
        val cover = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(512, cover.width)
        assertEquals(255f, Color.red(cover.getPixel(200, 200)).toFloat(), 8f)
        assertThrows(FileNotFoundException::class.java) { context.contentResolver.openInputStream(ArtworkProvider.uriFor(context, tracks[1].key)) }
        assertThrows(FileNotFoundException::class.java) { context.contentResolver.openInputStream(ArtworkProvider.uriFor(context, "../../databases")) }
    }
}
