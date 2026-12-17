package com.pbm.player.ui.player

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.Options
import com.pbm.player.data.ArtworkSource
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.ui.components.playerArtworkRequest
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class NowPlayingArtworkTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun artworkShowsPauseUntilPlaybackResumesThenFadesThePlayIcon() {
        var playing by mutableStateOf(true)
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun togglePlayPause() { playing = !playing }
        }
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(
                    state = PlayerUiState(currentTrackId = "1", isPlaying = playing),
                    actions = actions,
                    onCollapse = {},
                    gestures = PlayerGestures(artworkDoubleTap = PlayerGestureAction.None),
                )
            }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        fun badgePixel(offsetDp: Int = 0): Int {
            val bitmap = artwork.captureToImage().asAndroidBitmap()
            val offsetPx = (offsetDp * compose.density.density).toInt()
            return bitmap.getPixel(bitmap.width / 2 + offsetPx, bitmap.height / 2)
        }
        val playingPixel = badgePixel()
        compose.mainClock.autoAdvance = false

        artwork.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals("Pause bar stays visible", Color.WHITE, badgePixel(offsetDp = -7))
        assertNotEquals("Pause has a gap between its bars", Color.WHITE, badgePixel())

        Snapshot.withMutableSnapshot { playing = true }
        compose.mainClock.advanceTimeBy(160)
        assertEquals("Resume shows a play triangle", Color.WHITE, badgePixel())

        compose.mainClock.advanceTimeBy(240)
        val fadingPixel = badgePixel()
        assertNotEquals("The play triangle fades below full opacity", Color.WHITE, fadingPixel)
        assertNotEquals("The play triangle is still fading", playingPixel, fadingPixel)

        compose.mainClock.advanceTimeBy(1_000)
        assertEquals("The play icon fades back to the artwork", playingPixel, badgePixel())
    }

    @Test
    fun artworkAnimatesPlayPauseAndKeepsItsPausedScaleAcrossAnArtworkSwipe() {
        val queue = listOf(QueueEntry("1", "1", "Song 1", null), QueueEntry("2", "2", "Song 2", null))
        var playing by mutableStateOf(true)
        var index by mutableStateOf(0)
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun togglePlayPause() { playing = !playing }
            override fun skipToNext() { index++ }
        }
        compose.setContent {
            val current = queue[index]
            PbmTheme {
                NowPlayingScreen(
                    state = PlayerUiState(
                        currentTrackId = current.trackId,
                        currentEntryId = current.entryId,
                        title = current.title,
                        next = queue.getOrNull(index + 1),
                        isPlaying = playing,
                    ),
                    actions = actions,
                    onCollapse = {},
                    gestures = PlayerGestures(artworkDoubleTap = PlayerGestureAction.None),
                )
            }
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork")
        val cover = compose.onNodeWithTag(NOW_PLAYING_COVER_TAG, useUnmergedTree = true)
        fun widthOfCover() = cover.fetchSemanticsNode().boundsInRoot.width
        val playingWidth = widthOfCover()
        compose.mainClock.autoAdvance = false

        artwork.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(80)
        val shrinkingWidth = widthOfCover()
        compose.mainClock.advanceTimeBy(800)
        val pausedWidth = widthOfCover()
        assertTrue("Pause should animate through intermediate sizes", pausedWidth < shrinkingWidth && shrinkingWidth < playingWidth)

        artwork.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(1, index)
        assertEquals(pausedWidth, widthOfCover(), 0.5f)

        artwork.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(80)
        val growingWidth = widthOfCover()
        assertTrue("Resume should animate through intermediate sizes", pausedWidth < growingWidth && growingWidth < playingWidth)
        compose.mainClock.advanceTimeBy(800)
        assertEquals(playingWidth, widthOfCover(), 0.5f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theCoverIsDecodedAgainWhenItsPaneGrows() {
        val context = RuntimeEnvironment.getApplication()
        val image = Bitmap.createBitmap(1_600, 1_600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val file = File(context.cacheDir, "large-cover.png")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val cover = ArtworkSource.ImageFile(Uri.fromFile(file))
        var side by mutableStateOf(150.dp)
        compose.setContent {
            PbmTheme {
                Box(Modifier.size(side)) {
                    NowPlayingArtwork(
                        PlayerUiState(currentTrackId = "1", currentEntryId = "1", currentArtwork = cover, isPlaying = true),
                        PlayerGestures.Default,
                        onAction = {},
                        modifier = Modifier.fillMaxSize(),
                        coverModifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        val loader = SingletonImageLoader.get(context)
        val cache = checkNotNull(loader.memoryCache)
        val options = Options(context)
        val key = MemoryCache.Key(
            checkNotNull(loader.components.key(loader.components.map(cover, options), options)),
            playerArtworkRequest(context, cover).build().memoryCacheKeyExtras,
        )
        fun decodedWidth() = cache[key]?.image?.width ?: 0
        val small = with(compose.density) { 150.dp.roundToPx() }
        compose.waitUntil(5_000) { decodedWidth() >= small }

        // The unfolded player pane widens (say from 1:2 to 2:1): the cover gets sharper, not stretched.
        side = 400.dp
        compose.waitForIdle()
        val large = with(compose.density) { 400.dp.roundToPx() }
        compose.waitUntil(5_000) { decodedWidth() >= large }
    }
}
