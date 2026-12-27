package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sortFavorites
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Hearts on the library's tabs and the album page: giving them, taking them off, and the Favorites tab. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class FavoritesTabTest {
    @get:Rule
    val compose = createComposeRule()

    private fun song(n: Int, title: String, album: String) =
        Track("$n", Uri.EMPTY, title, "Artist", album, 200_000, trackNumber = n)

    private val tracks = listOf(song(1, "Apple", "Fruit"), song(2, "Banana", "Fruit"), song(3, "Carrot", "Roots"))
    private val library = MusicLibrary(tracks)
    private var favorites by mutableStateOf(FavoriteSongs())
    private var sort by mutableStateOf(SortOrder(FavoriteSortKey.DateHearted, reversed = true))
    private val changes = mutableListOf<Pair<List<String>, Boolean>>()
    private var played: Pair<List<String>, Int>? = null
    private var shuffled: List<String>? = null

    private fun setFavorite(songs: List<Track>, favorite: Boolean) {
        changes += songs.map { it.title } to favorite
        favorites = if (favorite) favorites.plus(songs, nowMs = changes.size.toLong()) else favorites.minus(songs.mapTo(HashSet()) { it.id })
    }

    private fun showLibrary() = compose.setContent {
        PbmTheme {
            LibraryScreen(
                state = {
                    LibraryUiState(
                        folderName = "Music", library = library, tracks = tracks, albums = library.albums, artists = library.artists,
                        favorites = sortFavorites(tracks, favorites, sort), favoriteSongs = favorites, favoriteSort = sort,
                    )
                },
                currentTrackId = { null },
                onChooseFolder = {},
                onRescan = {},
                onTrackClick = { _, _ -> error("Played from the Songs tab") },
                onShufflePlay = {},
                onFavoriteSortChange = { sort = it },
                trackActions = TrackActions(setFavorite = ::setFavorite),
                onFavoriteClick = { songs, index -> played = songs.map { it.title } to index },
                onShuffleFavorites = { songs -> shuffled = songs.map { it.title } },
            )
        }
    }

    private fun openTab(name: String) = compose.onNodeWithContentDescription(name).performClick()

    @Test
    fun theTabListsOnlyHeartedSongsAndPlaysThem() {
        favorites = FavoriteSongs().plus(listOf(tracks[0]), nowMs = 1).plus(listOf(tracks[2]), nowMs = 2)
        showLibrary()
        openTab("Favorites")
        compose.onNodeWithText("2 songs").assertIsDisplayed()
        compose.onNodeWithText("Banana").assertDoesNotExist()
        compose.onNodeWithText("Apple").performClick()
        assertEquals(listOf("Carrot", "Apple") to 1, played) // The one hearted last comes first.
        compose.onNodeWithContentDescription("Shuffle").performClick()
        assertEquals(listOf("Carrot", "Apple"), shuffled)
    }

    @Test
    fun withoutFavoritesTheTabSaysHowToAddThem() {
        showLibrary()
        openTab("Favorites")
        compose.onNodeWithText("No favorites yet").assertIsDisplayed()
    }

    @Test
    fun aRowsHeartInTheTabTakesTheSongOff() {
        favorites = FavoriteSongs().plus(tracks, nowMs = 1)
        showLibrary()
        openTab("Favorites")
        compose.onAllNodesWithContentDescription("Remove from favorites").assertCountEquals(3).onFirst().performClick()
        assertEquals(listOf(listOf("Apple") to false), changes)
        compose.onNodeWithText("2 songs").assertIsDisplayed()
        compose.onNodeWithText("Apple").assertDoesNotExist()
    }

    @Test
    fun selectedSongsAreHeartedTogetherAndMarked() {
        favorites = FavoriteSongs().plus(listOf(tracks[1]), nowMs = 1)
        showLibrary()
        compose.onAllNodesWithContentDescription("Favorite").assertCountEquals(1)
        compose.onNodeWithText("Apple").performTouchInput { longClick() }
        compose.onNodeWithText("Banana").performClick()
        // One of the two isn't a favorite yet, so the heart adds.
        compose.onNodeWithContentDescription("Add to favorites").performClick()
        assertEquals(listOf(listOf("Apple", "Banana") to true), changes)
        compose.onNodeWithText("PBM").assertIsDisplayed() // The selection is over.
        compose.onAllNodesWithContentDescription("Favorite").assertCountEquals(2)

        compose.onNodeWithText("Apple").performTouchInput { longClick() }
        compose.onNodeWithText("Banana").performClick()
        compose.onNodeWithContentDescription("Remove from favorites").performClick()
        assertEquals(listOf("Apple", "Banana") to false, changes.last())
    }

    @Test
    fun selectedAlbumsHeartEverySongInThem() {
        showLibrary()
        openTab("Albums")
        compose.onNodeWithText("Fruit").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Add to favorites").performClick()
        assertEquals(listOf(listOf("Apple", "Banana") to true), changes)
    }

    @Test
    fun theSelectionBarFitsANarrowPhone() {
        showLibrary()
        compose.onNodeWithText("Apple").performTouchInput { longClick() }
        val title = compose.onNodeWithText("1 selected").assertIsDisplayed().getUnclippedBoundsInRoot()
        val heart = compose.onNodeWithContentDescription("Add to favorites").assertIsDisplayed().getUnclippedBoundsInRoot()
        val clear = compose.onNodeWithContentDescription("Clear selection").assertIsDisplayed().getUnclippedBoundsInRoot()
        assert(title.right <= heart.left) { "The title ($title) runs into the buttons ($heart)" }
        assert(clear.right.value <= 360f) { "The last button ($clear) is cut off" }
    }

    @Test
    fun theHeartOfAnAlbumPageHeartsEverySongAndThenTakesThemOff() {
        favorites = FavoriteSongs().plus(listOf(tracks[0]), nowMs = 1)
        val album = library.albums.first { it.title == "Fruit" }
        compose.setContent {
            PbmTheme {
                AlbumScreen(
                    album, loading = false, currentTrackId = null, onBack = {}, onTrackClick = {}, onShufflePlay = {}, onPlayAll = {},
                    favorites = favorites, trackActions = TrackActions(setFavorite = ::setFavorite),
                )
            }
        }
        compose.onNodeWithContentDescription("Add to favorites").performClick()
        compose.onNodeWithContentDescription("Remove from favorites").performClick()
        assertEquals(listOf(listOf("Apple", "Banana") to true, listOf("Apple", "Banana") to false), changes)
        compose.onNodeWithContentDescription("Add to favorites").assertIsDisplayed()
    }
}
