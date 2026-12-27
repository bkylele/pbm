package com.pbm.player.testing

import android.os.Looper
import java.time.Duration
import org.robolectric.Shadows.shadowOf

/**
 * Runs the main thread's work and lets other threads get on until [condition] holds. Each try lets
 * [step] of the main looper's time pass (none by default) and then really sleeps [sleepMs].
 * Counted in tries, not by a clock: Robolectric's clocks stand still unless the test moves them.
 */
internal fun waitUntil(
    step: Duration = Duration.ZERO,
    sleepMs: Long = 5,
    tries: Int = 1_000,
    state: () -> Any? = { null },
    condition: () -> Boolean,
) {
    val main = shadowOf(Looper.getMainLooper())
    repeat(tries) {
        if (step.isZero) main.idle() else main.idleFor(step)
        if (condition()) return
        Thread.sleep(sleepMs)
    }
    val seen = state()?.let { ": $it" }.orEmpty()
    throw AssertionError("Condition not met after $tries tries of ${step.toMillis()} ms (+$sleepMs ms asleep)$seen")
}

/** One step of [waitUntil] for tests whose condition needs the player's clock to move. */
internal val PLAYER_STEP: Duration = Duration.ofMillis(10)
