package com.pbm.player.ui.library

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class DetailTrackSelectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val first = Track("1", Uri.EMPTY, "First Song", "Artist", "First Album", 1000, trackNumber = 1, discNumber = 1, year = 2000)
    private val second = first.copy(id = "2", title = "Second Song", discNumber = 2)
    private val third = first.copy(id = "3", title = "Third Song", album = "Second Album", year = 2001)
    private val library = MusicLibrary(listOf(third, second, first))

    @Test
    fun albumQueuesSelectedSongsInDiscOrderAndTemporarilyDisablesSwipes() {
        var queuedTracks = emptyList<Track>()
        var playedIndex = -1
        var swipes = 0
        compose.setContent {
            PbmTheme {
                AlbumScreen(
                    album = library.albums.first(),
                    loading = false,
                    currentTrackId = null,
                    onBack = {},
                    onTrackClick = { playedIndex = it },
                    onShufflePlay = {},
                    onPlayAll = {},
                    trackActions = TrackActions(onSwipe = { _, _ -> swipes++ }, queueSelected = { queuedTracks = it }),
                    onQueueAlbum = {},
                )
            }
        }

        val firstRow = compose.onNodeWithText(first.title)
        val secondRow = compose.onNodeWithText(second.title)
        secondRow.performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        firstRow.performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        firstRow.performTouchInput { swipeLeft() }
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add to queue").performClick()

        assertEquals(listOf(first, second), queuedTracks)
        assertEquals(-1, playedIndex)
        assertEquals(0, swipes)
        compose.onNodeWithContentDescription("Clear selection").assertDoesNotExist()
        firstRow.performTouchInput { swipeLeft() }
        secondRow.performClick()
        assertEquals(1, swipes)
        assertEquals(1, playedIndex)
    }

    @Test
    fun artistPlaysSelectedSongsAcrossAlbumsAndCanCancelOnScreenOrWithBack() {
        var playedTracks = emptyList<Track>()
        compose.setContent {
            PbmTheme {
                ArtistScreen(
                    artist = library.artists.single(),
                    loading = false,
                    currentTrackId = null,
                    onBack = {},
                    onAlbumClick = {},
                    onTrackClick = {},
                    onShufflePlay = {},
                    onPlayAll = {},
                    trackActions = TrackActions(playSelected = { playedTracks = it }),
                )
            }
        }

        val firstRow = compose.onNodeWithText(first.title)
        val thirdRow = compose.onNodeWithText(third.title)
        firstRow.performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.onNodeWithText("Artist").assertIsDisplayed()

        firstRow.performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Artist").assertIsDisplayed()

        thirdRow.performTouchInput { longClick() }
        firstRow.performClick()
        compose.onNodeWithText(second.title).performClick()
        compose.onNodeWithText(second.title).performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").performClick()

        assertEquals(listOf(first, third), playedTracks)
        compose.onNodeWithText("Artist").assertIsDisplayed()
    }

    /** The songs of others come after the artist's own, and every row plays its own song. */
    @Test
    fun anArtistsPageShowsWhatTheyAppearOn() {
        val guestSong = first.copy(id = "9", title = "Elsewhere", artist = "Host feat. Artist", albumArtist = "Host", album = "Hosted")
        val mixed = MusicLibrary(library.tracks + guestSong)
        var shown by mutableStateOf(mixed.artistNamed("Artist")!!)
        var played = -1
        compose.setContent {
            PbmTheme { ArtistScreen(shown, false, null, {}, {}, { played = it }, {}, {}, library = mixed) }
        }
        val list = compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Shuffle")))
        list.performScrollToNode(hasText("Elsewhere"))
        compose.onNodeWithText("Appears on").assertIsDisplayed()
        compose.onNodeWithText("Host feat. Artist • Hosted").assertIsDisplayed()
        compose.onNodeWithText("Elsewhere").performClick()
        assertEquals(guestSong, shown.tracks[played])

        // Someone without an album has only that section.
        val duo = MusicLibrary(listOf(guestSong.copy(artist = "Host feat. Visitor")))
        shown = duo.artistNamed("Visitor")!!
        compose.waitForIdle()
        compose.onNodeWithText("1 song").assertIsDisplayed()
        compose.onNodeWithText("Appears on").assertIsDisplayed()
        compose.onNodeWithText("Albums").assertDoesNotExist()
        compose.onNodeWithText("Songs").assertDoesNotExist()
        compose.onNodeWithText("Elsewhere").performClick()
        assertEquals(0, played)
    }

    @Test
    fun selectionSurvivesVerticalScrollingAndOffscreenRowsInLargeAlbum() {
        val tracks = List(3_000) { index ->
            first.copy(id = "large-$index", title = "Track ${index + 1}", trackNumber = index + 1)
        }
        val album = library.albums.first().copy(tracks = tracks)
        var queuedTracks = emptyList<Track>()
        compose.setContent {
            PbmTheme {
                AlbumScreen(
                    album = album,
                    loading = false,
                    currentTrackId = null,
                    onBack = {},
                    onTrackClick = {},
                    onShufflePlay = {},
                    onPlayAll = {},
                    trackActions = TrackActions(queueSelected = { queuedTracks = it }),
                )
            }
        }

        val firstRow = compose.onNodeWithText(tracks.first().title)
        firstRow.performTouchInput { longClick() }
        compose.onRoot().performTouchInput { swipeUp() }
        firstRow.assertIsNotDisplayed()
        compose.onNodeWithText("1 selected").assertIsDisplayed()

        // The header is the only additional item while selection is active.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(tracks.size)
        compose.onNodeWithText(tracks.last().title).performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add to queue").performClick()

        assertEquals(listOf(tracks.first(), tracks.last()), queuedTracks)
    }
}
