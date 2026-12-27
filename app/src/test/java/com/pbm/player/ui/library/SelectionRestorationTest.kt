package com.pbm.player.ui.library

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A multi-selection survives the activity being recreated (rotation, folding) and the screen
 * leaving the composition (Now Playing opened over it), and a rescan only drops what is gone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SelectionRestorationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val tracks = List(6) { index ->
        Track(
            "$index", Uri.EMPTY, "Song $index", "Artist ${index / 3}", "Album ${index / 3}", 200_000,
            trackNumber = index % 3 + 1, discNumber = 1, path = "$index.mp3",
        )
    }

    private fun libraryState(tracks: List<Track>) = MusicLibrary(tracks).let { library ->
        LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = library.tracks,
            albums = library.albums,
            artists = library.artists,
        )
    }

    /** The six lists with a selection, each with an entry to hold down. */
    private enum class SelectableList(val entry: String) {
        Songs("Song 1"), Albums("Album 1"), Artists("Artist 1"), Favorites("Song 1"), AlbumPage("Song 1"), ArtistPage("Song 1")
    }

    @Test
    fun onEveryListHoldingSelectsAndTheSelectionSurvivesRecreationUntilBack() {
        val tester = StateRestorationTester(compose)
        val state = libraryState(tracks).copy(favorites = tracks, favoriteSongs = FavoriteSongs().plus(tracks, nowMs = 1))
        var shown by mutableStateOf(SelectableList.Songs)
        tester.setContent {
            PbmTheme {
                key(shown) {
                    when (shown) {
                        SelectableList.AlbumPage -> AlbumScreen(state.albums.first(), false, null, {}, {}, {}, {})
                        SelectableList.ArtistPage -> ArtistScreen(state.artists.first(), false, null, {}, {}, {}, {}, {})
                        else -> LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {})
                    }
                }
            }
        }
        for (list in SelectableList.entries) {
            shown = list
            if (list <= SelectableList.Favorites) compose.onNodeWithContentDescription(list.name).performClick()
            // The pages show the first album and artist, which have songs 0 to 2.
            compose.onNodeWithText(list.entry).performTouchInput { longClick() }
            compose.onNodeWithText("1 selected").assertIsDisplayed()

            tester.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("1 selected").assertIsDisplayed()

            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("1 selected").assertDoesNotExist()
            tester.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("1 selected").assertDoesNotExist()
            compose.onNodeWithText(list.entry).assertIsDisplayed()
        }
    }

    @Test
    fun librarySongSelectionSurvivesRecreationAndLoadingAndDropsOnlyRemovedSongs() {
        val tester = StateRestorationTester(compose)
        var state by mutableStateOf(libraryState(tracks))
        var queued = emptyList<Track>()
        tester.setContent {
            PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}, trackActions = TrackActions(queueSelected = { queued = it })) }
        }
        compose.onNodeWithText("Song 1").performTouchInput { longClick() }
        compose.onNodeWithText("Song 4").performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        // Recreated before the library is back (Android restarted the app): nothing is dropped yet.
        state = LibraryUiState(folderName = "Music", isLoading = true)
        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        // The library loads without song 4 (deleted meanwhile).
        state = libraryState(tracks - tracks[4])
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add to queue").performClick()
        assertEquals(listOf(tracks[1]), queued)
    }

    @Test
    fun libraryAlbumSelectionKeepsItsTabAcrossRecreation() {
        val tester = StateRestorationTester(compose)
        val state = libraryState(tracks)
        var played = emptyList<Track>()
        tester.setContent {
            PbmTheme { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}, trackActions = TrackActions(playSelected = { played = it })) }
        }
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNodeWithText("Album 1").performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").performClick()
        assertEquals(tracks.subList(3, 6), played)
    }

    @Test
    fun albumPageSelectionSurvivesRecreationWhileTheLibraryLoads() {
        val tester = StateRestorationTester(compose)
        val fullAlbum = MusicLibrary(tracks).albums.first { it.title == "Album 0" }
        var album by mutableStateOf<Album?>(fullAlbum)
        var loading by mutableStateOf(false)
        var queued = emptyList<Track>()
        tester.setContent {
            PbmTheme {
                AlbumScreen(album, loading, null, {}, {}, {}, {}, trackActions = TrackActions(queueSelected = { queued = it }))
            }
        }
        compose.onNodeWithText("Song 2").performTouchInput { longClick() }
        compose.onNodeWithText("Song 0").performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        // After Android restarted the app the page has no album until the library is back.
        album = null
        loading = true
        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()

        // The rescan no longer has song 0.
        album = MusicLibrary(tracks - tracks[0]).albums.first { it.title == "Album 0" }
        loading = false
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add to queue").performClick()
        assertEquals(listOf(tracks[2]), queued)
    }

    @Test
    fun artistPageSelectionSurvivesRecreation() {
        val tester = StateRestorationTester(compose)
        val artist: Artist = MusicLibrary(tracks).artists.first { it.name == "Artist 1" }
        var played = emptyList<Track>()
        tester.setContent {
            PbmTheme {
                ArtistScreen(artist, false, null, {}, {}, {}, {}, {}, trackActions = TrackActions(playSelected = { played = it }))
            }
        }
        compose.onNodeWithText("Song 5").performTouchInput { longClick() }
        compose.onNodeWithText("Song 3").performClick()

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").performClick()
        assertEquals(listOf(tracks[3], tracks[5]), played)
    }
}
