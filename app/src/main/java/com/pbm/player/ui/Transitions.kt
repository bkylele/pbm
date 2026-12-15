package com.pbm.player.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import androidx.navigationevent.NavigationEvent
import com.pbm.player.ui.components.EmphasizedAccelerate
import com.pbm.player.ui.components.EmphasizedDecelerate
import com.pbm.player.ui.components.MOTION_LONG
import com.pbm.player.ui.components.MOTION_MEDIUM

/**
 * How screens move between each other. Two kinds of motion:
 * - Now Playing is a sheet over everything: it slides up from the bottom and slides back down
 *   when closed (button, back gesture or swipe), while the screen under it stays still.
 * - Everything else moves along a horizontal axis (Material's "shared axis"): going deeper
 *   (library → album → artist) comes in from the right. On Back the pages slide side by side.
 *
 * The system back gesture (predictive back, Android 13+) drives the same pop motion with the
 * finger, so the player slides down and pages slide back as the user swipes, and finishes the
 * motion on release (see [predictivePopEnter] / [predictivePopExit]).
 *
 * Extension point: new routes get the horizontal motion automatically; give them their own here.
 */
internal object Transitions {
    private const val AXIS_FRACTION = 5 // slide a fifth of the width: enough to show direction
    private val popSlide = tween<IntOffset>(MOTION_MEDIUM, easing = EmphasizedDecelerate)
    private val gestureSpec = tween<IntOffset>(MOTION_MEDIUM, easing = LinearEasing)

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
            slideInHorizontally(popSlide) { -it }
        }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (fromPlayer()) {
            slideOutVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it }
        } else {
            slideOutHorizontally(popSlide) { it }
        }
    }

    // The back gesture (predictive back) moves the screens with the finger, so these versions
    // track the swipe linearly. On release Navigation finishes them from where they are.

    val predictivePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> EnterTransition =
        { swipeEdge ->
            if (fromPlayer()) {
                EnterTransition.None
            } else {
                slideInHorizontally(gestureSpec) { -swipeDirection(swipeEdge) * it }
            }
        }

    val predictivePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> ExitTransition =
        { swipeEdge ->
            if (fromPlayer()) {
                slideOutVertically(gestureSpec) { it }
            } else {
                slideOutHorizontally(gestureSpec) { swipeDirection(swipeEdge) * it }
            }
        }

    /** The way a page moves when swiped from [swipeEdge]: away from that edge. */
    private fun swipeDirection(swipeEdge: Int): Int = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1 else 1
}
