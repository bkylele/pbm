package com.pbm.player.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest

// Shared motion values, so screens move alike. Extension point: tune the app's feel here.

/**
 * Material 3 "emphasized" easing (its cubic form): a soft start and a long, gentle settle. For
 * things moving within the screen, such as a cover sliding over to the next song.
 */
val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Material 3 "emphasized decelerate": quick start, long gentle settle. For things entering. */
val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** Material 3 "emphasized accelerate": for things leaving the screen. */
val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** Durations (ms) for screen-sized motion. */
const val MOTION_LONG = 400
const val MOTION_MEDIUM = 300
const val MOTION_SHORT = 150

/**
 * Shrinks the element a little while [interactionSource] is pressed and springs it back, so
 * buttons answer the touch itself, not only the release. Pass the same interaction source to the
 * button.
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.88f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A playback position that moves smoothly between the player's periodic updates (about every
 * half second) instead of jumping: small forward steps are animated linearly over the update
 * interval; seeks, song changes and pauses snap.
 *
 * [positionMs] is only called outside composition, and the result is meant to be read while
 * drawing, so neither a new position nor the animation recomposes the caller.
 */
@Composable
fun rememberSmoothPosition(positionMs: () -> Long, updateIntervalMs: Int = 500): State<Float> {
    val currentPosition by rememberUpdatedState(positionMs)
    val position = remember { Animatable(Snapshot.withoutReadObservation { positionMs() }.toFloat()) }
    LaunchedEffect(position) {
        snapshotFlow { currentPosition() }.collectLatest { target ->
            val step = target - position.targetValue
            if (step > 0 && step <= updateIntervalMs * 3) {
                position.animateTo(target.toFloat(), tween(updateIntervalMs, easing = LinearEasing))
            } else {
                position.snapTo(target.toFloat())
            }
        }
    }
    return position.asState()
}

/**
 * Where playback is now, for decisions that must agree with the player (e.g. whether "previous"
 * restarts the song): the player's last report [positionMs] plus, while [isPlaying], the time
 * since it arrived, at most [updateIntervalMs] (the player reports about that often). Call the
 * returned function when the answer is needed; neither it nor a new report recomposes.
 */
@Composable
fun rememberLivePosition(positionMs: () -> Long, isPlaying: Boolean, updateIntervalMs: Int = 500): () -> Long {
    val currentPosition by rememberUpdatedState(positionMs)
    val playing by rememberUpdatedState(isPlaying)
    val report = remember {
        Snapshot.withoutReadObservation { PositionReport(positionMs(), isPlaying, SystemClock.elapsedRealtime()) }
    }
    LaunchedEffect(report) {
        snapshotFlow { currentPosition() to playing }.collect { (position, playingNow) ->
            report.positionMs = position
            report.isPlaying = playingNow
            report.receivedAt = SystemClock.elapsedRealtime()
        }
    }
    return remember(report, updateIntervalMs) {
        {
            if (!report.isPlaying) {
                report.positionMs
            } else {
                report.positionMs + (SystemClock.elapsedRealtime() - report.receivedAt).coerceIn(0L, updateIntervalMs.toLong())
            }
        }
    }
}

/** The player's last position report and when it arrived, on the [SystemClock.elapsedRealtime] clock. */
private class PositionReport(var positionMs: Long, var isPlaying: Boolean, var receivedAt: Long)
