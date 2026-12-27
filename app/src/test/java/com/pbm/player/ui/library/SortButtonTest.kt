package com.pbm.player.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SortButtonTest {
    @get:Rule
    val compose = createComposeRule()

    /** Names from A, dates from the newest, counts from the most, whichever way the list went before. */
    @Test
    fun pickingAnOrderStartsInItsUsualDirectionOnEveryTab() {
        compose.setContent { Menu() }
        check(SongSortKey.entries, downwards = setOf(SongSortKey.DateAdded, SongSortKey.Year))
        check(AlbumSortKey.entries, downwards = setOf(AlbumSortKey.DateAdded, AlbumSortKey.Year))
        check(ArtistSortKey.entries, downwards = setOf(ArtistSortKey.SongCount, ArtistSortKey.AlbumCount))
        check(FavoriteSortKey.entries, downwards = setOf(FavoriteSortKey.DateHearted, FavoriteSortKey.DateAdded, FavoriteSortKey.Year))
    }

    private var menu by mutableStateOf<@Composable () -> Unit>({})

    @Composable
    private fun Menu() = PbmTheme { menu() }

    private fun <K> check(keys: List<K>, downwards: Set<K>) where K : Enum<K>, K : SortKey {
        var order by mutableStateOf(SortOrder(keys.first()))
        menu = { SortButton(order, keys, { it.name }, { order = it }) }
        for (key in keys) for (from in keys - key) for (reversed in listOf(false, true)) {
            order = SortOrder(from, reversed)
            compose.waitForIdle()
            compose.onNode(hasText(from.name) and hasClickAction()).performClick()
            compose.onNodeWithText(key.name).performClick()
            compose.waitForIdle()
            assertEquals("$from to $key", SortOrder(key, reversed = key in downwards), order)

            // It can still be turned around.
            compose.onNode(hasText(key.name) and hasClickAction()).performClick()
            compose.onNodeWithText("Reverse order").performClick()
            compose.waitForIdle()
            assertEquals(SortOrder(key, reversed = key !in downwards), order)
        }
    }
}
