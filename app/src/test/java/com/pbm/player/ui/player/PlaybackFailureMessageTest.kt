package com.pbm.player.ui.player

import com.pbm.player.playback.PlaybackFailure
import com.pbm.player.playback.PlaybackFailures
import com.pbm.player.playback.PlaybackProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the app says about songs that couldn't be played, and how failures add up until it does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackFailureMessageTest {
    private fun PlaybackFailure.text() = message(RuntimeEnvironment.getApplication().resources)

    @Test
    fun oneSongIsNamedWithTheReason() {
        assertEquals("Couldn't play “Aurora”. The file is missing or can't be opened.", PlaybackFailure("Aurora", PlaybackProblem.Missing).text())
        assertEquals("Couldn't play “Aurora”. The file is damaged.", PlaybackFailure("Aurora", PlaybackProblem.Damaged).text())
        assertEquals("Couldn't play “Aurora”. This phone doesn't support its format.", PlaybackFailure("Aurora", PlaybackProblem.Unsupported).text())
        assertEquals("Couldn't play “Unknown title”. The file is damaged.", PlaybackFailure(null, PlaybackProblem.Damaged).text())
    }

    @Test
    fun severalSongsAreOneMessage() {
        assertEquals("Couldn't play 3 songs. The last was “Aurora”.", PlaybackFailure("Aurora", PlaybackProblem.Missing, songs = 3).text())
        assertEquals(
            "Couldn't play 10 songs. Playback stopped. Check that the music folder or memory card is still there.",
            PlaybackFailure("Aurora", PlaybackProblem.Missing, songs = 10, stopped = true).text(),
        )
    }

    @Test
    fun aFailingAudioOutputIsNotBlamedOnTheSong() {
        assertEquals(
            "Playback stopped: the phone couldn't start its audio output.",
            PlaybackFailure("Aurora", PlaybackProblem.Phone, stopped = true).text(),
        )
    }

    @Test
    fun failuresAddUpUntilTheyWereSeen() {
        val failures = PlaybackFailures()
        failures.report("One", PlaybackProblem.Missing, stopped = false)
        val first = failures.state.value!!
        failures.report("Two", PlaybackProblem.Damaged, stopped = false)
        failures.seen(first) // Out of date: the second song wasn't mentioned yet.
        assertEquals(PlaybackFailure("Two", PlaybackProblem.Damaged, songs = 2), failures.state.value)
        failures.seen(failures.state.value!!)
        assertNull(failures.state.value)
    }
}
