package com.pbm.player.playback

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.pbm.player.PbmApplication
import com.pbm.player.data.ArtworkSource
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.performPlayerGesture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

/**
 * [PlayerViewModel] talking to the real [PlaybackService] through a real MediaController.
 * Nothing can be decoded under Robolectric, so only state that doesn't depend on playback
 * succeeding is checked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerViewModelTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>
    private val viewModels = ViewModelStore()

    private val tracks = (0 until 5).map { n ->
        Track("content://test/song$n", Uri.parse("content://test/song$n"), "Song $n", "Artist", null, 180_000)
    }

    @Before
    fun setUp() {
        File(app.filesDir, "queue.json").delete()
        File(app.filesDir, "favorites.json").delete()
        QueueStore(app).saveHistory(emptyList())
        app.getSharedPreferences("playback", Context.MODE_PRIVATE).edit().clear().commit()
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        viewModels.clear() // Releases the controller, as when the screen goes away.
        service.destroy()
    }

    private val servicePlayer: Player get() = service.get().sessions.single().player

    private fun newViewModel(): PlayerViewModel {
        val extras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        return ViewModelProvider(viewModels, PlayerViewModel.Factory, extras)[PlayerViewModel::class.java]
    }

    @Test
    fun commandsIssuedBeforeConnectingAreApplied() {
        val vm = newViewModel()
        // Not connected yet: these are queued.
        vm.toggleShuffle()
        vm.cycleRepeatMode()
        vm.playTracks(tracks, 3)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertTrue(servicePlayer.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, servicePlayer.repeatMode)
        assertEquals(tracks.map { it.id }, (0 until 5).map { servicePlayer.getMediaItemAt(it).mediaId })
    }

    @Test
    fun stateMirrorsThePlayer() {
        val vm = newViewModel()
        vm.playTracks(tracks, 2)
        waitUntil { vm.state.value.hasTrack }
        assertEquals("Song", vm.state.value.title?.substringBefore(' '))
        vm.cycleRepeatMode()
        vm.cycleRepeatMode()
        waitUntil { vm.state.value.repeatMode == RepeatMode.One }
        vm.toggleShuffle()
        waitUntil { vm.state.value.shuffleEnabled }
    }

    @Test
    fun theHeartIsTheCurrentSongsAndFollowsChangesFromElsewhere() {
        val favorites = (app as PbmApplication).favorites
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        // Not prepared: these songs have no files, and the player would skip on.
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 2, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[2].id }
        assertFalse(vm.state.value.isFavorite)

        performPlayerGesture(PlayerGestureAction.Favorite, vm)
        waitUntil { vm.state.value.isFavorite }
        assertEquals(listOf("Song 2"), favorites.state.value!!.songs.map { it.title })

        servicePlayer.seekToDefaultPosition(0)
        waitUntil { vm.state.value.currentTrackId == tracks[0].id }
        assertFalse(vm.state.value.isFavorite)
        favorites.set(tracks, true) // An album's page, say.
        waitUntil { vm.state.value.isFavorite }
        vm.toggleFavorite()
        waitUntil { !vm.state.value.isFavorite }
        assertEquals(4, favorites.state.value!!.songs.size)
    }

    @Test
    fun seekGesturesMoveByTenSecondsWithinTheCurrentTrack() {
        val file = File.createTempFile("seek-gestures", ".wav", app.cacheDir)
        try {
            silentSong(file, durationSeconds = 30)
            val track = Track("seek-gestures", Uri.fromFile(file), "Seek gestures", durationMs = 30_000)
            val vm = newViewModel()
            waitUntil { service.get().sessions.isNotEmpty() }
            servicePlayer.playWhenReady = false
            servicePlayer.setMediaItem(track.toMediaItem(), 15_000L)
            servicePlayer.prepare()
            waitUntil(PLAYER_STEP) {
                servicePlayer.playbackState == Player.STATE_READY && vm.state.value.durationMs == 30_000L
            }

            fun seek(action: PlayerGestureAction, position: LongRange) {
                performPlayerGesture(action, vm)
                waitUntil(PLAYER_STEP) {
                    val actual = servicePlayer.currentPosition
                    actual in position && vm.state.value.positionMs == actual
                }
                assertEquals(track.id, servicePlayer.currentMediaItem?.mediaId)
            }

            seek(PlayerGestureAction.SeekBackTenSeconds, 5_000L..5_000L)
            seek(PlayerGestureAction.SeekBackTenSeconds, 0L..0L)
            seek(PlayerGestureAction.SeekForwardTenSeconds, 10_000L..10_000L)
            vm.seekTo(25_000L)
            waitUntil { servicePlayer.currentPosition == 25_000L }
            // ExoPlayer can place the final seek just shy of the duration.
            seek(PlayerGestureAction.SeekForwardTenSeconds, 29_999L..30_000L)
        } finally {
            file.delete()
        }
    }

    /**
     * Plays a long silent song until it is really playing. Under Robolectric its position can
     * jump ahead by as much as the player has buffered, so the song is far longer than any test
     * waits, and tests only rely on the position moving forward.
     */
    private fun startPlaying(name: String): File {
        val file = File.createTempFile(name, ".wav", app.cacheDir)
        silentSong(file, durationSeconds = 600)
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItem(Track(name, Uri.fromFile(file), name, durationMs = 600_000).toMediaItem())
        servicePlayer.prepare()
        servicePlayer.play()
        waitUntil { playFor(100); servicePlayer.isPlaying && servicePlayer.currentPosition > 0L }
        return file
    }

    /** Lets [ms] of playback pass, giving the player's thread time to keep up with the clock. */
    private fun playFor(ms: Long) {
        repeat((ms / 100).toInt()) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(50)
        }
    }

    @Test
    fun positionTicksUpdateOnlyThePositionFlow() {
        val scope = MainScope()
        val vm = newViewModel()
        val file = startPlaying("position-ticks")
        try {
            val positions = mutableListOf<Long>()
            val states = mutableListOf<PlayerUiState>()
            // As the UI does: the ticker runs only while someone collects the position.
            scope.launch { vm.position.collect { positions += it } }
            scope.launch { vm.state.collect { states += it } }
            playFor(500)
            positions.clear()
            states.clear()

            playFor(2_000)

            // Two seconds of playback: about four ticks. A refresh (Robolectric's player refreshes
            // as it buffers) sets both; a tick only reaches the position.
            val ticks = positions.filter { position -> states.none { it.positionMs == position } }
            assertTrue("positions $positions, states at ${states.map { it.positionMs }}", ticks.size >= 3)

            vm.seekTo(10_000L)
            assertEquals(10_000L, vm.position.value)
            assertEquals(10_000L, vm.state.value.positionMs)
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test
    fun theTickerOnlyRunsWhileThePositionIsCollected() {
        val scope = MainScope()
        val vm = newViewModel()
        val file = startPlaying("position-idle")
        try {
            // A screen that collects the state but not the position doesn't start the ticker...
            val states = mutableListOf<PlayerUiState>()
            scope.launch { vm.state.collect { states += it } }
            playFor(1_000)
            assertTrue(vm.state.value.isPlaying)
            // ...so only refreshes have set the position, each along with the state's.
            assertEquals(states.last().positionMs, vm.position.value)
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test
    fun artworkSourceTracksTheActiveMediaItem() {
        val firstCover = Uri.parse("content://test/covers/first.jpg")
        val secondCover = Uri.parse("content://test/covers/second.jpg")
        val playlist = listOf(tracks[0].copy(artworkUri = firstCover), tracks[1].copy(artworkUri = secondCover))
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        // These items cannot be decoded. Keep the service from advancing past them on errors.
        servicePlayer.playWhenReady = false
        servicePlayer.setMediaItems(playlist.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.repeatMode = Player.REPEAT_MODE_ONE
        waitUntil { vm.state.value.currentArtwork == ArtworkSource.ImageFile(firstCover) }
        assertEquals(ArtworkSource.ImageFile(secondCover), vm.state.value.next?.artwork)

        servicePlayer.seekTo(1, 0L)
        waitUntil {
            vm.state.value.currentTrackId == playlist[1].id &&
                vm.state.value.currentArtwork == ArtworkSource.ImageFile(secondCover)
        }
        assertEquals(ArtworkSource.ImageFile(firstCover), vm.state.value.previous?.artwork)
    }

    @Test
    fun skippingThroughThousandsOfSongsReusesQueueRows() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        val playlist = (0 until 2_048).map { index ->
            val uri = Uri.parse("content://test/large/$index")
            Track(uri.toString(), uri, "Song $index")
        }
        servicePlayer.setMediaItems(playlist.map { it.toMediaItem() }, 0, 0L)
        waitUntil { vm.state.value.upcomingContext.size == playlist.lastIndex }
        val initial = vm.state.value.upcomingContext
        val originalOrder = QueueOrder(servicePlayer.currentTimeline, shuffled = false)

        for (index in 1..5) {
            vm.skipToNext()
            waitUntil { vm.state.value.currentTrackId == playlist[index].id }
            val upcoming = vm.state.value.upcomingContext
            assertEquals(playlist.lastIndex - index, upcoming.size)
            assertSame(initial[index], upcoming.first())
            assertSame(initial.last(), upcoming.last())
            assertEquals(playlist[index + 1].id, vm.state.value.next?.trackId)
        }

        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        servicePlayer.seekTo(playlist.lastIndex, 0L)
        waitUntil {
            vm.state.value.currentTrackId == playlist.last().id && vm.state.value.repeatMode == RepeatMode.All
        }
        val wrapped = vm.state.value.upcomingContext
        assertEquals(playlist.lastIndex, wrapped.size)
        assertEquals(playlist.first().id, wrapped.first().trackId)
        assertSame(initial.first(), wrapped[1])
        assertSame(initial[initial.lastIndex - 1], wrapped.last())
        assertTrue(originalOrder.matches(servicePlayer.currentTimeline, shuffled = false))

        servicePlayer.moveMediaItem(0, 2)
        assertFalse(originalOrder.matches(servicePlayer.currentTimeline, shuffled = false))
        waitUntil { vm.state.value.upcomingContext.firstOrNull()?.trackId == playlist[1].id }
        assertEquals(playlist[0].id, vm.state.value.upcomingContext[2].trackId)
    }

    @Test
    fun playAllTurnsShuffleOffAndStartsAtTheFirstSong() {
        val vm = newViewModel()
        vm.toggleShuffle()
        vm.playAll(tracks)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertEquals(false, servicePlayer.shuffleModeEnabled)
        assertEquals(tracks.first().id, servicePlayer.getMediaItemAt(0).mediaId)
    }

    @Test
    fun shufflePlayTurnsShuffleOn() {
        val vm = newViewModel()
        vm.shufflePlay(tracks)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        assertTrue(servicePlayer.shuffleModeEnabled)
        waitUntil { vm.state.value.shuffleEnabled }
    }

    /** The list's own song before this one must not even flash by on the way to a request. */
    @Test
    fun previousShowsAndPlaysTheSongHeardLast() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 1, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[1].id }
        assertEquals("nothing was heard yet: the list's", tracks[0].id, vm.state.value.previous?.trackId)
        vm.enqueue(listOf(tracks[4]))
        waitUntil { vm.state.value.queued.size == 1 }
        for (next in listOf(tracks[4], tracks[2])) {
            vm.skipToNext()
            waitUntil { vm.state.value.currentTrackId == next.id }
        }
        assertEquals("the request heard last", tracks[4].id, vm.state.value.previous?.trackId)

        val seen = mutableListOf<String?>()
        val watching = MainScope().launch { vm.state.collect { seen += it.currentTrackId } }
        val shown = checkNotNull(vm.state.value.previous)
        vm.skipToPrevious()
        waitUntil { vm.state.value.currentTrackId == tracks[4].id }
        watching.cancel()
        assertEquals("the cover under the finger stays", shown.entryId, vm.state.value.currentEntryId)
        assertEquals(SkipDirection.Backward, vm.state.value.skipDirection)
        assertEquals(listOf(tracks[2].id, tracks[4].id), seen.distinct())
        assertEquals("and what was left comes next", tracks[2].id, vm.state.value.next?.trackId)

        vm.skipToPrevious()
        waitUntil { vm.state.value.currentTrackId == tracks[1].id }
        assertTrue(vm.state.value.playbackHistory.isEmpty())
    }

    @Test
    fun previousFollowsEditsOfTheHistory() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        for (index in listOf(3, 1)) servicePlayer.seekTo(index, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[1].id && vm.state.value.playbackHistory.size == 2 }
        assertEquals(tracks[3].id, vm.state.value.previous?.trackId)

        vm.removeQueueEntries(setOf(vm.state.value.playbackHistory.last().entryId))
        waitUntil(PLAYER_STEP) { vm.state.value.previous?.trackId == tracks[0].id }
    }

    @Test
    fun theQueueSaysWhichListItsSongsAreFrom() {
        val vm = newViewModel()
        val albums = MusicLibrary(tracks.map { it.copy(album = "Album") }).albums
        listOf<Pair<String, (String) -> Unit>>(
            "Songs" to { vm.playTracks(tracks, 1, it) },
            "Selection" to { vm.playAll(tracks, it) },
            "Artist" to { vm.shufflePlay(tracks, contextName = it) },
            "Albums" to { vm.shuffleAlbums(albums, contextName = it) },
        ).forEach { (name, start) ->
            start(name)
            waitUntil { vm.state.value.upcomingContextName == name }
        }
        vm.playAll(emptyList(), "Nothing to play")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Albums", vm.state.value.upcomingContextName)
        vm.playTracks(tracks, 0)
        waitUntil { vm.state.value.upcomingContextName == null }
    }

    @Test
    fun shuffleAlbumsPlaysAlbumByAlbumWithTheSongShuffleOff() {
        val vm = newViewModel()
        // Song shuffle is on beforehand; it would mix the albums' songs.
        vm.toggleShuffle()
        val songs = (0 until 4).flatMap { album ->
            (1..3).map { n ->
                val uri = Uri.parse("content://test/albums/$album/$n")
                Track(uri.toString(), uri, "Song $album.$n", "Artist", "Album $album", 180_000, trackNumber = n)
            }
        }
        val albums = MusicLibrary(songs).albums

        vm.shuffleAlbums(albums)

        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == songs.size }
        waitUntil { !vm.state.value.shuffleEnabled }
        assertFalse(servicePlayer.shuffleModeEnabled)
        // With shuffle off the player plays its list in order: album by album, each in track order.
        val playing = (0 until servicePlayer.mediaItemCount).map { servicePlayer.getMediaItemAt(it).mediaId }
        val albumOrder = playing.chunked(3).map { chunk -> albums.single { album -> album.tracks.first().id == chunk.first() } }
        assertEquals(albumOrder.flatMap { album -> album.tracks.map { it.id } }, playing)
        assertEquals(albums.toSet(), albumOrder.toSet())
    }

    @Test
    fun shufflePlayClearsPendingRequestsAndHistoryByDefault() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        val library = List(3_001) { index ->
            val uri = Uri.parse("content://test/shuffle-library/$index")
            Track(uri.toString(), uri, "Song $index")
        }
        servicePlayer.setMediaItems(library.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.seekTo(1, 0L)
        vm.enqueue(listOf(tracks[3]))
        val store = QueueStore(app)
        waitUntil {
            vm.state.value.currentTrackId == library[1].id &&
                vm.state.value.queued.singleOrNull()?.trackId == tracks[3].id &&
                store.loadHistory().map { it.track.id } == listOf(library[0].id)
        }

        vm.shufflePlay(listOf(tracks[4]))

        waitUntil { servicePlayer.getMediaItemAt(0).mediaId == tracks[4].id && vm.state.value.shuffleEnabled }
        assertEquals(emptyList<QueueEntry>(), vm.state.value.playbackHistory)
        assertEquals(emptyList<QueueEntry>(), vm.state.value.queued)
        assertEquals(1, servicePlayer.mediaItemCount)
        assertEquals(tracks[4].id, servicePlayer.currentMediaItem?.mediaId)
        waitUntil { store.load()?.tracks == listOf(tracks[4]) && store.loadHistory().isEmpty() }
    }

    @Test
    fun shufflePlayKeepsPendingRequestsAndHistoryWhenClearingIsDisabled() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.take(2).map { it.toMediaItem() }, 0, 0L)
        servicePlayer.seekTo(1, 0L)
        vm.enqueue(listOf(tracks[3], tracks[2]))
        waitUntil { vm.state.value.queued.size == 2 && vm.state.value.playbackHistory.size == 1 }
        val requests = vm.state.value.queued
        val file = silentSong(File(app.cacheDir, "shuffle-play.wav"))
        val selected = tracks[4].copy(uri = Uri.fromFile(file))

        vm.shufflePlay(listOf(selected), clearQueue = false)

        waitUntil {
            vm.state.value.currentTrackId == selected.id && vm.state.value.shuffleEnabled &&
                vm.state.value.playbackHistory.size == 2
        }
        assertEquals(tracks.take(2).map { it.id }, vm.state.value.playbackHistory.map { it.trackId })
        assertEquals(requests, vm.state.value.queued)
        assertEquals(requests.map { it.entryId },
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).queueEntryId })
    }

    @Test
    fun skipDirectionFollowsNextAndPrevious() {
        val vm = newViewModel()
        vm.playTracks(tracks, 2)
        waitUntil { service.get().sessions.isNotEmpty() && servicePlayer.mediaItemCount == tracks.size }
        // Nothing can be decoded here, and the service skips songs that fail while playing:
        // stay paused at a known song so only the commands below move the queue.
        servicePlayer.playWhenReady = false
        servicePlayer.seekTo(2, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[2].id }
        vm.skipToNext()
        waitUntil { vm.state.value.currentTrackId == tracks[3].id }
        assertEquals(SkipDirection.Forward, vm.state.value.skipDirection)
        vm.skipToPrevious()
        waitUntil { vm.state.value.currentTrackId == tracks[2].id }
        assertEquals(SkipDirection.Backward, vm.state.value.skipDirection)
        vm.skipToNext()
        waitUntil { vm.state.value.currentTrackId == tracks[3].id }
        assertEquals(SkipDirection.Forward, vm.state.value.skipDirection)
    }

    @Test
    fun movesContextAcrossRepeatBoundaryAfterTheManualQueue() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 2, 765L)
        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        // The same song is both an album track and an explicit request.
        vm.enqueue(listOf(tracks[0]), atFront = true)
        waitUntil { vm.state.value.queued.size == 1 && vm.state.value.upcomingContext.size == 4 }
        val context = vm.state.value.upcomingContext
        assertEquals(listOf(3, 4, 0, 1).map { tracks[it].id }, context.map { it.trackId })
        vm.moveWithinSection(QueueSection.Playlist, context[1].entryId, context[2].entryId)
        val expected = listOf(context[0], context[2], context[1], context[3])
        waitUntil { vm.state.value.upcomingContext == expected }
        assertEquals(listOf(0, 3, 0, 4, 1).map { tracks[it].id },
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).mediaId })
        assertEquals(tracks[2].id, servicePlayer.currentMediaItem?.mediaId)
        assertEquals(765L, servicePlayer.currentPosition)
    }

    @Test
    fun movesShuffledContextWhileKeepingManualRequestsFirst() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.shuffleModeEnabled = true
        vm.enqueue(listOf(tracks[3]))
        vm.enqueue(listOf(tracks[3]), atFront = true)
        waitUntil { vm.state.value.queued.size == 2 && vm.state.value.upcomingContext.size == 4 }
        val manual = vm.state.value.queued
        val context = vm.state.value.upcomingContext
        vm.moveWithinSection(QueueSection.Playlist, context[2].entryId, context[0].entryId)
        val expected = listOf(context[2], context[0], context[1], context[3])
        waitUntil { vm.state.value.upcomingContext == expected }
        assertEquals(manual, vm.state.value.queued)
        assertEquals((manual + expected).take(3).mapNotNull { it.artwork }, vm.state.value.upcomingArtwork)
        assertEquals((manual + expected).map { it.entryId },
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).occurrenceId(it) })
        servicePlayer.shuffleModeEnabled = false
        waitUntil { !vm.state.value.shuffleEnabled }
        assertEquals(tracks.drop(1).map { it.id }, vm.state.value.upcomingContext.map { it.trackId })
    }

    @Test
    fun removesOnlySelectedFutureOccurrencesInALargeRepeatingContext() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        val library = List(3_200) { index -> tracks[index % tracks.size].toMediaItem() }
        servicePlayer.setMediaItems(library, 1_800, 765L)
        servicePlayer.shuffleModeEnabled = true
        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        vm.enqueue(listOf(tracks[0]))
        waitUntil { vm.state.value.upcomingContext.size == 3_199 && vm.state.value.queued.size == 1 }
        val state = vm.state.value
        val removed = setOf(
            checkNotNull(library[100].contextEntryId),
            checkNotNull(library[3_000].contextEntryId),
            state.queued.single().entryId,
        )

        vm.removeQueueEntries(removed + checkNotNull(state.currentEntryId) + "stale")

        val expected = state.upcomingContext.filterNot { it.entryId in removed }
        waitUntil { vm.state.value.upcomingContext == expected && vm.state.value.queued.isEmpty() }
        assertEquals(expected.map { it.entryId }, servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).occurrenceId(it) })
        assertEquals(state.currentEntryId, vm.state.value.currentEntryId)
        assertEquals(765L, servicePlayer.currentPosition)
        val store = QueueStore(app)
        waitUntil { store.load()?.tracks?.size == 3_198 }
        val saved = checkNotNull(store.load())
        assertEquals(state.currentEntryId, saved.contextEntryIds[saved.index])
        assertEquals(765L, saved.positionMs)
    }

    @Test
    fun reorderedHistoryIsSavedAndReplaysInTheNewOrder() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.seekTo(1, 0L)
        servicePlayer.seekTo(2, 0L)
        servicePlayer.seekTo(3, 765L)
        waitUntil { vm.state.value.playbackHistory.size == 3 }
        val (first, second, third) = vm.state.value.playbackHistory

        vm.moveWithinSection(QueueSection.Played, third.entryId, first.entryId)
        waitUntil { vm.state.value.playbackHistory == listOf(third, first, second) }
        vm.removeQueueEntries(setOf(first.entryId))
        waitUntil { vm.state.value.playbackHistory == listOf(third, second) }
        waitUntil { QueueStore(app).loadHistory().map { it.entryId } == listOf(third.entryId, second.entryId) }
        assertEquals(tracks[3].id, servicePlayer.currentMediaItem?.mediaId)
        assertEquals(765L, servicePlayer.currentPosition)

        vm.skipToQueueEntry(third.entryId)

        waitUntil { vm.state.value.currentEntryId == third.entryId }
        assertEquals(listOf(second.trackId, tracks[3].id, tracks[4].id),
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).mediaId })
    }

    @Test
    fun movesMixedSelectionToTheEndOfTheRequestsInDisplayOrder() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.seekTo(1, 765L)
        servicePlayer.shuffleModeEnabled = true
        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        vm.enqueue(listOf(tracks[2], tracks[2]))
        waitUntil { vm.state.value.playbackHistory.size == 1 && vm.state.value.queued.size == 2 && vm.state.value.upcomingContext.size == 4 }
        val state = vm.state.value
        val played = state.playbackHistory.single()
        val (movedRequest, keptRequest) = state.queued
        val context = state.upcomingContext.last()

        vm.moveQueueEntriesToEnd(setOf(context.entryId, movedRequest.entryId, played.entryId, checkNotNull(state.currentEntryId)))

        val expected = listOf(keptRequest.entryId, played.entryId, movedRequest.entryId, context.entryId)
        waitUntil { vm.state.value.queued.map { it.entryId } == expected && vm.state.value.playbackHistory.isEmpty() }
        assertEquals(state.upcomingContext.dropLast(1), vm.state.value.upcomingContext)
        assertEquals(expected + state.upcomingContext.dropLast(1).map { it.entryId },
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).occurrenceId(it) })
        assertEquals(state.currentEntryId, vm.state.value.currentEntryId)
        assertEquals(765L, servicePlayer.currentPosition)
    }

    @Test
    fun transfersKeepExactOccurrencesAndShuffleOrderAcrossAllQueueSections() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        val library = List(3_201) { index ->
            val uri = Uri.parse("content://test/transfer-library/$index")
            Track(uri.toString(), uri, "Song $index")
        }
        servicePlayer.setMediaItems(library.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.seekTo(1, 765L)
        servicePlayer.shuffleModeEnabled = true
        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        vm.enqueue(listOf(library[2], library[2]))
        waitUntil {
            vm.state.value.upcomingContext.size == 3_200 && vm.state.value.playbackHistory.size == 1 &&
                vm.state.value.queued.size == 2
        }
        val initial = vm.state.value
        val originalVisit = initial.playbackHistory.single().entryId
        val (requestOne, requestTwo) = initial.queued.map { it.entryId }
        val context = initial.upcomingContext.map { it.entryId }
        val anchor = context[149]
        val movedContext = context[57]
        fun playlist() = vm.state.value.upcomingContext.map { it.entryId }
        fun manual() = vm.state.value.queued.map { it.entryId }
        fun played() = vm.state.value.playbackHistory.map { it.entryId }
        val withVisit = context.toMutableList().apply { add(indexOf(anchor), originalVisit) }

        vm.moveQueueEntry(originalVisit, QueueSection.Playlist, anchor, after = false)
        waitUntil { played().isEmpty() && playlist() == withVisit }
        vm.moveQueueEntry(requestOne, QueueSection.Played, anchorId = null, after = false)
        waitUntil { played() == listOf(requestOne) && manual() == listOf(requestTwo) }
        vm.moveQueueEntry(movedContext, QueueSection.UpNext, requestTwo, after = true)
        waitUntil { manual() == listOf(requestTwo, movedContext) && playlist() == withVisit - movedContext }
        vm.queueEntry(requestOne, atFront = true)
        waitUntil { played().isEmpty() && manual() == listOf(requestOne, requestTwo, movedContext) }
        vm.moveQueueEntry(requestTwo, QueueSection.Playlist, anchor, after = true)
        val finalPlaylist = (withVisit - movedContext).toMutableList().apply { add(indexOf(anchor) + 1, requestTwo) }
        waitUntil { manual() == listOf(requestOne, movedContext) && playlist() == finalPlaylist }
        vm.moveQueueEntry(originalVisit, QueueSection.Played, anchorId = null, after = true)
        waitUntil { played() == listOf(originalVisit) && playlist() == finalPlaylist - originalVisit }

        // Current and stale anchors can't remove any occurrence or disturb its position.
        vm.moveQueueEntry(checkNotNull(initial.currentEntryId), QueueSection.UpNext, requestOne, after = false)
        vm.moveQueueEntry(movedContext, QueueSection.Playlist, "stale", after = true)
        vm.queueEntry(requestOne, atFront = false)
        waitUntil { manual() == listOf(movedContext, requestOne) }
        assertEquals(initial.currentEntryId, vm.state.value.currentEntryId)
        assertEquals(765L, servicePlayer.currentPosition)
        assertEquals(listOf(movedContext, requestOne) + (finalPlaylist - originalVisit),
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).occurrenceId(it) })
        val store = QueueStore(app)
        waitUntil {
            store.load()?.let { requestTwo in it.contextEntryIds.values && movedContext in it.entryIds.values } == true &&
                store.loadHistory().map { it.entryId } == listOf(originalVisit)
        }
    }

    @Test
    fun queuesACopyOfTheCurrentSongAndCanDropIntoAnEmptyPlaylistSection() =
        queueACopyOfTheCurrentSongAndDropItIntoAnEmptyPlaylistSection(shuffle = false)

    @Test
    fun queuesACopyOfTheCurrentSongAndCanDropIntoAnEmptyShuffledPlaylistSection() =
        queueACopyOfTheCurrentSongAndDropItIntoAnEmptyPlaylistSection(shuffle = true)

    /** The last Up next request, dropped into a Playlist with no upcoming songs, still plays next. */
    private fun queueACopyOfTheCurrentSongAndDropItIntoAnEmptyPlaylistSection(shuffle: Boolean) {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(listOf(tracks.first().toMediaItem()), 0, 765L)
        servicePlayer.shuffleModeEnabled = shuffle
        waitUntil { vm.state.value.currentTrackId == tracks.first().id && vm.state.value.shuffleEnabled == shuffle }
        val current = checkNotNull(vm.state.value.currentEntryId)

        vm.queueEntry(current, atFront = false)
        waitUntil { vm.state.value.queued.size == 1 }
        val request = vm.state.value.queued.single()
        assertEquals(tracks.first().id, request.trackId)
        assertTrue(request.entryId != current)
        vm.moveQueueEntry(request.entryId, QueueSection.Playlist, anchorId = null, after = false)
        waitUntil { vm.state.value.queued.isEmpty() }
        assertEquals(listOf(request.entryId),
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).occurrenceId(it) })
        waitUntil { vm.state.value.upcomingContext.singleOrNull() == request }
        assertEquals(current, vm.state.value.currentEntryId)
        assertEquals(765L, servicePlayer.currentPosition)
        vm.queueEntry(request.entryId, atFront = true)
        waitUntil { vm.state.value.queued.singleOrNull() == request && vm.state.value.upcomingContext.isEmpty() }
    }

    @Test
    fun tappingHistoryReplaysManualRequestsBeforeResumingTheContext() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.take(3).map { it.toMediaItem() }, 0, 0L)
        vm.enqueue(tracks.drop(3))
        waitUntil { vm.state.value.queued.size == 2 && vm.state.value.upcomingContext.size == 2 }
        val firstContextId = checkNotNull(vm.state.value.currentEntryId)
        val (firstRequest, secondRequest) = vm.state.value.queued
        val (secondContext, thirdContext) = vm.state.value.upcomingContext

        for (entry in listOf(firstRequest, secondRequest, secondContext)) {
            vm.skipToNext()
            waitUntil { vm.state.value.currentEntryId == entry.entryId }
        }
        val historyIds = listOf(firstContextId, firstRequest.entryId, secondRequest.entryId)
        waitUntil { vm.state.value.playbackHistory.map { it.originalEntryId } == historyIds }
        val (firstContextVisit, firstRequestVisit, secondRequestVisit) = vm.state.value.playbackHistory

        vm.skipToQueueEntry(firstRequestVisit.entryId)

        waitUntil {
            vm.state.value.currentEntryId == firstRequestVisit.entryId &&
                vm.state.value.playbackHistory == listOf(firstContextVisit)
        }
        assertEquals(firstRequest.trackId, vm.state.value.currentTrackId)
        assertFalse(servicePlayer.playWhenReady)

        vm.skipToNext()
        waitUntil { vm.state.value.currentEntryId == secondRequestVisit.entryId }
        vm.skipToNext()
        waitUntil { vm.state.value.currentTrackId == secondContext.trackId }
        val resumedContextId = checkNotNull(vm.state.value.currentEntryId)
        vm.skipToNext()
        waitUntil { vm.state.value.currentEntryId == thirdContext.entryId }
        waitUntil {
            vm.state.value.playbackHistory.map { it.originalEntryId } ==
                listOf(firstContextId, firstRequestVisit.entryId, secondRequestVisit.entryId, resumedContextId)
        }
        assertTrue(vm.state.value.queued.isEmpty())
        assertTrue(vm.state.value.upcomingContext.isEmpty())
    }

    @Test
    fun tappingAFutureContextSongBypassesManualRequests() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.take(3).map { it.toMediaItem() }, 0, 0L)
        vm.enqueue(tracks.drop(3))
        waitUntil { vm.state.value.queued.size == 2 && vm.state.value.upcomingContext.size == 2 }
        val firstContextId = checkNotNull(vm.state.value.currentEntryId)
        val requests = vm.state.value.queued
        val (target, nextContext) = vm.state.value.upcomingContext

        vm.skipToQueueEntry(target.entryId)

        waitUntil {
            vm.state.value.currentEntryId == target.entryId &&
                vm.state.value.queued.isEmpty() &&
                vm.state.value.playbackHistory.map { it.originalEntryId } ==
                    listOf(firstContextId) + requests.map { it.entryId }
        }
        assertEquals(target.trackId, vm.state.value.currentTrackId)
        assertEquals(listOf(nextContext), vm.state.value.upcomingContext)
        assertEquals(nextContext, vm.state.value.next)
        assertFalse(servicePlayer.playWhenReady)
    }

    @Test
    fun tappingDistantShuffledContextRecordsAllSkippedRowsInPlayOrder() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        val library = List(3_201) { index ->
            val uri = Uri.parse("content://test/jump-library/$index")
            Track(uri.toString(), uri, "Song $index")
        }
        servicePlayer.setMediaItems(library.map { it.toMediaItem() }, 0, 0L)
        servicePlayer.shuffleModeEnabled = true
        servicePlayer.repeatMode = Player.REPEAT_MODE_ALL
        vm.enqueue(listOf(tracks[0], tracks[0]))
        waitUntil { vm.state.value.upcomingContext.size == 3_200 && vm.state.value.queued.size == 2 }
        val state = vm.state.value
        val target = state.upcomingContext[75]
        val expected = listOf(checkNotNull(state.currentEntryId)) +
            state.queued.map { it.entryId } + state.upcomingContext.take(75).map { it.entryId }

        vm.skipToQueueEntry(target.entryId)

        waitUntil { vm.state.value.currentEntryId == target.entryId }
        assertEquals(expected, vm.state.value.playbackHistory.map { it.originalEntryId })
        assertTrue(vm.state.value.queued.isEmpty())
        assertEquals(state.upcomingContext[76].entryId, vm.state.value.next?.entryId)
    }

    @Test
    fun tappingEarlierContextVisitPutsEveryIntermediateSongInUpNext() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        for (index in 1..3) servicePlayer.seekTo(index, 0L)
        waitUntil { vm.state.value.playbackHistory.size == 3 && vm.state.value.currentTrackId == tracks[3].id }
        val target = vm.state.value.playbackHistory.first()

        vm.skipToQueueEntry(target.entryId)

        waitUntil { vm.state.value.currentTrackId == target.trackId }
        assertEquals(tracks.subList(1, 4).map { it.id }, vm.state.value.queued.map { it.trackId })
        assertEquals(listOf(tracks[4].id), vm.state.value.upcomingContext.map { it.trackId })
        assertTrue(vm.state.value.playbackHistory.isEmpty())
        assertFalse(servicePlayer.playWhenReady)
    }

    @Test
    fun clearQueueForgetsHistoryAndKeepsTheCurrentRequest() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.take(3).map { it.toMediaItem() }, 0, 0L)
        // Same song twice: the queue must seek to a particular request, not just the song ID.
        vm.enqueue(listOf(tracks[3], tracks[3], tracks[4]))
        waitUntil { vm.state.value.queued.size == 3 && vm.state.value.upcomingContext.size == 2 }
        val firstContextId = checkNotNull(vm.state.value.currentEntryId)
        val skippedRequest = vm.state.value.queued.first()
        val target = vm.state.value.queued[1]
        val remainingRequest = vm.state.value.queued.last()
        val context = vm.state.value.upcomingContext
        vm.skipToQueueEntry(target.entryId)
        waitUntil {
            vm.state.value.currentEntryId == target.entryId &&
                vm.state.value.queued == listOf(remainingRequest) &&
                vm.state.value.playbackHistory.map { it.originalEntryId } ==
                    listOf(firstContextId, skippedRequest.entryId)
        }

        vm.clearQueue()

        waitUntil { vm.state.value.playbackHistory.isEmpty() && vm.state.value.queued.isEmpty() }
        assertEquals(target.entryId, vm.state.value.currentEntryId)
        assertEquals(target.trackId, servicePlayer.currentMediaItem?.mediaId)
        assertEquals(context, vm.state.value.upcomingContext)
    }

    @Test
    fun dismissalClearsTheCurrentSongRequestsAndSavedPlaybackContext() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        assertFalse(vm.state.value.hasPlayback)
        (app as PbmApplication).playbackContextName.value = "Album"
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        waitUntil { vm.state.value.currentTrackId == tracks[0].id }
        vm.skipToNext()
        waitUntil {
            vm.state.value.currentTrackId == tracks[1].id &&
                vm.state.value.playbackHistory.map { it.trackId } == listOf(tracks[0].id)
        }
        servicePlayer.playWhenReady = true
        vm.enqueue(listOf(tracks[2]), atFront = true)
        val store = QueueStore(app)
        waitUntil {
            vm.state.value.queued.size == 1 && store.load()?.tracks?.size == 6 && store.loadHistory().isNotEmpty()
        }

        vm.dismissPlayback()

        waitUntil { !vm.state.value.hasPlayback }
        waitUntil { store.load() == null && store.loadHistory().isEmpty() }
        assertEquals(0, servicePlayer.mediaItemCount)
        assertFalse(servicePlayer.playWhenReady)
        assertNull(vm.state.value.upcomingContextName)
        assertTrue(vm.state.value.playbackHistory.isEmpty())
    }

    @Test
    fun queuesALargeSelectionInOrderAheadOfTheContextInOnePlaylistEdit() {
        val vm = newViewModel()
        waitUntil { service.get().sessions.isNotEmpty() }
        servicePlayer.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
        // Each playlist edit copies the whole playlist on the main thread.
        var playlistEdits = 0
        servicePlayer.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) playlistEdits++
            }
        })
        // Not in the order of the library, from the very start.
        val selection = listOf(tracks[4], tracks[3]) + List(3_000) { index ->
            val uri = Uri.parse("content://test/selection/$index")
            Track(uri.toString(), uri, "Song $index")
        }

        vm.enqueue(selection)

        waitUntil { vm.state.value.queued.size == selection.size }
        assertEquals(1, playlistEdits)
        assertEquals(selection.map { it.id }, vm.state.value.queued.map { it.trackId })
        assertEquals(
            (selection + tracks.drop(1)).map { it.id },
            servicePlayer.upcomingIndices().map { servicePlayer.getMediaItemAt(it).mediaId },
        )
    }
}
