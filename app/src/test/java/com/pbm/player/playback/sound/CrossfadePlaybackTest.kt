package com.pbm.player.playback.sound

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.pbm.player.data.Track
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.FakeSpeaker
import com.pbm.player.testing.FakeSpeaker.Output
import com.pbm.player.testing.numberedSamples
import com.pbm.player.testing.numberedSong
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/**
 * Plays real files with a real ExoPlayer into a [FakeSpeaker]. Every sample of the test songs
 * tells which song it is from and where, so it shows when a single one is missing or repeated.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrossfadePlaybackTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val speaker = FakeSpeaker()
    private val controls = SoundControls()
    private val player = ExoPlayer.Builder(context, object : SoundRenderersFactory(context, controls) {
        override fun voiceBuilder(context: Context) = DefaultAudioSink.Builder(context).setAudioOutputProvider(speaker.provider())
    }).setLoadControl(CrossfadeLoadControl(controls)).build()
    private val planner = CrossfadePlanner(player, controls).also(player::addListener)

    /** How often a step had to wait for a file so far. */
    private var waits = 0

    /** The songs the player moved on to by itself. */
    private val moves = mutableListOf<Int>()
    private val errors = mutableListOf<PlaybackException>()

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) moves += player.currentMediaItemIndex
            }

            override fun onPlayerError(error: PlaybackException) {
                errors += error
            }
        })
    }

    @After
    fun tearDown() = player.release()

    private fun crossfade(seconds: Int) {
        controls.settings = controls.settings.copy(crossfadeSeconds = seconds)
        planner.update()
    }

    private fun song(number: Int, seconds: Int, album: String? = "Album $number", track: Int? = null, sampleRate: Int = 8_000, channels: Int = 1): MediaItem {
        val file = numberedSong(File(folder.root, "$number.wav"), number, seconds, sampleRate, channels)
        return Track("song$number", Uri.fromFile(file), "Song $number", "Artist", album, seconds * 1_000L,
            albumArtist = "Artist", trackNumber = track, path = "$number.wav").toMediaItem()
    }

    private fun start(vararg songs: MediaItem) {
        player.setMediaItems(songs.toList())
        player.prepare()
        player.play()
    }

    /** One step of the clock, small enough that nothing happens between two steps. */
    private fun step() {
        // Files load on a thread of their own, which knows nothing of the simulated clock.
        while (player.isLoading && waits < MAX_WAITS) {
            waits++
            Thread.sleep(1)
            idle()
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(STEP_MS))
        idle()
    }

    private fun idle() {
        shadowOf(player.playbackLooper).idle()
        speaker.update()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun run(milliseconds: Long) = repeat((milliseconds / STEP_MS).toInt()) { step() }

    private fun runUntil(maxSeconds: Int = 200, condition: () -> Boolean) {
        repeat((maxSeconds * 1_000 / STEP_MS).toInt()) {
            if (condition()) return
            step()
        }
        throw AssertionError("not reached; at ${player.currentMediaItemIndex}: ${player.currentPosition}, errors $errors")
    }

    private fun runToEnd() = runUntil { player.playbackState == Player.STATE_ENDED }

    /** For how long [a] and [b] were heard at the same time. */
    private fun overlapMs(a: Output, b: Output) = a.lastHeardMs - b.firstHeardMs

    private fun assertEverySampleHeard(output: Output, vararg songs: Pair<Int, Int>) =
        assertHeard(songs.flatMap { (number, seconds) -> numberedSamples(number, seconds, output.config.sampleRate, output.channels) }, output)

    private fun assertHeard(expected: List<Short>, output: Output, heard: List<Short> = output.heard()) {
        // Media3 fades every output in over 20 ms, so that starting in the middle of a song doesn't click.
        val rampUp = (output.config.sampleRate / 50 + 1) * output.channels
        val wrong = (rampUp until minOf(expected.size, heard.size)).firstOrNull { expected[it] != heard[it] }
        if (wrong != null) throw AssertionError("sample $wrong: expected ${expected.drop(wrong).take(5)}, heard ${heard.drop(wrong).take(5)}")
        // The last moment of a song that has faded out may be cut off.
        val missing = if (output.moments.last().volume < 0.05f) rampUp else 0
        assertTrue("${heard.size} of ${expected.size} samples", expected.size - heard.size in 0..missing)
    }

    @Test
    fun withoutCrossfadeSongsFollowWithoutAGap() {
        start(song(1, 6), song(2, 5))
        runToEnd()

        val output = speaker.outputs.single()
        assertEverySampleHeard(output, 1 to 6, 2 to 5)
        assertTrue(output.moments.all { it.volume == 1f })
        assertEquals(listOf(1), moves)
    }

    @Test
    fun theEndOfASongOverlapsWithTheStartOfTheNext() {
        crossfade(5)
        start(song(1, 30), song(2, 20))
        runToEnd()

        val (first, second) = speaker.outputs
        assertEquals(2, speaker.outputs.size)
        assertEverySampleHeard(first, 1 to 30)
        assertEverySampleHeard(second, 2 to 20)
        assertEquals(5_000.0, overlapMs(first, second).toDouble(), 60.0)
        assertEquals(listOf(1), moves)
        assertEquals(1f, first.moments.first().volume)
        assertEquals(1f, second.moments.last().volume)
    }

    @Test
    fun bothSongsTogetherStayEquallyLoudWhileTheyOverlap() {
        crossfade(5)
        start(song(1, 20), song(2, 20))
        runToEnd()

        val (first, second) = speaker.outputs
        val during = second.moments.filter { it.atMs in second.firstHeardMs..first.lastHeardMs - 100 }
        assertTrue(during.size > 400)
        for (moment in during) {
            val other = checkNotNull(first.volumeAt(moment.atMs))
            assertEquals(1f, moment.volume * moment.volume + other * other, 0.03f)
        }
        assertTrue(during.zipWithNext().all { (a, b) -> b.volume in a.volume..a.volume + 0.02f })
        assertEquals(0f, during.first().volume, 0.01f)
        assertEquals(0f, first.moments.last().volume, 0.05f)
    }

    @Test
    fun theLongestCrossfadeIsAsLongAsPromised() {
        crossfade(12)
        start(song(1, 60), song(2, 40))
        var last = 0L
        runUntil {
            val position = player.currentPosition
            // It says for one step that the song has reached its end, right before it moves on.
            if (player.currentMediaItemIndex == 0 && position < 60_000) {
                // ExoPlayer itself updates the position only four times a second.
                assertTrue("jumped from $last to $position", position - last in 0..320)
                last = position
            }
            player.currentMediaItemIndex == 1
        }
        // 12 seconds before the end, plus how far the position has run ahead.
        assertEquals(51_200.0, last.toDouble(), 60.0)
        // The new song starts at its beginning.
        assertTrue(player.currentPosition < 100)
        runToEnd()

        val (first, second) = speaker.outputs
        assertEquals(12_000.0, overlapMs(first, second).toDouble(), 60.0)
        assertEverySampleHeard(first, 1 to 60)
        assertEverySampleHeard(second, 2 to 40)
    }

    @Test
    fun consecutiveSongsOfAnAlbumAreNotCrossfaded() {
        crossfade(8)
        start(song(1, 30, "Album", 1), song(2, 30, "Album", 2), song(3, 30, "Album", 7))
        runToEnd()

        val (album, other) = speaker.outputs
        assertEverySampleHeard(album, 1 to 30, 2 to 30)
        assertEverySampleHeard(other, 3 to 30)
        assertEquals(8_000.0, overlapMs(album, other).toDouble(), 60.0)
        assertEquals(listOf(1, 2), moves)
    }

    @Test
    fun songsOfDifferentKindsOverlapToo() {
        crossfade(4)
        start(song(1, 20, sampleRate = 8_000), song(2, 20, sampleRate = 11_025, channels = 2), song(3, 20, sampleRate = 16_000))
        runToEnd()

        val (first, second, third) = speaker.outputs
        assertEverySampleHeard(first, 1 to 20)
        assertEverySampleHeard(second, 2 to 20)
        assertEverySampleHeard(third, 3 to 20)
        assertEquals(4_000.0, overlapMs(first, second).toDouble(), 60.0)
        assertEquals(4_000.0, overlapMs(second, third).toDouble(), 60.0)
    }

    @Test
    fun shortSongsGiveAwayAtMostHalfAndNeverThreeSoundAtOnce() {
        crossfade(12)
        start(song(1, 6), song(2, 3), song(3, 4), song(4, 2), song(5, 6))
        var most = 0
        runUntil {
            most = maxOf(most, speaker.outputs.count { it.isPlaying })
            player.playbackState == Player.STATE_ENDED
        }

        assertEquals(2, most)
        assertEquals(5, speaker.outputs.size)
        listOf(6, 3, 4, 2, 6).forEachIndexed { index, seconds -> assertEverySampleHeard(speaker.outputs[index], index + 1 to seconds) }
        assertEquals(listOf(1_500, 1_500, 1_000, 1_000), speaker.outputs.zipWithNext { a, b -> (overlapMs(a, b) + 60).toInt() / 100 * 100 })
        assertEquals(listOf(1, 2, 3, 4), moves)
    }

    @Test
    fun aRepeatedSongLoopsWithoutACrossfade() {
        crossfade(4)
        player.repeatMode = Player.REPEAT_MODE_ONE
        start(song(1, 10), song(2, 10))
        run(25_000)
        val output = speaker.outputs.single()
        assertHeard(numberedSamples(1, 10).let { it + it + it }.take(output.heardFrames), output)
    }

    @Test
    fun theLastSongPlaysToItsEnd() {
        crossfade(6)
        start(song(1, 15))
        runToEnd()
        assertEverySampleHeard(speaker.outputs.single(), 1 to 15)
        assertTrue(speaker.outputs.single().moments.all { it.volume == 1f })
    }

    @Test
    fun aPauseStopsBothSongsAndTheCrossfadeGoesOnAfterwards() {
        crossfade(6)
        start(song(1, 20), song(2, 20))
        runUntil { player.currentMediaItemIndex == 1 }
        run(3_000)
        player.pause()
        run(200)
        val (first, second) = speaker.outputs
        val heard = first.heardFrames to second.heardFrames
        val volumes = first.moments.last().volume to second.moments.last().volume
        run(5_000)
        assertEquals(heard, first.heardFrames to second.heardFrames)

        player.play()
        run(50)
        assertEquals(volumes.first, first.moments.last().volume, 0.03f)
        assertEquals(volumes.second, second.moments.last().volume, 0.03f)
        runToEnd()
        assertEverySampleHeard(first, 1 to 20)
        assertEverySampleHeard(second, 2 to 20)
    }

    @Test
    fun jumpingDuringACrossfadeLeavesOnlyTheCurrentSong() {
        crossfade(6)
        start(song(1, 20), song(2, 30))
        runUntil { player.currentMediaItemIndex == 1 }
        run(2_000)
        player.seekTo(10_000)
        run(500)

        val playing = speaker.outputs.single { it.isPlaying }
        assertEquals(1f, playing.moments.last().volume)
        assertHeard(numberedSamples(2, 30).drop(80_000).take(playing.heardFrames), playing)
        assertEquals(10_500.0, player.currentPosition.toDouble(), 300.0)
        assertEquals(1, player.currentMediaItemIndex)
    }

    @Test
    fun skippingDuringACrossfadeStartsTheNextSongAtFullVolume() {
        crossfade(6)
        start(song(1, 20), song(2, 30), song(3, 30))
        runUntil { player.currentMediaItemIndex == 1 }
        run(2_000)
        player.seekToNextMediaItem()
        run(500)

        val playing = speaker.outputs.single { it.isPlaying }
        assertEquals(1f, playing.moments.last().volume)
        assertHeard(numberedSamples(3, 30).take(playing.heardFrames), playing)
        assertEquals(2, player.currentMediaItemIndex)
    }

    @Test
    fun jumpingToJustBeforeTheEndStillCrossfadesALittle() {
        crossfade(10)
        start(song(1, 60), song(2, 30))
        run(1_000)
        player.seekTo(56_000)
        runToEnd()

        val (jumped, second) = speaker.outputs.takeLast(2)
        assertHeard(numberedSamples(1, 60).drop(56 * 8_000), jumped)
        assertEverySampleHeard(second, 2 to 30)
        assertEquals(2_000.0, overlapMs(jumped, second).toDouble(), 100.0)
    }

    @Test
    fun aSongQueuedShortlyBeforeTheCrossfadeIsTheOneThatPlays() {
        crossfade(5)
        start(song(1, 30), song(2, 30))
        // The next song has already been decoded and waits.
        runUntil { player.currentPosition >= 24_500 }
        assertEquals(2, speaker.outputs.size)
        player.addMediaItem(1, song(3, 20))
        runUntil { player.currentMediaItemIndex == 1 }
        run(6_000)

        assertEquals("song3", player.currentMediaItem?.mediaId)
        assertEquals(listOf(1), moves)
        val playing = speaker.outputs.single { it.isPlaying }
        assertHeard(numberedSamples(3, 20).take(playing.heardFrames), playing)
        // The first song was heard to its end, apart from a moment that the change may have cost.
        val (before, after) = speaker.outputs.filter { it !== playing && it.heardFrames > 0 }
        assertHeard(numberedSamples(1, 30).take(before.heardFrames), before)
        assertHeard(numberedSamples(1, 30).takeLast(after.heardFrames), after)
        assertEquals(30 * 8_000.0, (before.heardFrames + after.heardFrames).toDouble(), 800.0)
    }

    @Test
    fun turningCrossfadeOffWorksDuringASong() {
        crossfade(6)
        start(song(1, 20), song(2, 20))
        run(5_000)
        crossfade(0)
        runToEnd()
        assertEverySampleHeard(speaker.outputs.single(), 1 to 20, 2 to 20)
    }

    @Test
    fun turningCrossfadeOnWorksDuringASong() {
        start(song(1, 20), song(2, 20))
        run(5_000)
        crossfade(6)
        runToEnd()
        assertEquals(6_000.0, overlapMs(speaker.outputs[0], speaker.outputs[1]).toDouble(), 60.0)
    }

    @Test
    fun turningItOffWhenTheEndIsAlreadyDecodedLosesNothing() {
        crossfade(12)
        start(song(1, 40), song(2, 20))
        // The end of the song is queued, but the next one hasn't arrived yet.
        runUntil { player.currentPosition >= 24_000 }
        crossfade(0)
        runToEnd()
        assertEverySampleHeard(speaker.outputs.single(), 1 to 40, 2 to 20)
        assertEquals(listOf(1), moves)
    }

    @Test
    fun aPhoneThatPlaysOnlyOneSoundAtATimePlaysThemInTurn() {
        speaker.maxOpen = 1
        crossfade(5)
        start(song(1, 20), song(2, 20))
        runToEnd()
        assertEquals(emptyList<PlaybackException>(), errors)
        assertEverySampleHeard(speaker.outputs.single(), 1 to 20, 2 to 20)
        assertTrue(speaker.outputs.single().moments.all { it.volume == 1f })
    }

    @Test
    fun aHiccupOfTheSoundOutputDoesNotEndTheSong() {
        crossfade(5)
        start(song(1, 30), song(2, 20))
        runUntil { player.currentPosition >= 22_500 }
        speaker.failingWrites = 1
        runToEnd()
        assertEquals(emptyList<PlaybackException>(), errors)
        val (before, second, after) = speaker.outputs
        assertHeard(numberedSamples(1, 30).take(before.heardFrames), before)
        assertHeard(numberedSamples(1, 30).takeLast(after.heardFrames), after)
        assertEverySampleHeard(second, 2 to 20)
        assertEquals(5_000.0, overlapMs(after, second).toDouble(), 60.0)
        assertEquals(listOf(1), moves)
    }

    @Test
    fun aMissingNextSongDoesNotCutTheCurrentOne() {
        crossfade(5)
        val gone = song(2, 20)
        File(folder.root, "2.wav").delete()
        start(song(1, 20), gone)
        runUntil { errors.isNotEmpty() }
        assertEverySampleHeard(speaker.outputs.single(), 1 to 20)
        assertEquals(1, player.currentMediaItemIndex)
    }

    @Test
    fun aQuieterPlayerCrossfadesQuieter() {
        crossfade(5)
        start(song(1, 20), song(2, 20))
        runUntil { player.currentMediaItemIndex == 1 }
        run(2_500)
        player.volume = 0.2f // Another app speaks.
        run(100)
        val (first, second) = speaker.outputs
        val (a, b) = first.moments.last().volume to second.moments.last().volume
        assertEquals(0.04f, a * a + b * b, 0.003f)
        runUntil { !first.isPlaying }
        run(100)
        assertEquals(0.2f, second.moments.last().volume)
    }

    @Test
    fun bothSongsShareOneAudioSession() {
        crossfade(5)
        start(song(1, 20), song(2, 20))
        runToEnd()
        assertEquals(1, speaker.outputs.map { it.sessionId }.distinct().size)
        assertEquals(player.audioSessionId, speaker.outputs.first().sessionId)
    }

    @Test
    fun aSongIsPlannedForOnlyWhileCrossfadingIsOn() {
        start(song(1, 20), song(2, 20))
        run(100)
        assertNull(controls.plan)
        crossfade(5)
        assertEquals(5_000_000L, controls.plan?.fadeUs)
    }

    private companion object {
        const val STEP_MS = 10L
        const val MAX_WAITS = 5_000
    }
}
