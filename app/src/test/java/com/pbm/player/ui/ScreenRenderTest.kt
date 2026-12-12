package com.pbm.player.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.Track
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.RepeatMode
import com.pbm.player.ui.library.LibraryScreen
import com.pbm.player.ui.library.LibraryUiState
import com.pbm.player.ui.player.MiniPlayer
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen on the JVM (Robolectric), checks the key controls are wired, and saves a
 * screenshot of each to `app/build/screenshots/` for a quick visual check without a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val tracks = listOf(
        Track("1", Uri.EMPTY, "First Song", "Sample Artist", "Sample Album", 200_000),
        Track("2", Uri.EMPTY, "A rather long song title that does not fit on a single line", "Another Artist", null, 245_000),
        Track("3", Uri.EMPTY, "untitled-recording", null, null, 0),
    )

    private val playing = PlayerUiState(
        currentTrackId = "2",
        title = "A rather long song title that does not fit on a single line",
        artist = "Another Artist",
        isPlaying = true,
        positionMs = 61_000,
        durationMs = 245_000,
        shuffleEnabled = true,
        repeatMode = RepeatMode.All,
    )

    @Test
    fun libraryWithTracks() {
        var clickedIndex = -1
        var shuffled = false
        var playedAll = false
        render("library", darkTheme = false) {
            LibraryScreen(
                state = LibraryUiState(folderName = "Music", tracks = tracks),
                currentTrackId = "2",
                onChooseFolder = {},
                onRescan = {},
                onTrackClick = { clickedIndex = it },
                onShufflePlay = { shuffled = true },
                onPlayAll = { playedAll = true },
            )
        }
        compose.onNodeWithText("3 songs").assertIsDisplayed()
        compose.onNodeWithText("Shuffle").performClick()
        compose.onNodeWithText("Play").performClick()
        compose.onNodeWithText("First Song").performClick()
        assertEquals(true, shuffled)
        assertEquals(true, playedAll)
        assertEquals(0, clickedIndex)
    }

    @Test
    fun libraryWithoutFolder() {
        var choseFolder = false
        render("library_empty", darkTheme = false) {
            LibraryScreen(
                state = LibraryUiState(),
                currentTrackId = null,
                onChooseFolder = { choseFolder = true },
                onRescan = {},
                onTrackClick = {},
                onShufflePlay = {},
                onPlayAll = {},
            )
        }
        compose.onNodeWithText("Choose your music folder").assertIsDisplayed()
        compose.onNodeWithText("Choose folder").performClick()
        assertEquals(true, choseFolder)
    }

    @Test
    fun libraryStates() {
        var state by mutableStateOf(LibraryUiState(folderName = "Music", isLoading = true, scanProgress = ScanProgress(120, 2000)))
        var retried = false
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen(state, null, {}, { retried = true }, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("Reading 120 of 2000 songs…").assertIsDisplayed()
        snapshot("library_scanning")

        state = LibraryUiState(folderName = "Music", tracks = tracks, isRefreshing = true, scanProgress = ScanProgress(1, 3))
        compose.onNodeWithText("First Song").assertIsDisplayed()
        snapshot("library_refreshing")

        state = LibraryUiState(folderName = "Music", errorMessage = "This folder can no longer be read. Choose it again to grant access.")
        compose.onNodeWithText("Try again").performClick()
        assertEquals(true, retried)
        snapshot("library_error")
    }

    @Test
    fun nowPlaying() {
        val actions = RecordingActions()
        render("now_playing", darkTheme = true) {
            NowPlayingScreen(state = playing, actions = actions, onCollapse = {})
        }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Next track").performClick()
        compose.onNodeWithContentDescription("Previous track").performClick()
        compose.onNodeWithContentDescription("Shuffle").performClick()
        compose.onNodeWithContentDescription("Repeat").performClick()
        assertEquals(listOf("togglePlayPause", "skipToNext", "skipToPrevious", "toggleShuffle", "cycleRepeatMode"), actions.calls)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun nowPlayingOnASmallPhone() {
        render("now_playing_small", darkTheme = true) {
            NowPlayingScreen(state = playing, actions = NoOpPlayerActions, onCollapse = {})
        }
        // The artwork shrinks; every control stays on screen.
        listOf("Shuffle", "Previous track", "Pause", "Next track", "Repeat").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun nowPlayingLandscape() {
        render("now_playing_landscape", darkTheme = false) {
            NowPlayingScreen(state = playing.copy(artworkData = sampleArtwork()), actions = NoOpPlayerActions, onCollapse = {})
        }
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        compose.onNodeWithContentDescription("Repeat").assertIsDisplayed()
    }

    /** A small PNG standing in for embedded album art. */
    private fun sampleArtwork(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (x in 0 until 64) for (y in 0 until 64) bitmap.setPixel(x, y, android.graphics.Color.rgb(x * 4, 80, y * 4))
        return java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test
    fun miniPlayer() {
        var expanded = false
        render("mini_player", darkTheme = false, fullScreen = false) {
            MiniPlayer(state = playing, actions = NoOpPlayerActions, onClick = { expanded = true })
        }
        compose.onNodeWithText("Another Artist").performClick()
        assertEquals(true, expanded)
    }

    private fun render(name: String, darkTheme: Boolean, fullScreen: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent {
            PbmTheme(darkTheme = darkTheme, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (fullScreen) content() else Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { content() }
                }
            }
        }
        snapshot(name)
    }

    private fun snapshot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private class RecordingActions : PlayerActions {
        val calls = mutableListOf<String>()
        override fun playTracks(tracks: List<Track>, startIndex: Int) { calls += "playTracks" }
        override fun shufflePlay(tracks: List<Track>) { calls += "shufflePlay" }
        override fun playAll(tracks: List<Track>) { calls += "playAll" }
        override fun togglePlayPause() { calls += "togglePlayPause" }
        override fun skipToNext() { calls += "skipToNext" }
        override fun skipToPrevious() { calls += "skipToPrevious" }
        override fun seekTo(positionMs: Long) { calls += "seekTo" }
        override fun toggleShuffle() { calls += "toggleShuffle" }
        override fun cycleRepeatMode() { calls += "cycleRepeatMode" }
    }
}
