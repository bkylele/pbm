package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sortAlbums
import com.pbm.player.data.sortArtists
import com.pbm.player.data.sortSongs
import com.pbm.player.ui.components.FAST_SCROLL_STRIP_TAG
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The fast-scroll strip along the end edge only claims vertical drags: taps and horizontal
 * swipes that start under it reach the rows, cards and buttons drawn there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FastScrollTouchThroughTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun albumPageTapsAndSwipesUnderTheStripReachTheSongsAndButtons() {
        val tracks = List(3_000) { index ->
            Track("t$index", Uri.EMPTY, "Track ${index + 1}", "Artist", "Big Album", 200_000, trackNumber = index + 1, discNumber = 1)
        }
        val album = MusicLibrary(tracks).albums.single()
        var clicked = -1
        var playAll = 0
        var queuedAlbum = 0
        val swipes = mutableListOf<Pair<String, PlayerGestureAction>>()
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                AlbumScreen(
                    album = album,
                    loading = false,
                    currentTrackId = null,
                    onBack = {},
                    onTrackClick = { clicked = it },
                    onShufflePlay = {},
                    onPlayAll = { playAll++ },
                    trackActions = TrackActions(onSwipe = { track, action -> swipes += track.id to action }),
                    onQueueAlbum = { queuedAlbum++ },
                )
            }
        }

        tapNearEndEdge(compose.onNodeWithText("Track 1"))
        assertEquals(0, clicked)
        tapNearEndEdge(compose.onNodeWithText("Play"))
        assertEquals(1, playAll)
        tapNearEndEdge(compose.onNodeWithText("Add album to queue"))
        assertEquals(1, queuedAlbum)
        swipeLeftFromEndEdge(compose.onNodeWithText("Track 2"))
        assertEquals(listOf("t1" to PlayerGestureAction.QueueBack), swipes)

        // A vertical drag from the same place still fast-scrolls, without tapping or swiping a row.
        compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).performTouchInput {
            down(Offset(centerX, height * 0.3f))
            moveTo(Offset(centerX, height * 0.4f))
            moveTo(Offset(centerX, height * 0.6f))
            up()
        }
        compose.onNodeWithText("Track 1").assertDoesNotExist()
        assertEquals(0, clicked)
        assertEquals(1, swipes.size)
    }

    @Test
    fun everyLibraryTabWithAScrollbarLetsTapsAndSwipesThrough() {
        val tracks = List(3_200) { index ->
            Track(
                id = "$index",
                uri = Uri.EMPTY,
                title = "Song $index",
                artist = "Artist ${index / 80}",
                album = "Album ${index / 10}",
                durationMs = 200_000,
                year = 1960 + index / 100,
                path = "$index.mp3",
                dateAddedMs = 1_000L + index,
            )
        }
        val library = MusicLibrary(tracks)
        val songSort = SortOrder(SongSortKey.DateAdded)
        val albumSort = SortOrder(AlbumSortKey.Year)
        val artistSort = SortOrder(ArtistSortKey.SongCount)
        val state = LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = sortSongs(tracks, songSort, library.artistNames, library.titleSortPrefixes),
            albums = sortAlbums(library.albums, albumSort, library.artistNames, library.titleSortPrefixes),
            artists = sortArtists(library.artists, artistSort, library.artistNames),
            favorites = tracks.take(100),
            favoriteSongs = FavoriteSongs().plus(tracks.take(100), nowMs = 1),
            songSort = songSort,
            albumSort = albumSort,
            artistSort = artistSort,
        )
        var played = -1
        var openedAlbum: Album? = null
        var openedArtist: Artist? = null
        var playedFavorite = -1
        val swipes = mutableListOf<Pair<String, PlayerGestureAction>>()
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                LibraryScreen(
                    { state }, { null }, {}, {}, { _, index -> played = index }, {},
                    onAlbumClick = { openedAlbum = it },
                    onArtistClick = { openedArtist = it },
                    onFavoriteClick = { _, index -> playedFavorite = index },
                    trackActions = TrackActions(onSwipe = { track, action -> swipes += track.id to action }),
                )
            }
        }

        tapNearEndEdge(compose.onNodeWithText(state.tracks[0].title))
        assertEquals(0, played)
        swipeLeftFromEndEdge(compose.onNodeWithText(state.tracks[1].title))
        assertEquals(listOf(state.tracks[1].id to PlayerGestureAction.QueueBack), swipes)

        compose.onNodeWithContentDescription("Albums").performClick()
        // The second album is the right-hand card of the first row.
        val rightCard = state.albums[1]
        tapNearEndEdge(compose.onNodeWithText(rightCard.title!!))
        assertEquals(rightCard, openedAlbum)

        compose.onNodeWithContentDescription("Artists").performClick()
        tapNearEndEdge(compose.onNodeWithText(state.artists[0].name))
        assertEquals(state.artists[0], openedArtist)

        compose.onNodeWithContentDescription("Favorites").performClick()
        tapNearEndEdge(compose.onNodeWithText(state.favorites[0].title))
        assertEquals(0, playedFavorite)
        swipes.clear()
        swipeLeftFromEndEdge(compose.onNodeWithText(state.favorites[1].title))
        assertEquals(listOf(state.favorites[1].id to PlayerGestureAction.QueueBack), swipes)
    }

    private fun strip(): Rect = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG).fetchSemanticsNode().boundsInRoot

    /** The x, in [node]'s own coordinates, of a point just inside its end edge, checked to be under the strip. */
    private fun endEdgeX(node: SemanticsNodeInteraction): Float {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val x = bounds.width - EDGE_INSET
        val strip = strip()
        assertTrue("x ${bounds.left + x} is outside the strip $strip", bounds.left + x in strip.left..strip.right)
        return x
    }

    private fun tapNearEndEdge(node: SemanticsNodeInteraction) {
        val x = endEdgeX(node)
        node.performTouchInput { click(Offset(x, centerY)) }
        compose.waitForIdle()
    }

    private fun swipeLeftFromEndEdge(node: SemanticsNodeInteraction) {
        val x = endEdgeX(node)
        node.performTouchInput { swipe(Offset(x, centerY), Offset(width * 0.2f, centerY), durationMillis = 300) }
        compose.waitForIdle()
    }

    private companion object {
        const val EDGE_INSET = 6f
    }
}
