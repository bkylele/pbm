package com.pbm.player.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.pbm.player.ui.components.EmphasizedAccelerate
import com.pbm.player.ui.components.EmphasizedDecelerate
import com.pbm.player.ui.components.MOTION_LONG
import com.pbm.player.ui.components.MOTION_MEDIUM

/**
 * How screens move between each other. Two kinds of motion:
 * - Now Playing is a sheet over everything: it slides up from the bottom and slides back down
 *   when closed (button, back gesture or swipe), while the screen under it stays still.
 * - Library, detail and settings pages enter from the right. Back plays the same slide
 *   and fade in reverse, and predictive Back scrubs through that reverse timeline.
 */
internal object Transitions {
    private const val AXIS_FRACTION = 5 // slide a fifth of the width: enough to show direction
    private const val MENU_FADE_DELAY = 60
    private const val MENU_DURATION = MOTION_MEDIUM + MENU_FADE_DELAY

    private val menuOpeningSlide = tween<IntOffset>(MOTION_MEDIUM, easing = EmphasizedDecelerate)
    private val menuOpeningFade = tween<Float>(MOTION_MEDIUM, delayMillis = MENU_FADE_DELAY)
    private val coveredPageSlide = tween<IntOffset>(MOTION_MEDIUM, easing = EmphasizedAccelerate)
    private val coveredPageFade = tween<Float>(MOTION_MEDIUM / 2)

    // Reverse both the curve and the placement of each effect in the whole opening timeline.
    private fun <T> TweenSpec<T>.rewound() = tween<T>(
        durationMillis = durationMillis,
        delayMillis = MENU_DURATION - durationMillis - delay,
        easing = Easing { fraction -> 1f - easing.transform(1f - fraction) },
    )

    private val menuRewindEnter = slideInHorizontally(coveredPageSlide.rewound()) { -it / AXIS_FRACTION } +
        fadeIn(coveredPageFade.rewound())
    private val menuRewindExit = slideOutHorizontally(menuOpeningSlide.rewound()) { it / AXIS_FRACTION } +
        fadeOut(menuOpeningFade.rewound())

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.toPlayer() =
        targetState.destination.route == Routes.NOW_PLAYING

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.fromPlayer() =
        initialState.destination.route == Routes.NOW_PLAYING

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (toPlayer()) {
            slideInVertically(tween(MOTION_LONG, easing = EmphasizedDecelerate)) { it }
        } else {
            slideInHorizontally(menuOpeningSlide) { it / AXIS_FRACTION } + fadeIn(menuOpeningFade)
        }
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        when {
            // The screen under the player stays where it is until the player covers it.
            toPlayer() -> ExitTransition.KeepUntilTransitionsFinished
            // Player → album/artist (a gesture on the artwork): the player slides away down.
            fromPlayer() -> slideOutVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it }
            else -> slideOutHorizontally(coveredPageSlide) { -it / AXIS_FRACTION } + fadeOut(coveredPageFade)
        }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (fromPlayer()) {
            // Revealed as the player slides down; it was there all along.
            EnterTransition.None
        } else {
            menuRewindEnter
        }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (fromPlayer()) {
            slideOutVertically(tween(MOTION_MEDIUM, easing = EmphasizedAccelerate)) { it }
        } else {
            menuRewindExit
        }
    }

    val predictivePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> EnterTransition =
        { _ -> popEnter(this) }

    val predictivePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.(swipeEdge: Int) -> ExitTransition =
        { _ ->
            if (fromPlayer()) {
                slideOutVertically(tween(MOTION_MEDIUM, easing = LinearEasing)) { it }
            } else {
                menuRewindExit
            }
        }
}

/** Gives each menu a surface that travels with it during navigation. */
internal fun NavGraphBuilder.page(route: String, content: @Composable (NavBackStackEntry) -> Unit) {
    composable(route) { entry ->
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            content(entry)
        }
    }
}
