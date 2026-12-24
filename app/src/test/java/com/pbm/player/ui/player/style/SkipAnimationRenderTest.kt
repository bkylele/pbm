package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.pbm.player.playback.SkipDirection
import com.pbm.player.ui.player.NowPlayingArtwork
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.style.StyleLab.bitmap
import com.pbm.player.ui.player.style.StyleLab.loadImages
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Before
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Filmstrips of every skip animation, played by the player's own artwork, in `app/build/screenshots/styles/`. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-hdpi")
class SkipAnimationRenderTest(private val animation: SkipAnimation) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun animations() = SkipAnimation.entries
    }

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun loadNativeBufferClassesOnTheMainThread() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    @Test
    fun filmstrip() {
        val covers = StyleLab.covers()
        val cover = when (animation) {
            SkipAnimation.Jukebox -> CoverShape.Vinyl
            else -> CoverShape.Rounded
        }
        var state by mutableStateOf(StyleLab.state(covers, 0))
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(Modifier.testTag("lab"), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp)) {
                        NowPlayingArtwork(
                            state, PlayerGestures.Default, {},
                            modifier = Modifier.fillMaxWidth(),
                            coverModifier = Modifier.padding(horizontal = 32.dp).aspectRatio(1f),
                            style = PlayerStyle(cover = cover, skip = animation),
                        )
                    }
                }
            }
        }
        val lab = compose.onNodeWithTag("lab")
        compose.loadImages(lab)
        compose.mainClock.autoAdvance = false
        val frames = mutableListOf("at rest" to lab.bitmap())
        fun play(index: Int, direction: SkipDirection, label: String, count: Int) {
            state = StyleLab.state(covers, index, direction)
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            for (i in 1..count) {
                repeat(2) { compose.mainClock.advanceTimeByFrame() }
                frames += "$label ${i * 32} ms" to lab.bitmap()
            }
            compose.mainClock.advanceTimeBy(1_500)
        }
        play(1, SkipDirection.Forward, "next", 20)
        frames += "at rest" to lab.bitmap()
        play(0, SkipDirection.Backward, "previous", 12)
        StyleLab.sheet("skip-$animation", frames, columns = 7, scale = 0.42f)
    }
}
