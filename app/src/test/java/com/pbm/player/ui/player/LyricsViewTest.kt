package com.pbm.player.ui.player

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.pbm.player.data.Lyrics
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricsViewTest {
    @get:Rule
    val compose = createComposeRule()

    /** 40 lines, one every 5 seconds. */
    private val synced = Lyrics(List(40) { Lyrics.Line(it * 5_000L, "Line $it") }, isSynced = true)
    private val plain = Lyrics(List(40) { Lyrics.Line(0, "Line $it") }, isSynced = false)
    private val position = mutableLongStateOf(0L)
    private val seeks = mutableListOf<Long>()

    private fun show(lyrics: Lyrics) = compose.setContent {
        PbmTheme { LyricsView(lyrics, { position.longValue }, isPlaying = false, onSeek = { seeks += it }, Modifier.height(400.dp)) }
    }

    private fun middleOf(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }

    @Test
    fun theLineBeingSungStandsOutAndStaysInTheMiddle() {
        position.longValue = 100_000
        show(synced)
        compose.onNodeWithText("Line 20").assertIsSelected()
        val middle = middleOf("Line 20")
        assertTrue("$middle", middle in 120.dp..220.dp)
        // Moves on with the music, and to a far away line after a jump.
        for (line in listOf(21, 22, 35, 3)) {
            position.longValue = line * 5_000L
            compose.onNodeWithText("Line $line").assertIsSelected()
            assertEquals("line $line", middle.value, middleOf("Line $line").value, 2f)
        }
        compose.onNodeWithText("Line 2").assertIsNotSelected()
    }

    @Test
    fun tappingALineContinuesFromThere() {
        show(synced)
        compose.onNodeWithText("Line 4").performClick()
        assertEquals(listOf(20_000L), seeks)
    }

    @Test
    fun scrollingReadsAheadAndFollowsAgainAfterAMoment() {
        show(synced)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(LYRICS_TAG).performTouchInput { swipeUp(bottom - 10f, top + 10f, durationMillis = 400) }
        compose.mainClock.advanceTimeBy(1_500)
        position.longValue = 5_000
        compose.mainClock.advanceTimeBy(500)
        // Still where the finger left it.
        compose.onNodeWithText("Line 1").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(4_000)
        compose.onNodeWithText("Line 1").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun lyricsWithoutTimesOnlyScroll() {
        position.longValue = 100_000
        show(plain)
        compose.onNodeWithText("Line 0").assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithTag(LYRICS_TAG).performTouchInput { swipeUp() }
        compose.onNodeWithText("Line 0").assertDoesNotExist()
    }

    @Test
    fun aButtonOnNowPlayingSwapsTheCoverForTheLyrics() {
        val lyrics = mutableStateOf<Lyrics?>(synced)
        val state = PlayerUiState(currentTrackId = "a", currentEntryId = "a", title = "Song", artist = "Artist", durationMs = 200_000)
        val actions = object : PlayerActions by NoOpPlayerActions {
            override fun seekTo(positionMs: Long) { seeks += positionMs }
        }
        compose.setContent { PbmTheme { NowPlayingScreen(state, actions, onCollapse = {}, lyrics = lyrics.value) } }
        val button = compose.onNodeWithContentDescription("Lyrics").assertIsOff()
        val title = compose.onNodeWithText("Song").getUnclippedBoundsInRoot()
        compose.onAllNodesWithTag(LYRICS_TAG).assertCountEquals(0)
        button.performClick().assertIsOn()
        compose.onAllNodesWithTag(NOW_PLAYING_COVER_TAG).assertCountEquals(0)
        compose.onNodeWithText("Line 2").performClick()
        assertEquals(listOf(10_000L), seeks)
        // The cover's taps and swipes are gone, so there are buttons for them.
        listOf("Play", "Previous track", "Next track").forEach { compose.onNodeWithContentDescription(it).assertIsDisplayed() }
        // Nothing below the cover moved.
        val after = compose.onNodeWithText("Song").getUnclippedBoundsInRoot()
        assertEquals(title.top.value, after.top.value, 1f)

        // A song without lyrics shows its cover and no button; the next one with lyrics shows them again.
        lyrics.value = null
        compose.onNodeWithTag(NOW_PLAYING_COVER_TAG).assertExists()
        listOf("Lyrics", "Play").forEach { compose.onAllNodesWithContentDescription(it).assertCountEquals(0) }
        lyrics.value = plain
        compose.onNodeWithTag(LYRICS_TAG).assertIsDisplayed()
        compose.onNodeWithContentDescription("Lyrics").performClick()
        compose.onNodeWithTag(NOW_PLAYING_COVER_TAG).assertExists()
    }
}
