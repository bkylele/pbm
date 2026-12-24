package com.pbm.player.ui.player.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlinx.coroutines.flow.collectLatest

/**
 * Time for things that move while music plays: a spinning record, a wave. It speeds up and slows
 * down like a turntable instead of starting and stopping at once. Read it only while drawing (or in
 * a graphics layer), so a frame never recomposes anything.
 */
@Stable
internal class PlayClock(seconds: Double = 0.0, speed: Float = 0f) {
    /** Seconds of motion so far. */
    var seconds by mutableDoubleStateOf(seconds)
        private set

    /** 0 at a standstill, 1 at full speed. */
    var speed by mutableFloatStateOf(speed)
        private set

    /** [run]s, and starts over when animations are turned off or on in Android's settings meanwhile. */
    suspend fun follow(running: Boolean) {
        val motion = coroutineContext[MotionDurationScale]
        snapshotFlow { motion?.scaleFactor == 0f }.collectLatest { run(running) }
    }

    /** Follows [running] until it stands still; then returns, and nothing is redrawn any more. */
    suspend fun run(running: Boolean) {
        val target = if (running) 1f else 0f
        // With animations turned off in Android's settings, only show whether music plays.
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            speed = target
            return
        }
        var last = 0L
        while (running || speed > 0f) {
            withFrameNanos { now ->
                // A long gap (the app was in the background) is not motion to catch up on.
                val elapsed = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                speed += (target - speed) * (1f - exp(-elapsed / SPIN_UP_SECONDS))
                if (!running && speed < 0.004f) speed = 0f
                seconds += (elapsed * speed).toDouble()
            }
        }
    }

    /** Degrees turned at [degreesPerSecond], for a rotation. */
    fun angle(degreesPerSecond: Float): Float = (seconds * degreesPerSecond % 360.0).toFloat()

    /** Where a repeating motion of [period] seconds is, from 0 to 1. */
    fun phase(period: Float): Float = (seconds / period % 1.0).toFloat()
}

/** A [PlayClock] that runs while [running] (and never when [enabled] is false, which costs nothing). */
@Composable
internal fun rememberPlayClock(running: Boolean, enabled: Boolean = true): PlayClock {
    val clock = remember { PlayClock() }
    if (enabled) LaunchedEffect(clock, running) { endlessly { clock.follow(running) } }
    return clock
}

/** Runs a motion that has no end. Compose's tests wait until all motion is over; this tells them not to. */
internal suspend fun endlessly(motion: suspend () -> Unit) {
    val policy = coroutineContext[InfiniteAnimationPolicy]
    if (policy == null) motion() else policy.onInfiniteOperation(motion)
}

private const val SPIN_UP_SECONDS = 0.45f
