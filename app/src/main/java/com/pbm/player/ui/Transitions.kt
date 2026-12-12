package com.pbm.player.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry
import com.pbm.player.ui.components.EmphasizedAccelerate
import com.pbm.player.ui.components.EmphasizedDecelerate
import com.pbm.player.ui.components.MOTION_LONG
import com.pbm.player.ui.components.MOTION_MEDIUM

/**
 * How screens move between each other. Two kinds of motion:
 * - Now Playing is a sheet over everything: it slides up from the bottom and slides back down
 *   when closed (button, back gesture or swipe), while the screen under it stays still.
 * - Everything else moves along a horizontal axis (Material's "shared axis"): going deeper
 *   (library → album → artist) comes in from the right, going back returns to the left, with
 *   a quick fade so the two screens never sit fully on top of each other.
 *
 * Extension point: new routes get the horizontal motion automatically; give them their own here.
 */
internal object Transitions {
    private const val AXIS_FRACTION = 5 // slide a fifth of the width: enough to show direction

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.toPlayer() =
        targetState.destination.route == Routes.NOW_PLAYING

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.fromPlayer() =
        initialState.destination.route == Routes.NOW_PLAYING

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (toPlayer()) {
            slideInVertically(tween(MOTION_LONG, easing = EmphasizedDecelerate)) { it }
        } else {
            slideInHorizontally(tween(MOTION_MEDIUM, easing = EmphasizedDecelerate)) { it / AXIS_FRACTION } +
                fadeIn(tween(MOTION_MEDIUM, delayMillis = 60))
        }
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        when {
            // The screen under the player stays where it is until the player covers it.
            toPlayer() -> ExitTransition.KeepUntilTransitionsFinished
            // Player → album/artist (a gesture on the artwork): the player slides away down.
            fromPlayer() -> slideOutVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it }
            else -> slideOutHorizontally(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { -it / AXIS_FRACTION } +
                fadeOut(tween(MOTION_MEDIUM / 2))
        }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (fromPlayer()) {
            // Revealed as the player slides down; it was there all along.
            EnterTransition.None
        } else {
            slideInHorizontally(tween(MOTION_MEDIUM, easing = EmphasizedDecelerate)) { -it / AXIS_FRACTION } +
                fadeIn(tween(MOTION_MEDIUM, delayMillis = 60))
        }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (fromPlayer()) {
            slideOutVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it }
        } else {
            slideOutHorizontally(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it / AXIS_FRACTION } +
                fadeOut(tween(MOTION_MEDIUM / 2))
        }
    }
}
