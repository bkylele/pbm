package com.pbm.player.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sortAlbums
import com.pbm.player.data.sortArtists
import com.pbm.player.data.sortSongs
import com.pbm.player.ui.components.ALPHABET_INDEX_TAG
import com.pbm.player.ui.components.FAST_SCROLL_STRIP_TAG
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class LibraryFastScrollTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun songsSortedByDateAddedScrubInDateOrderAcrossLargeLibrary() {
        val tracks = List(3_200) { index ->
            val older = index < 1_600
            Track(
                id = "$index",
                uri = Uri.EMPTY,
                title = if (older) "Zebra $index" else "Aster $index",
                artist = "Sample Artist",
                album = if (older) "Zebra" else "Aster",
                path = "$index.mp3",
                dateAddedMs = if (older) date(2024) else date(2025),
            )
        }
        showLibrary(tracks, songSort = SortOrder(SongSortKey.DateAdded, reversed = true))

        startScrub(0.25f)
        compose.onNodeWithText("Sep 20, 2025").assertIsDisplayed()
        val screenshotDir = File("build/screenshots").apply { mkdirs() }
        File(screenshotDir, "library_date_fast_scroll.png").outputStream().use {
            check(compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }

        continueScrub(0.75f)
        compose.onNodeWithText("Sep 20, 2024").assertIsDisplayed()
        finishScrub()
        compose.onNodeWithText("Sep 20, 2024").assertDoesNotExist()
    }

    @Test
    fun albumsSortedByYearPreviewTheYearAndMissingMetadata() {
        val tracks = List(120) { index ->
            val year = when (index) {
                in 0..59 -> 1975
                in 60..118 -> 2004
                else -> null
            }
            Track("$index", Uri.EMPTY, "Track $index", album = "Album $index", year = year)
        }
        showLibrary(tracks, albumSort = SortOrder(AlbumSortKey.Year))
        compose.onNodeWithContentDescription("Albums").performClick()

        startScrub(0.2f)
        compose.onNodeWithText("1975").assertIsDisplayed()
        continueScrub(0.75f)
        compose.onNodeWithText("2004").assertIsDisplayed()
        strip().performTouchInput { moveTo(Offset(centerX, height - 1f)) }
        compose.onNodeWithText("Unknown year").assertIsDisplayed()
        finishScrub()
    }

    @Test
    fun artistsSortedBySongCountPreviewTheCount() {
        val tracks = List(100) { artist ->
            List(if (artist < 50) 1 else 3) { index ->
                Track(
                    id = "$artist-$index",
                    uri = Uri.EMPTY,
                    title = "Track $index",
                    artist = "Artist $artist",
                    album = "Album $artist",
                )
            }
        }.flatten()
        showLibrary(tracks, artistSort = SortOrder(ArtistSortKey.SongCount))
        compose.onNodeWithContentDescription("Artists").performClick()

        startScrub(0.25f)
        compose.onNodeWithText("1 song").assertIsDisplayed()
        continueScrub(0.75f)
        compose.onNodeWithText("3 songs").assertIsDisplayed()
        finishScrub()
    }

    private fun showLibrary(
        tracks: List<Track>,
        songSort: SortOrder<SongSortKey> = SortOrder(SongSortKey.Title),
        albumSort: SortOrder<AlbumSortKey> = SortOrder(AlbumSortKey.Title),
        artistSort: SortOrder<ArtistSortKey> = SortOrder(ArtistSortKey.Name),
    ) {
        val library = MusicLibrary(tracks)
        val state = LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = sortSongs(tracks, songSort, library.artistNames, library.titleSortPrefixes),
            albums = sortAlbums(library.albums, albumSort, library.artistNames, library.titleSortPrefixes),
            artists = sortArtists(library.artists, artistSort, library.artistNames),
            songSort = songSort,
            albumSort = albumSort,
            artistSort = artistSort,
        )
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                val pagerState = rememberPagerState { LibraryTab.entries.size }
                Column {
                    LibraryScreen(
                        state, null, {}, {}, { _, _ -> }, {},
                        modifier = Modifier.weight(1f),
                        pagerState = pagerState,
                        tabsAtBottom = true,
                    )
                    LibraryTabRow(pagerState)
                }
            }
        }
    }

    private fun strip() = compose.onNodeWithTag(FAST_SCROLL_STRIP_TAG)

    private fun startScrub(fraction: Float) {
        compose.onNodeWithTag(ALPHABET_INDEX_TAG).assertDoesNotExist()
        strip().performTouchInput {
            down(Offset(centerX, height * 0.05f))
            moveTo(Offset(centerX, height * fraction))
        }
    }

    private fun continueScrub(fraction: Float) = strip().performTouchInput {
        moveTo(Offset(centerX, height * fraction))
    }

    private fun finishScrub() = strip().performTouchInput { up() }

    private fun date(year: Int): Long = LocalDate.of(year, 9, 20)
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
