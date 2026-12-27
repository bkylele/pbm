package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tapping the title scrolls the tab on screen to the top, and a search scrolls every tab; a tab
 * the pager disposed and brings back keeps its place unless a request came in meanwhile.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LibraryScrollToTopTest {
    @get:Rule
    val compose = createComposeRule()

    private val tracks = List(3_000) { index ->
        val n = index.toString().padStart(4, '0')
        Track("$index", Uri.EMPTY, "Song $n", "Artist ${index / 30}", "Album $n", 200_000, path = "$index.mp3")
    }
    private val library = MusicLibrary(tracks)
    private val state = LibraryUiState(
        folderName = "Music",
        library = library,
        tracks = tracks,
        albums = library.albums,
        artists = library.artists,
        favorites = tracks,
        favoriteSongs = FavoriteSongs().plus(tracks, nowMs = 1),
    )

    /** The list of the tab on screen (the pager itself scrolls horizontally). */
    private val tabList = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @Test
    fun aTabKeepsItsPlaceWhenItComesBackAfterAScrollToTop() {
        compose.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }

        // The header is item 0, so a song's index in the list is one more than in the library.
        compose.onNode(tabList).performScrollToIndex(1_501)
        compose.onNodeWithText("PBM").performClick()
        compose.onNodeWithText("Song 0000").assertIsDisplayed()
        compose.onNode(tabList).performScrollToIndex(1_501)
        compose.onNodeWithText("Song 1500").assertIsDisplayed()

        // A title tap on another tab scrolls only that tab.
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNode(tabList).performScrollToIndex(1_001)
        compose.onNodeWithText("PBM").performClick()
        compose.onNodeWithText("Album 0000").assertIsDisplayed()

        compose.onNodeWithContentDescription("Songs").performClick()
        compose.onNodeWithText("Song 1500").assertIsDisplayed()
        compose.onNodeWithContentDescription("Artists").performClick()
        compose.onNodeWithContentDescription("Songs").performClick()
        compose.onNodeWithText("Song 1500").assertIsDisplayed()
    }

    @Test
    fun theTitleTakesEveryTabToItsTop() {
        compose.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }
        fun scrolled() = compose.onNode(tabList).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        for (tab in LibraryTab.entries) {
            val name = RuntimeEnvironment.getApplication().getString(tab.title)
            compose.onNodeWithContentDescription(name).performClick()
            compose.onNode(tabList).performScrollToIndex(90) // There are 100 artists.
            assertTrue("$name didn't scroll", scrolled() > 0f)
            compose.onNodeWithText("PBM").performClick()
            compose.waitForIdle()
            assertEquals(name, 0f, scrolled(), 0f)
        }
    }

    @Test
    fun aSearchMadeWhileATabWasAwayStillTakesItToTheTop() {
        compose.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNode(tabList).performScrollToIndex(1_001)
        compose.onNodeWithText("Album 0000").assertDoesNotExist()

        compose.onNodeWithContentDescription("Songs").performClick()
        compose.onNodeWithContentDescription("Search").performClick()
        // Matches every song and album ("Album ..."), so the Albums tab keeps all its entries.
        compose.onNodeWithContentDescription("Search songs, albums, artists").performTextReplacement("al")
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Album 0000").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Album 0000").assertIsDisplayed()
    }
}
