package com.pbm.player.ui.library

import android.graphics.Bitmap
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.theme.PbmTheme
import java.nio.ByteBuffer
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Search is a button in the top bar; its field takes room from the lists only while it is open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LibrarySearchTest {
    @get:Rule
    val compose = createComposeRule()

    private val tracks = List(3_000) { index ->
        val n = index.toString().padStart(4, '0')
        Track("$index", Uri.EMPTY, "Song $n", "Artist ${index / 30}", "Album ${index / 10}", 200_000, path = "$index.mp3")
    }
    private val library = MusicLibrary(tracks)
    private val full = LibraryUiState(
        folderName = "Music", library = library, tracks = library.tracks, albums = library.albums, artists = library.artists,
    )
    private var state by mutableStateOf(full)
    private lateinit var back: OnBackPressedDispatcher

    private val button get() = compose.onNodeWithContentDescription("Search")
    private val closeButton get() = compose.onNodeWithContentDescription("Close search")
    private val field get() = compose.onNodeWithContentDescription("Search songs, albums, artists")

    @Before
    fun warmUpNativeGraphics() {
        // Loads the native buffer classes on this thread, so freeing a disposed pane later can't abort.
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }

    private fun show() = compose.setContent {
        back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) }
    }

    private fun firstSongsTop() = compose.onNodeWithText("Song 0000").getBoundsInRoot().top

    private fun keyboardIsOpen() =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(InputMethodManager::class.java)).isSoftInputVisible

    private fun waitForCount(count: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(count).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theFieldOpensFromAButtonBesideSettingsAndGivesItsRoomBack() {
        show()
        field.assertDoesNotExist()
        val search = button.assertIsDisplayed().getBoundsInRoot()
        val settings = compose.onNodeWithContentDescription("Settings").getBoundsInRoot()
        // Buttons are 40 dp wide in a touch target of 48 dp, so neighbors are 8 dp apart.
        assertEquals("left of it, with nothing between", 8f, (settings.left - search.right).value, 1f)
        assertEquals("in the same row", settings.top.value, search.top.value, 1f)
        val closed = firstSongsTop()

        button.performClick()
        field.assertIsDisplayed().assertIsFocused()
        assertTrue("ready for typing", keyboardIsOpen())
        val gained = firstSongsTop() - closed
        println("The list is ${gained.value} dp taller while search is closed")
        assertTrue("$gained", gained > 56.dp)

        closeButton.performClick()
        field.assertDoesNotExist()
        assertFalse(keyboardIsOpen())
        assertEquals(closed.value, firstSongsTop().value, 0.5f)
    }

    @Test
    fun closingItShowsTheWholeLibraryAgain() {
        show()
        button.performClick()
        field.performTextInput("Song 001")
        waitForCount("10 songs")

        closeButton.performClick()
        compose.onNodeWithText("3000 songs").assertIsDisplayed()
        button.performClick()
        compose.onNodeWithText("Song 001").assertDoesNotExist()
        compose.onNodeWithText("3000 songs").assertIsDisplayed()
    }

    @Test
    fun backEndsTheSelectionThenTheSearch() {
        show()
        button.performClick()
        field.performTextInput("Song 001")
        waitForCount("10 songs")
        compose.onNodeWithText("Song 0012").performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()

        compose.runOnUiThread { back.onBackPressed() }
        compose.onNodeWithText("1 selected").assertDoesNotExist()
        field.assertTextContains("Song 001")

        compose.runOnUiThread { back.onBackPressed() }
        field.assertDoesNotExist()
        compose.onNodeWithText("3000 songs").assertIsDisplayed()
        compose.runOnUiThread { assertFalse("the next one leaves the app", back.hasEnabledCallbacks()) }
    }

    /** After rotating or coming back from an album, without the keyboard jumping up again. */
    @Test
    fun anOpenSearchIsRestoredWithoutTheKeyboard() {
        val tester = StateRestorationTester(compose)
        tester.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }
        button.performClick()
        field.performTextInput("Song 001")
        waitForCount("10 songs")

        tester.emulateSavedInstanceStateRestore()
        waitForCount("10 songs")
        field.assertIsDisplayed().assertTextContains("Song 001").assertIsNotFocused()
    }

    /** Coming back from an album opened from the results: the results are searched for again. */
    @Test
    fun aRestoredSearchNeverShowsTheWholeLibrary() {
        val tester = StateRestorationTester(compose)
        tester.setContent { PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) } }
        button.performClick()
        field.performTextInput("Song 01")
        waitForCount("100 songs")
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasScrollToIndexAction())).performScrollToIndex(51)
        compose.onNodeWithText("Song 0150").assertIsDisplayed()

        // Every thread a search could run on is kept busy, so it can't finish before the screen is looked at.
        val threads = maxOf(2, Runtime.getRuntime().availableProcessors())
        val busy = CountDownLatch(threads)
        val release = CountDownLatch(1)
        repeat(threads) {
            CoroutineScope(Dispatchers.Default).launch {
                busy.countDown()
                release.await()
            }
        }
        try {
            assertTrue(busy.await(5, TimeUnit.SECONDS))
            tester.emulateSavedInstanceStateRestore()
            field.assertTextContains("Song 01")
            compose.onNodeWithText("Song 0050").assertDoesNotExist()
        } finally {
            release.countDown()
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Song 0150").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Song 0150").assertIsDisplayed()
    }

    @Test
    fun accentsDoNotMatterAndWordsMayBeAnywhereWhenNothingHasTheWholeText() {
        fun song(id: String, title: String, artist: String, album: String) =
            Track(id, Uri.EMPTY, title, artist, album, albumArtist = artist, path = "$id.mp3")
        val halo = song("1", "Halo", "Beyoncé", "I Am")
        val yellow = song("2", "Yellow", "Coldplay", "Parachutes")
        val anthem = song("3", "Coldplay Yellow Tribute", "Cover Band", "Covers")
        val music = MusicLibrary(listOf(halo, yellow, anthem))
        val entries = LibraryEntries(music.tracks, music.albums, music.artists, favorites = listOf(yellow))
        fun titles(query: String) = entries.search(query).tracks.map { it.title }.toSet()

        val accentless = entries.search("beyonce")
        assertEquals(listOf("Halo"), accentless.tracks.map { it.title })
        assertEquals(listOf("I Am"), accentless.albums.map { it.title })
        assertEquals(listOf("Beyoncé"), accentless.artists.map { it.name })
        assertEquals(setOf("Halo"), titles("HÁLO"))

        val words = entries.search("yellow by coldplay")
        assertEquals(setOf("Yellow", "Coldplay Yellow Tribute"), words.tracks.map { it.title }.toSet())
        assertEquals(setOf("Parachutes", "Covers"), words.albums.map { it.title }.toSet())
        assertEquals(setOf("Coldplay", "Cover Band"), words.artists.map { it.name }.toSet())
        assertEquals(listOf("Yellow"), words.favorites.map { it.title })

        // Something has the whole text, so the words apart don't count.
        assertEquals(setOf("Coldplay Yellow Tribute"), titles("coldplay yellow"))
        assertEquals(emptySet<String>(), titles("by"))
        assertEquals(emptySet<String>(), titles("yellow nothing"))
    }

    @Test
    fun withoutALibraryThereIsNothingToSearch() {
        state = LibraryUiState()
        show()
        button.assertDoesNotExist()
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()

        state = full
        button.assertIsDisplayed()
    }
}
