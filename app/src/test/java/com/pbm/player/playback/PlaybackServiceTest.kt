package com.pbm.player.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.pbm.player.PbmApplication
import com.pbm.player.data.Track
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import com.pbm.player.testing.silentSong
import com.pbm.player.ui.settings.SettingsPreferences
import com.pbm.player.ui.settings.SettingsState
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Runs the real [PlaybackService] (and its ExoPlayer) under Robolectric; nothing is played. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackServiceTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private var controller: ServiceController<PlaybackService>? = null

    private val tracks = (0 until 5).map { n ->
        Track("content://test/song$n", Uri.parse("content://test/song$n"), "Song $n", "Artist", null, 180_000)
    }

    @Before
    fun setUp() {
        File(context.filesDir, "queue.json").delete()
        context.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        controller?.destroy()
    }

    /**
     * Creates the service. With [runPendingWork] false, nothing queued on the main thread (such
     * as the end of the queue restore) runs until the test idles the main looper itself.
     */
    private fun startService(runPendingWork: Boolean = true): Player {
        controller = Robolectric.buildService(PlaybackService::class.java).apply {
            if (runPendingWork) create() else get().onCreate()
        }
        val testController = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            context.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true,
        )
        return controller!!.get().onGetSession(testController)!!.player
    }

    /** Lets background file work and main-thread callbacks run until [condition] holds. */
    private fun waitUntil(condition: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met in time")
    }

    @Test
    fun restoresTheSavedQueuePausedWhereItWas() {
        QueueStore(context).apply {
            saveTracks(tracks)
            savePosition(tracks[3].id, index = 3, positionMs = 42_000, modes = QueueStore.Modes(shuffle = true, repeatMode = Player.REPEAT_MODE_ALL))
        }
        val player = startService()
        waitUntil { player.mediaItemCount == tracks.size }
        assertEquals(3, player.currentMediaItemIndex)
        assertEquals(tracks[3].id, player.currentMediaItem?.mediaId)
        assertEquals(42_000L, player.currentPosition)
        assertTrue(player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun restoringAMovedHistoryEntryKeepsItsQueuedOccurrenceOnly() {
        val moved = HistoryVisit("history:moved", "context:old", tracks[1])
        val kept = HistoryVisit("history:kept", "context:older", tracks[2])
        QueueStore(context).apply {
            // The playlist commit survived, but the history commit did not.
            saveTracks(tracks.take(2), entryIds = mapOf(1 to moved.entryId))
            saveHistory(listOf(kept, moved))
        }

        val player = startService()
        waitUntil { player.mediaItemCount == 2 }

        assertEquals(moved.entryId, player.getMediaItemAt(1).queueEntryId)
        assertEquals(listOf(kept), (context as PbmApplication).playbackHistory.visits.value)
    }

    @Test
    fun followsTheSoundSettingsWhilePlaying() {
        val settings = SettingsPreferences(context)
        try {
            val songs = (1..3).map { n ->
                val file = silentSong(File(context.cacheDir, "sound$n.wav"), durationSeconds = 10)
                Track("sound$n", Uri.fromFile(file), "Song $n", "Artist", "Album", 10_000, trackNumber = if (n == 3) 9 else n)
            }
            val player = startService()
            player.setMediaItems(songs.map { it.toMediaItem() })
            player.prepare()
            waitUntil { player.duration == 10_000L }
            val sound = controller!!.get().sound
            assertEquals(null, sound.plan)

            settings.write(settings.read().copy(sound = SoundSettings(crossfadeSeconds = 3, leveling = VolumeLeveling.Album)))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(VolumeLeveling.Album, sound.settings.leveling)
            // The next song continues the album.
            assertEquals(null, checkNotNull(sound.plan).toUid)
            player.seekToNextMediaItem()
            waitUntil { sound.plan?.toUid != null }
            assertEquals(3_000_000L, sound.plan?.fadeUs)

            // Both songs use the session that other apps' equalizers were told about.
            assertEquals((context as PbmApplication).audioSessionId, player.audioSessionId)
        } finally {
            settings.write(SettingsState())
        }
    }

    @Test
    fun continuesTheSavedShuffleOrder() {
        val order = listOf(3, 0, 4, 1, 2)
        QueueStore(context).apply {
            saveTracks(tracks, order)
            savePosition(tracks[4].id, index = 4, positionMs = 0, modes = QueueStore.Modes(shuffle = true))
        }
        val player = startService()
        waitUntil { player.mediaItemCount == tracks.size }
        val timeline = player.currentTimeline
        val restored = generateSequence(timeline.getFirstWindowIndex(true)) { i ->
            timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true).takeIf { it != androidx.media3.common.C.INDEX_UNSET }
        }.toList()
        assertEquals(order, restored)
        assertEquals(4, player.currentMediaItemIndex)
        // Songs 3 and 0 were already played in this shuffle; next come 1 and 2.
        assertEquals(1, timeline.getNextWindowIndex(4, Player.REPEAT_MODE_OFF, true))
    }

    @Test
    fun skipsTheRestoreWhenTheUserActedFirst() {
        QueueStore(context).apply {
            saveTracks(tracks)
            savePosition(tracks[1].id, index = 1, positionMs = 0)
        }
        val player = startService(runPendingWork = false)
        // The restore finishes on the main thread, which hasn't run yet: act before it does.
        player.repeatMode = Player.REPEAT_MODE_ONE
        repeat(50) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(0, player.mediaItemCount)
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
    }

    @Test
    fun restoringAnUnchangedQueueDoesNotRewriteIt() {
        val library = List(3_000) { n -> Track("content://test/library$n", Uri.parse("content://test/library$n"), "Song $n") }
        val store = QueueStore(context)
        val order = library.indices.reversed().toList()
        store.saveTracks(library, order, contextEntryIds = library.indices.associateWith { "context-$it" })
        store.savePosition(
            library[7].id, index = 7, positionMs = 0, modes = QueueStore.Modes(shuffle = true), entryId = "context-7",
        )
        // A rewrite of the file would drop this mark.
        val file = File(context.filesDir, "queue.json")
        file.writeText(JSONObject(file.readText()).put("mark", true).toString())

        val player = startService()
        waitUntil { player.mediaItemCount == library.size }
        fileWorkDone()

        assertTrue("The unchanged queue file was rewritten", JSONObject(file.readText()).has("mark"))
        assertEquals(7, player.currentMediaItemIndex)
        player.moveMediaItem(0, 1)
        waitUntil { store.load()?.tracks?.take(2) == listOf(library[1], library[0]) }
    }

    /** Between two runs of the app, only what is on disk is left. */
    private fun restartWithNothingInMemory(): Player {
        controller!!.destroy()
        fileWorkDone()
        (context as PbmApplication).playbackContextName.value = null
        return startService()
    }

    private fun fileWorkDone() = runBlocking { (context as PbmApplication).playbackFiles.launch { }.join() }

    @Test
    fun aRestoredQueueStillSaysWhereItsSongsAreFrom() {
        val name = (context as PbmApplication).playbackContextName
        name.value = "Parachutes"
        startService().setMediaItems(tracks.map { it.toMediaItem() }, 2, 0L)
        shadowOf(Looper.getMainLooper()).idle()

        val player = restartWithNothingInMemory()
        waitUntil { player.mediaItemCount == tracks.size }
        assertEquals("Parachutes", name.value)

        // Dismissing the player leaves nothing that the name could belong to.
        player.clearMediaItems()
        shadowOf(Looper.getMainLooper()).idle()
        restartWithNothingInMemory()
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(null, name.value)
    }

    @Test
    fun shuffleAndRepeatAreRememberedWithoutAQueue() {
        val player = startService()
        player.setMediaItems(tracks.map { it.toMediaItem() })
        player.clearMediaItems()
        player.shuffleModeEnabled = true
        player.repeatMode = Player.REPEAT_MODE_ALL
        shadowOf(Looper.getMainLooper()).idle()

        val next = restartWithNothingInMemory()
        waitUntil { next.shuffleModeEnabled }
        assertEquals(Player.REPEAT_MODE_ALL, next.repeatMode)
        assertEquals(0, next.mediaItemCount)
    }

    @Test
    fun startsEmptyWithoutASavedQueue() {
        val player = startService()
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(0, player.mediaItemCount)
    }

    @Test
    fun savesTheShuffleOrderStartingAtTheChosenSong() {
        val player = startService()
        player.shuffleModeEnabled = true
        player.setMediaItems(tracks.map { it.toMediaItem() }, 2, 0L)
        val store = QueueStore(context)
        waitUntil { store.load()?.shuffleOrder != null }
        val order = store.load()!!.shuffleOrder!!
        assertEquals(2, order.first())
        assertEquals(tracks.indices.toList(), order.sorted())
    }

    @Test
    fun savesTheQueueWhenItChanges() {
        val player = startService()
        player.setMediaItems(tracks.map { it.toMediaItem() }, 2, 5_000L)
        val store = QueueStore(context)
        waitUntil { store.load()?.tracks == tracks }
        val saved = store.load()!!
        assertEquals(2, saved.index)
        assertEquals(5_000L, saved.positionMs)
    }

    @Test
    fun stopsAfterTenSongsInARowFailAndLeavesThemOutOfHistory() = playARestoredQueueOfMissingSongs(requests = false)

    @Test
    fun stopsAfterTenQueuedSongsInARowFail() = playARestoredQueueOfMissingSongs(requests = true)

    /** The memory card holding a restored 3,000-song queue was removed: no song opens. */
    private fun playARestoredQueueOfMissingSongs(requests: Boolean) {
        val missing = List(3_000) { n ->
            Track("content://test/missing$n", Uri.parse("content://test/missing$n"), "Missing $n")
        }
        QueueStore(context).apply {
            saveTracks(missing, entryIds = if (requests) missing.indices.associateWith { "request-$it" } else emptyMap())
            savePosition(missing[0].id, index = 0, positionMs = 0,
                entryId = if (requests) "request-0" else null)
        }
        val player = startService()
        waitUntil { player.mediaItemCount == missing.size }

        player.prepare()
        player.play()

        // Each failure skips inline, so an error stays visible only once the skipping stops.
        // Requests leave the queue once passed, so find the current song by its ID.
        fun tried() = missing.indexOfFirst { it.id == player.currentMediaItem?.mediaId } + 1
        waitUntil {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            player.playerError != null || tried() > 10
        }
        assertEquals(10, tried())
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, player.playerError?.errorCode)
        assertTrue(player.playWhenReady)
        val app = context as PbmApplication
        // One report for all of them, naming the last.
        assertEquals(
            PlaybackFailure("Missing 9", PlaybackProblem.Missing, songs = 10, stopped = true),
            app.playbackFailures.state.value,
        )
        assertEquals(emptyList<String>(), app.playbackHistory.visits.value.map { it.track.title })
    }

    @Test
    fun skipsSongsThatCannotBeReadButNotDeviceErrors() {
        val player = ExoPlayer.Builder(context).build()
        try {
            player.setMediaItems(tracks.map { it.toMediaItem() })
            player.playWhenReady = true
            val failures = PlaybackFailures()
            val skipFailedTracks = SkipFailedTracks(player, failures)

            // The audio output failing to start would fail for every song in the queue.
            skipFailedTracks.onPlayerError(
                PlaybackException("No audio output", null, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED),
            )
            assertEquals(0, player.currentMediaItemIndex)
            assertEquals(PlaybackFailure(tracks[0].title, PlaybackProblem.Phone, stopped = true), failures.state.value)
            failures.seen(failures.state.value!!)
            skipFailedTracks.onPlayerError(
                PlaybackException("Missing file", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND),
            )
            assertEquals(1, player.currentMediaItemIndex)
            assertEquals(PlaybackFailure(tracks[0].title, PlaybackProblem.Missing), failures.state.value)
        } finally {
            player.release()
        }
    }

    @Test
    fun cachesThreeBoundedPrefixesInShuffledPlayOrder() {
        val preloader = (context as PbmApplication).playbackCache
        val cachedBytes = 1024 * 1024L
        val fileLength = 10 * cachedBytes
        val playlist = tracks.mapIndexed { index, track ->
            val file = File.createTempFile("track-$index", ".mp3", context.cacheDir)
            RandomAccessFile(file, "rw").use {
                it.setLength(fileLength)
                it.seek(cachedBytes - 1)
                it.write(index)
                it.write(index + 10)
            }
            track.copy(uri = Uri.fromFile(file)).toMediaItem()
        }
        val player = ExoPlayer.Builder(context).build()
        val scope = CoroutineScope(SupervisorJob())
        try {
            player.setMediaItems(playlist, 3, 0L)
            player.setShuffleOrder(CurrentFirstShuffleOrder.of(listOf(2, 3, 1, 4, 0)))
            player.shuffleModeEnabled = true
            val readyPlayer = object : ForwardingPlayer(player) {
                override fun getPlaybackState() = Player.STATE_READY
            }
            preloader.preloadUpcoming(scope).onEvents(readyPlayer, Player.Events(FlagSet.Builder().build()))

            val playbackSource = preloader.playbackDataSource.createDataSource() as CacheDataSource
            val sources = playlist.map { requireNotNull(it.localConfiguration) }
            val keys = sources.map { requireNotNull(it.customCacheKey) }
            waitUntil { listOf(1, 4, 0).all { playbackSource.cache.isCached(keys[it], 0, cachedBytes) } }
            assertEquals(listOf(cachedBytes, cachedBytes, 0L, 0L, cachedBytes), keys.map { key ->
                playbackSource.cache.getCachedBytes(key, 0, fileLength)
            })

            // Read the end of the cached prefix and the following uncached byte through the same
            // DataSource that ExoPlayer uses. Its reported length must still be the full length.
            try {
                assertEquals(fileLength - cachedBytes + 1, playbackSource.open(DataSpec.Builder()
                    .setUri(sources[4].uri).setKey(keys[4]).setPosition(cachedBytes - 1).build()))
                val sample = ByteArray(1)
                for (expected in listOf(4, 14)) {
                    assertEquals(1, playbackSource.read(sample, 0, 1))
                    assertEquals(expected.toByte(), sample.single())
                }
            } finally {
                playbackSource.close()
            }
        } finally {
            scope.cancel()
            player.release()
        }
    }
}
