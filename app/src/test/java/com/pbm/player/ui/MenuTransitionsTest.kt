package com.pbm.player.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w320dp-h480dp-mdpi")
class MenuTransitionsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun settledBackReversesOpeningSlideAndFade() {
        lateinit var controller: NavHostController
        compose.setContent {
            controller = rememberNavController()
            NavHost(
                navController = controller,
                startDestination = "menu",
                modifier = Modifier.fillMaxSize().clipToBounds(),
                enterTransition = Transitions.enter,
                exitTransition = Transitions.exit,
                popEnterTransition = Transitions.popEnter,
                popExitTransition = Transitions.popExit,
                predictivePopEnterTransition = Transitions.predictivePopEnter,
                predictivePopExitTransition = Transitions.predictivePopExit,
            ) {
                composable("menu") { Box(Modifier.fillMaxSize().background(Color.Red)) }
                composable("submenu") { Box(Modifier.fillMaxSize().background(Color.Blue)) }
            }
        }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { controller.navigate("submenu") }
            val opening = captureAnimation()
            assertTrue("Submenu must be fully open before Back", opening.last().all { it == AndroidColor.BLUE })

            compose.runOnIdle { assertTrue(controller.popBackStack()) }
            val closing = captureAnimation()
            assertTrue("Menu must be fully restored after Back", closing.last().all { it == AndroidColor.RED })

            // Align the recordings once because 360 ms ends between Compose frames and each
            // navigation action takes a frame to reach the transition.
            val meanError = (-2..2).minOf { offset ->
                closing.mapIndexed { index, frame ->
                    val openingIndex = (opening.lastIndex - index + offset).coerceIn(opening.indices)
                    colorDifference(frame, opening[openingIndex])
                }.average()
            }
            assertTrue(
                "Back should retrace the slide and fade. Mean RGB error: $meanError",
                meanError < 12,
            )
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun captureAnimation() = List(25) {
        compose.mainClock.advanceTimeByFrame()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        // A scanline records both the position of each moving edge and the color at each alpha.
        IntArray(64) { sample -> bitmap.getPixel(bitmap.width * sample / 64, bitmap.height / 2) }
    }

    private fun colorDifference(first: IntArray, second: IntArray): Double =
        first.indices.map { index ->
            val left = first[index]
            val right = second[index]
            abs(AndroidColor.red(left) - AndroidColor.red(right)) +
                abs(AndroidColor.green(left) - AndroidColor.green(right)) +
                abs(AndroidColor.blue(left) - AndroidColor.blue(right))
        }.average() / 3
}
