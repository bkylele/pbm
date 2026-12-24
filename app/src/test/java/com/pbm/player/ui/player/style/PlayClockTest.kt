package com.pbm.player.ui.player.style

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayClockTest {
    private val frames = BroadcastFrameClock()
    private var now = 1_000_000_000L

    private suspend fun advance(seconds: Double, onFrame: () -> Unit = {}) {
        repeat((seconds * 60).toInt()) {
            now += 16_666_667
            frames.sendFrame(now)
            yield()
            onFrame()
        }
    }

    @Test
    fun itSpeedsUpAndSlowsDownGentlyAndThenNeedsNoMoreFrames() = runBlocking {
        val clock = PlayClock()
        var job: Job = launch(frames, CoroutineStart.UNDISPATCHED) { clock.run(true) }
        var last = 0f
        advance(3.0) {
            assertTrue("jumped from $last to ${clock.speed}", clock.speed - last in 0f..0.05f)
            last = clock.speed
        }
        assertEquals(1f, clock.speed, 0.01f)
        assertTrue("${clock.seconds}", clock.seconds in 2.3..2.8)

        job.cancelAndJoin()
        job = launch(frames, CoroutineStart.UNDISPATCHED) { clock.run(false) }
        advance(5.0) {
            assertTrue("jumped from $last to ${clock.speed}", last - clock.speed in 0f..0.05f)
            last = clock.speed
        }
        assertEquals("standing still", 0f, clock.speed, 0f)
        assertTrue("finished", job.isCompleted)
        assertFalse("a paused player asks for no frames, so it costs no battery", frames.hasAwaiters)
    }

    @Test
    fun aLongPauseBetweenFramesIsNotCaughtUp() = runBlocking {
        val clock = PlayClock()
        val job = launch(frames, CoroutineStart.UNDISPATCHED) { clock.run(true) }
        advance(2.0)
        val before = clock.seconds
        now += 3_600_000_000_000
        advance(0.05)
        assertTrue("moved ${clock.seconds - before} s", clock.seconds - before < 0.2)
        job.cancelAndJoin()
    }

    @Test
    fun withAnimationsTurnedOffNothingMoves() = runBlocking {
        val clock = PlayClock()
        val none = object : MotionDurationScale { override val scaleFactor = 0f }
        launch(frames + none) { clock.run(true) }.join()
        assertEquals("shown as playing", 1f, clock.speed, 0f)
        assertEquals(0.0, clock.seconds, 0.0)
        launch(frames + none) { clock.run(false) }.join()
        assertEquals(0f, clock.speed, 0f)
        assertFalse(frames.hasAwaiters)
    }

    @Test
    fun animationsTurnedOffWhileItRunsStopItAndTurnedOnAgainStartIt() = runBlocking {
        val clock = PlayClock()
        val scale = object : MotionDurationScale { override var scaleFactor by mutableFloatStateOf(1f) }
        fun set(value: Float) = Snapshot.withMutableSnapshot { scale.scaleFactor = value }.also { Snapshot.sendApplyNotifications() }
        val job = launch(frames + scale, CoroutineStart.UNDISPATCHED) { clock.follow(true) }
        advance(2.0)
        assertTrue("moving", clock.seconds > 1.0)

        set(0f)
        advance(0.1)
        val stopped = clock.seconds
        advance(1.0)
        assertEquals("standing still", stopped, clock.seconds, 0.0)
        assertFalse(frames.hasAwaiters)

        set(1f)
        advance(1.0)
        assertTrue("moving again", clock.seconds > stopped + 0.5)
        job.cancelAndJoin()
    }
}
