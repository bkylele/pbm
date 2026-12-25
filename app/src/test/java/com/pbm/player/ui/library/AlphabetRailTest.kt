package com.pbm.player.ui.library

import android.net.Uri
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sectionLabel
import com.pbm.player.data.sortSongs
import com.pbm.player.ui.components.ALPHABET_INDEX_TAG
import com.pbm.player.ui.theme.PbmTheme
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The library screen shows the alphabet rail that comes with its state ([LibraryUiState.songSections])
 * instead of going through the whole list while composing; only search results get a rail of
 * their own, worked out in the background.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AlphabetRailTest {
    @get:Rule
    val compose = createComposeRule()

    /** 50 songs under each of A, M, Z and the catch-all (digits). */
    private val tracks = listOf("Aster", "Mango", "Zebra", "400").flatMap { prefix ->
        List(50) { index ->
            val n = index.toString().padStart(2, '0')
            Track("$prefix$n", Uri.EMPTY, "$prefix $n", "$prefix Artist", "$prefix Album")
        }
    }
    private val library = MusicLibrary(tracks)
    private val sorted = sortSongs(tracks, SortOrder(SongSortKey.Title), library.artistNames, library.titleSortPrefixes)

    // The pager may keep a sliver of the neighboring tab at the edge of the viewport.
    private val inCurrentTab = SemanticsMatcher("Fully visible horizontally") {
        it.boundsInRoot.width > 0 && it.boundsInRoot.width == it.size.width.toFloat()
    }

    private fun show(songSections: AlphabetSections<Track>) {
        val state = LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = sorted,
            albums = library.albums,
            artists = library.artists,
            songSections = songSections,
        )
        compose.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }
    }

    private fun railActions() = compose.onAllNodesWithTag(ALPHABET_INDEX_TAG).filterToOne(inCurrentTab)
        .fetchSemanticsNode().config[SemanticsActions.CustomActions]

    private fun rail() = railActions().map { it.label.removePrefix("Jump to ") }

    private fun search(query: String) =
        compose.onNodeWithContentDescription("Search songs, albums, artists").performTextReplacement(query)

    @Test
    fun theRailComesWithTheStateInsteadOfBeingWorkedOutOnScreen() {
        // Not the list's real rail (#, A, M, Z): the screen shows the one it is given, as is.
        show(AlphabetSections(sorted) { "Q" })
        assertEquals(listOf("Q"), rail())
    }

    @Test
    fun searchResultsGetTheirOwnRailWorkedOutOffTheMainThread() {
        val readers = Collections.synchronizedSet(HashSet<Thread>())
        show(AlphabetSections(sorted) { readers += Thread.currentThread(); sectionLabel(it, SongSortKey.Title) })
        assertEquals(listOf("#", "A", "M", "Z"), rail())

        compose.onNodeWithContentDescription("Search").performClick()
        readers.clear()
        search("e") // "Aster" and "Zebra"
        compose.waitUntil(5_000) { rail() == listOf("A", "Z") }
        assertTrue(readers.isNotEmpty())
        assertFalse("the main thread worked out the rail", Looper.getMainLooper().thread in readers)
        compose.runOnIdle { assertTrue(railActions().last().action()) }
        compose.onNodeWithText("Zebra 00").assertIsDisplayed()

        // Without a search, the state's rail is back right away, not worked out again.
        readers.clear()
        search("")
        assertEquals(listOf("#", "A", "M", "Z"), rail())
        assertTrue(readers.isEmpty())
    }
}
