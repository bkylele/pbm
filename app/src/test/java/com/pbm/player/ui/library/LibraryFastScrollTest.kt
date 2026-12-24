package com.pbm.player.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** 800 songs, albums and artists under each of A, M, Z and the catch-all (digits). */
    private val railTracks = listOf("Aster", "Mango", "Zebra", "400").flatMap { prefix ->
        List(800) { index ->
            val name = "$prefix ${index.toString().padStart(3, '0')}"
            Track(id = name, uri = Uri.EMPTY, title = "$name Song", album = "$name Album", artist = "$name Artist")
        }
    }

    // The pager may keep a sliver of the neighboring tab at the edge of the viewport.
    private val inCurrentTab = SemanticsMatcher("Fully visible horizontally") {
        it.boundsInRoot.width > 0 && it.boundsInRoot.width == it.size.width.toFloat()
    }

    @Test
    fun catchAllHeadsTheRailInAToZOrderInEveryTab() {
        showLibrary(railTracks)
        for ((tab, suffix) in listOf("Songs" to "Song", "Albums" to "Album", "Artists" to "Artist")) {
            compose.onNodeWithContentDescription(tab).performClick()
            val index = compose.onAllNodesWithTag(ALPHABET_INDEX_TAG).filterToOne(inCurrentTab)
            val actions = index.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            // Digits sort before A, so the catch-all heads the rail, where its items are.
            assertEquals(listOf("Jump to #", "Jump to A", "Jump to M", "Jump to Z"), actions.map { it.label })
            if (tab == "Songs") snapshot("library_alphabet_catch_all_first")

            // Top slot "#", bottom slot Z: dragging down the rail only ever moves down the list.
            index.performTouchInput { down(Offset(centerX, height * 0.5f / 27)) }
            compose.onAllNodesWithText("400 000 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
            index.performTouchInput { moveTo(Offset(centerX, height * 1.5f / 27)) }
            compose.onAllNodesWithText("Aster 000 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
            index.performTouchInput { moveTo(Offset(centerX, height * 26.5f / 27)) }
            compose.onAllNodesWithText("Zebra 000 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
            index.performTouchInput { up() }
            compose.runOnIdle { assertTrue(actions.first().action()) }
            compose.onAllNodesWithText("400 000 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
        }
    }

    @Test
    fun reversingTextSortUpdatesAlphabetRailInEveryTab() {
        showLibrary(railTracks)
        for ((tab, sortKey, suffix) in listOf(
            Triple("Songs", "Title", "Song"),
            Triple("Albums", "Name", "Album"),
            Triple("Artists", "Name", "Artist"),
        )) {
            compose.onNodeWithContentDescription(tab).performClick()
            val index = compose.onAllNodesWithTag(ALPHABET_INDEX_TAG).filterToOne(inCurrentTab)
            val ascending = index.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            assertEquals(listOf("Jump to #", "Jump to A", "Jump to M", "Jump to Z"), ascending.map { it.label })

            compose.onNodeWithContentDescription("Sort by $sortKey, ascending").performClick()
            compose.onNodeWithText("Reverse order").performClick()

            val descending = index.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            assertEquals(listOf("Jump to Z", "Jump to M", "Jump to A", "Jump to #"), descending.map { it.label })
            if (tab == "Songs") snapshot("library_reverse_alphabet")

            // A is one slot above the catch-all when the letters are reversed.
            index.performTouchInput { down(Offset(centerX, height * 25.5f / 27)) }
            compose.onAllNodesWithText("Aster 799 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
            index.performTouchInput { moveTo(Offset(centerX, height * 0.5f / 27)) }
            compose.onAllNodesWithText("Zebra 799 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
            index.performTouchInput { up() }

            compose.runOnIdle { assertTrue(descending.last().action()) }
            compose.onAllNodesWithText("400 799 $suffix").filterToOne(inCurrentTab).assertIsDisplayed()
        }
    }

    @Test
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
        snapshot("library_date_fast_scroll")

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
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                var songOrder by remember { mutableStateOf(songSort) }
                var albumOrder by remember { mutableStateOf(albumSort) }
                var artistOrder by remember { mutableStateOf(artistSort) }
                val state = LibraryUiState(
                    folderName = "Music",
                    library = library,
                    tracks = remember(songOrder) {
                        sortSongs(tracks, songOrder, library.artistNames, library.titleSortPrefixes)
                    },
                    albums = remember(albumOrder) {
                        sortAlbums(library.albums, albumOrder, library.artistNames, library.titleSortPrefixes)
                    },
                    artists = remember(artistOrder) { sortArtists(library.artists, artistOrder, library.artistNames) },
                    songSort = songOrder,
                    albumSort = albumOrder,
                    artistSort = artistOrder,
                )
                val pagerState = rememberPagerState { LibraryTab.entries.size }
                Column {
                    LibraryScreen(
                        { state }, { null }, {}, {}, { _, _ -> }, {},
                        modifier = Modifier.weight(1f),
                        onSongSortChange = { songOrder = it },
                        onAlbumSortChange = { albumOrder = it },
                        onArtistSortChange = { artistOrder = it },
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

    @OptIn(ExperimentalTestApi::class)
    private fun snapshot(name: String) {
        val screenshotDir = File("build/screenshots").apply { mkdirs() }
        File(screenshotDir, "$name.png").outputStream().use {
            check(compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun date(year: Int): Long = LocalDate.of(year, 9, 20)
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
