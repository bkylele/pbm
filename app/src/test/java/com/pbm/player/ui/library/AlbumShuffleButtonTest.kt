package com.pbm.player.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.pbm.player.data.Album
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Albums tab has the Songs tab's shuffle button, which shuffles the albums it shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AlbumShuffleButtonTest {
    @get:Rule
    val compose = createComposeRule()

    // 3,000 songs in 300 albums.
    private val tracks = List(3_000) { index ->
        val album = (index / 10).toString().padStart(4, '0')
        Track("$index", Uri.EMPTY, "Song $index", "Artist ${index / 30}", "Album $album", 200_000, trackNumber = index % 10 + 1, path = "$index.mp3")
    }
    private val library = MusicLibrary(tracks)
    private val state = LibraryUiState(
        folderName = "Music",
        library = library,
        tracks = tracks,
        albums = library.albums,
        artists = library.artists,
    )
    private val shuffled = mutableListOf<List<Album>>()

    /** The list of the tab on screen (the pager itself scrolls horizontally). */
    private val tabList = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @Before
    fun warmUpNativeGraphics() {
        // Loads the native buffer classes on this thread, so freeing a disposed pane later can't abort.
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    private fun show() = compose.setContent {
        PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}, onShuffleAlbums = { shuffled += it }) }
    }

    @Test
    fun theAlbumsTabHasTheSongsTabsShuffleButton() {
        show()
        val songsButton = compose.onNodeWithContentDescription("Shuffle").assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        compose.onNodeWithContentDescription("Albums").performClick()
        val albumsButton = compose.onNodeWithContentDescription("Shuffle albums").assertIsDisplayed()

        // The same button in the same place.
        assertEquals(songsButton, albumsButton.fetchSemanticsNode().boundsInRoot)
        albumsButton.performClick()
        assertEquals(listOf(library.albums), shuffled)
    }

    @Test
    fun itShufflesTheAlbumsASearchLeaves() {
        show()
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithContentDescription("Search songs, albums, artists").performTextReplacement("Album 001")
        // The search runs in the background: wait for the first albums to give way to the results.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Album 0000").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Album 0010").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("Shuffle albums").performClick()

        assertEquals((10..19).map { "Album 00$it" }, shuffled.single().map { it.title })
    }

    @Test
    fun theLastAlbumsStayClearOfTheButton() {
        show()
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNode(tabList).performScrollToIndex(library.albums.size)
        repeat(3) { compose.onNode(tabList).performTouchInput { swipeUp() } }

        val button = compose.onNodeWithContentDescription("Shuffle albums").fetchSemanticsNode().boundsInRoot
        val lastAlbum = compose.onNodeWithText("Album 0299").fetchSemanticsNode().boundsInRoot
        assertTrue("last album at $lastAlbum, button at $button", lastAlbum.bottom <= button.top)
    }

    @Test
    fun selectingAlbumsHidesTheButton() {
        show()
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNodeWithText("Album 0000").performTouchInput { longClick() }

        compose.onNodeWithContentDescription("Shuffle albums").assertDoesNotExist()
    }
}
