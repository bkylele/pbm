package com.pbm.player.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Scanning the folder again from the library screen: pulling a tab down, or the button when nothing was found. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LibraryRescanTest {
    @get:Rule
    val compose = createComposeRule()

    private val library = MusicLibrary(listOf(Track("1", Uri.EMPTY, "Song", "Artist", "Album", 200_000)))
    private val full = LibraryUiState(
        folderName = "Music", library = library, tracks = library.tracks, albums = library.albums, artists = library.artists,
    )
    private var state by mutableStateOf(full)
    private var rescans = 0

    @Before
    fun warmUpNativeGraphics() {
        // Loads the native buffer classes on this thread, so freeing a disposed pane later can't abort.
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    private fun show() = compose.setContent {
        PbmTheme { LibraryScreen({ state }, { null }, {}, { rescans++ }, { _, _ -> }, {}) }
    }

    private fun pullDownOn(tab: String) {
        compose.onNodeWithContentDescription(tab).performClick()
        val before = rescans
        compose.onRoot().performTouchInput { swipe(center, center + Offset(0f, height * 0.4f), 500) }
        compose.waitForIdle()
        assertEquals("rescans from pulling down on $tab", before + 1, rescans)
    }

    @Test
    fun pullingDownScansAgainOnEveryTab() {
        state = full.copy(favorites = library.tracks, favoriteSongs = FavoriteSongs().plus(library.tracks, nowMs = 1))
        show()
        listOf("Songs", "Albums", "Artists", "Favorites").forEach(::pullDownOn)
    }

    @Test
    fun pullingDownScansAgainWithoutFavorites() {
        show()
        pullDownOn("Favorites")
    }

    @Test
    fun aScanThatFoundNothingCanBeRunAgain() {
        state = LibraryUiState(folderName = "Music")
        show()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, rescans)
    }
}
