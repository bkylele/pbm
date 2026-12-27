package com.pbm.player.ui.player

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.Options
import com.pbm.player.data.ArtworkSource
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.testing.NativeBuffersRule
import com.pbm.player.ui.components.playerArtworkRequest
import com.pbm.player.ui.theme.PbmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import kotlin.math.abs

/** Gesture wiring of the Now Playing artwork/screen and the mini player, with the default and custom configs. */
@OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PlayerGesturesTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val nativeBuffers = NativeBuffersRule()

    /** Records every command and callback as a string, in order. */
    private val calls = mutableListOf<String>()

    private val actions = object : PlayerActions by NoOpPlayerActions {
        override fun togglePlayPause() { calls += "playPause" }
        override fun skipToNext() { calls += "next" }
        override fun skipToPrevious() { calls += "previous" }
        override fun seekBy(positionOffsetMs: Long) { calls += "seek $positionOffsetMs" }
        override fun toggleFavorite() { calls += "favorite" }
    }

    private val state = PlayerUiState(
        currentTrackId = "1",
        title = "Song",
        artist = "Artist",
        isPlaying = true,
        positionMs = 1_000,
        durationMs = 200_000,
    )

    private fun nowPlaying(gestures: PlayerGestures = PlayerGestures.Default) {
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(
                    state = state,
                    actions = actions,
                    onCollapse = { calls += "collapse" },
                    gestures = gestures,
                    onShowAlbum = { calls += "album" },
                    onShowArtist = { calls += "artist" },
                )
            }
        }
    }

    private fun miniPlayer(gestures: PlayerGestures = PlayerGestures.Default) {
        compose.setContent {
            PbmTheme { MiniPlayer(state, actions, onClick = { calls += "open" }, gestures = gestures) }
        }
    }

    private val artwork: SemanticsNodeInteraction get() = compose.onNodeWithContentDescription("Album artwork")
    private val mini: SemanticsNodeInteraction get() = compose.onNodeWithTag(MINI_PLAYER_TAG)

    private fun SemanticsNodeInteraction.gesture(block: TouchInjectionScope.() -> Unit) {
        performTouchInput(block)
        compose.waitForIdle()
    }

    @Test
    fun theDefaultTouchGesturesDoTheirJobs() {
        nowPlaying()
        val gestures: List<Triple<String, TouchInjectionScope.() -> Unit, List<String>>> = listOf(
            Triple("tap", { click() }, listOf("playPause")),
            Triple("double tap", { doubleClick() }, listOf("album")),
            Triple("long press", { longClick() }, listOf("artist")),
            Triple("swipe left", { swipeLeft() }, listOf("next")),
            Triple("swipe right", { swipeRight() }, listOf("previous")),
            Triple("swipe up", { swipeUp() }, emptyList()),
            // Last: it closes the screen.
            Triple("swipe down", { swipeDown() }, listOf("collapse")),
        )
        for ((name, gesture, expected) in gestures) {
            calls.clear()
            if (name == "swipe down") compose.onRoot().gesture(gesture) else artwork.gesture(gesture)
            // Long enough that the next tap isn't taken for the second of a double tap.
            compose.mainClock.advanceTimeBy(3_000)
            assertEquals(name, expected, calls)
        }
    }

    private fun coverQueue(vararg colors: Int) =
        colors.mapIndexed { index, color ->
            val image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            image.eraseColor(color)
            val file = File(RuntimeEnvironment.getApplication().cacheDir, "swipe-cover-$index.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            QueueEntry("$index", "$index", "Cover $index", null, ArtworkSource.ImageFile(Uri.fromFile(file)))
        }

    private fun coverRow(): IntArray {
        val bitmap = artwork.captureToImage().asAndroidBitmap()
        val row = IntArray(bitmap.width)
        bitmap.getPixels(row, 0, bitmap.width, 0, bitmap.height / 2, bitmap.width, 1)
        return row
    }

    @Test
    fun adjacentCoversMoveBeforePlaybackConfirmsAndAcceptAnotherSwipeWhileSettling() {
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.MAGENTA)
        val queue = coverQueue(*colors)
        var index by mutableStateOf(0)
        var requestedIndex = 0
        val changingActions = object : PlayerActions by NoOpPlayerActions {
            override fun skipToNext() { requestedIndex++ }
        }
        compose.setContent {
            val current = queue[index]
            PbmTheme {
                NowPlayingScreen(
                    state = state.copy(
                        currentTrackId = current.trackId,
                        currentEntryId = current.entryId,
                        currentArtwork = current.artwork,
                        next = queue.getOrNull(index + 1),
                        upcomingArtwork = queue.drop(index + 1).take(3).mapNotNull { it.artwork },
                    ),
                    actions = changingActions,
                    onCollapse = {},
                )
            }
        }
        fun coverColors() = coverRow().let { row -> colors.filterTo(mutableSetOf()) { it in row } }
        compose.waitUntil(5_000) { coverColors() == setOf(Color.RED) }

        val context = RuntimeEnvironment.getApplication()
        val loader = SingletonImageLoader.get(context)
        val cache = checkNotNull(loader.memoryCache)
        val expectedCoverKeys = queue.drop(1).map { entry ->
            val model = checkNotNull(entry.artwork)
            val options = Options(context)
            val key = checkNotNull(loader.components.key(loader.components.map(model, options), options))
            MemoryCache.Key(key, playerArtworkRequest(context, model).build().memoryCacheKeyExtras)
        }
        // All three upcoming covers are in the cache before playback has switched songs.
        compose.waitUntil(5_000) { cache.keys.containsAll(expectedCoverKeys) }

        // Both covers are visible side by side before release, with the next already loaded.
        artwork.performTouchInput {
            down(center)
            moveTo(center - Offset(width * 0.45f, 0f))
        }
        compose.waitUntil(5_000) { coverColors() == setOf(Color.RED, Color.GREEN) }
        val beforeRelease = coverRow()
        assertEquals(0, index)

        compose.mainClock.autoAdvance = false
        artwork.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(1, requestedIndex)
        assertEquals(0, index)
        val settling = coverRow()
        assertTrue(Color.RED in settling && Color.GREEN in settling)
        val outgoingTravel = beforeRelease.lastIndexOf(Color.RED) - settling.lastIndexOf(Color.RED)
        val incomingTravel = beforeRelease.indexOf(Color.GREEN) - settling.indexOf(Color.GREEN)
        assertTrue("Both cover edges should move left together", outgoingTravel > 0 && abs(outgoingTravel - incomingTravel) <= 2)

        index = requestedIndex
        compose.mainClock.advanceTimeByFrame()
        artwork.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(2, requestedIndex)
        index = requestedIndex
        compose.mainClock.advanceTimeBy(400)
        compose.mainClock.autoAdvance = true
        compose.waitUntil(5_000) { coverColors() == setOf(Color.BLUE) }
    }

    @Test
    fun unconfirmedSkipReturnsToThePlayingCover() {
        val (current, next) = coverQueue(Color.RED, Color.GREEN)
        val shown = state.copy(
            currentTrackId = current.trackId, currentEntryId = current.entryId,
            currentArtwork = current.artwork, next = next,
        )
        compose.setContent { PbmTheme { NowPlayingScreen(shown, actions, onCollapse = {}) } }
        compose.waitUntil(5_000) { Color.RED in coverRow() }
        artwork.performTouchInput {
            down(center)
            moveTo(center - Offset(width * 0.45f, 0f))
        }
        compose.waitUntil(5_000) { Color.GREEN in coverRow() }

        compose.mainClock.autoAdvance = false
        artwork.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(400)
        val afterSlide = coverRow()
        assertTrue(Color.GREEN in afterSlide && Color.RED !in afterSlide)
        compose.mainClock.advanceTimeBy(2_000)
        val afterRollback = coverRow()
        assertTrue(Color.RED in afterRollback && Color.GREEN !in afterRollback)
        assertEquals(listOf("next"), calls)
    }

    /**
     * What the player last reported, what the position flow says by now, the threshold past which
     * Previous restarts the song, and how long after that report the finger lifts.
     */
    private class Restart(val name: String, val reportedMs: Long, val shownMs: Long, val thresholdMs: Long, val laterMs: Long)

    @Test
    fun previousPastTheRestartThresholdSettlesImmediatelyOnTheCurrentTrack() {
        val (previous, current) = coverQueue(Color.RED, Color.GREEN)
        val cases = listOf(
            Restart("past the threshold", reportedMs = 1_000, shownMs = 1_000, thresholdMs = 500, laterMs = 0),
            // The player reports about every half second: 0.45 s after 2.7 s playback is past 3 s.
            Restart("playback since the last report", reportedMs = 2_700, shownMs = 2_700, thresholdMs = 3_000, laterMs = 450),
            // The state's position is from its last refresh; the position flow has moved on.
            Restart("the position flow, not the state", reportedMs = 0, shownMs = 2_700, thresholdMs = 3_000, laterMs = 450),
        )
        var case by mutableStateOf(cases.first())
        var position by mutableStateOf(0L)
        compose.setContent {
            key(case) {
                val shown = state.copy(
                    currentTrackId = current.trackId, currentEntryId = current.entryId,
                    currentArtwork = current.artwork, previous = previous,
                    isPlaying = true, positionMs = case.reportedMs, maxSeekToPreviousPositionMs = case.thresholdMs,
                )
                PbmTheme { NowPlayingScreen(shown, actions, onCollapse = {}, positionMs = { position }) }
            }
        }
        for (next in cases) {
            compose.mainClock.autoAdvance = true
            calls.clear()
            position = next.reportedMs
            case = next
            compose.waitUntil(5_000) { Color.GREEN in coverRow() }
            position = next.shownMs
            compose.waitForIdle()
            artwork.performTouchInput {
                down(center)
                moveTo(center + Offset(width * 0.45f, 0f))
            }
            // The previous cover is loaded, so a slide back to it would show.
            compose.waitUntil(5_000) { Color.RED in coverRow() }
            ShadowSystemClock.advanceBy(Duration.ofMillis(next.laterMs))
            compose.mainClock.autoAdvance = false
            artwork.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(400)
            val afterRelease = coverRow()
            assertTrue("${next.name}: the cover stays on the restarted song", Color.GREEN in afterRelease && Color.RED !in afterRelease)
            assertEquals(next.name, listOf("previous"), calls)
        }
    }

    @Test
    fun aFlickBackTheOtherWayFollowsTheFlickNotTheDistanceDragged() {
        nowPlaying()
        artwork.performTouchInput {
            down(center)
            // A slow drag to the left, short of a skip...
            repeat(10) { moveBy(Offset(-width * 0.015f, 0f), delayMillis = 20) }
            // ...then a quick flick back to the right, let go while still left of the start.
            moveBy(Offset(width * 0.05f, 0f), delayMillis = 50)
            moveBy(Offset(width * 0.05f, 0f), delayMillis = 8)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf("previous"), calls)
    }

    @Test
    fun aSongChangeDuringADragDoesNotSkipTheSongThatJustStarted() {
        val queue = coverQueue(Color.RED, Color.GREEN, Color.BLUE)
        var index by mutableStateOf(0)
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(
                    state.copy(
                        currentTrackId = queue[index].trackId,
                        currentEntryId = queue[index].entryId,
                        currentArtwork = queue[index].artwork,
                        next = queue.getOrNull(index + 1),
                        previous = queue.getOrNull(index - 1),
                    ),
                    actions, onCollapse = {},
                )
            }
        }
        compose.waitUntil(5_000) { Color.RED in coverRow() }
        // Past the skip distance, toward the next song...
        artwork.performTouchInput {
            down(center)
            moveTo(center - Offset(width * 0.45f, 0f))
        }
        compose.waitUntil(5_000) { Color.GREEN in coverRow() }
        // ...which starts by itself (the last one ended) before the finger lifts.
        index = 1
        compose.waitForIdle()
        artwork.performTouchInput {
            advanceEventTime(100)
            up()
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), calls)
        val settled = coverRow()
        assertTrue(Color.GREEN in settled && Color.RED !in settled && Color.BLUE !in settled)
    }

    @Test
    fun everyArtworkGestureIsAlsoAScreenReaderAction() {
        nowPlaying()
        for (label in listOf("Play / pause", "Open album", "Open artist", "Next track", "Previous track")) {
            artwork.performCustomAccessibilityActionWithLabel(label)
        }
        assertEquals(listOf("playPause", "album", "artist", "next", "previous"), calls)
    }

    @Test
    fun screenReadersAreOnlyOfferedArtworkGesturesThatDoSomething() {
        nowPlaying(
            PlayerGestures(
                artworkDoubleTap = PlayerGestureAction.None,
                // From an older PBM's settings: it is open already.
                artworkLongPress = PlayerGestureAction.OpenPlayer,
                artworkSwipeRight = PlayerGestureAction.Next,
            ),
        )
        val labels = artwork.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(listOf("Play / pause", "Next track"), labels)
    }

    @Test
    fun aSwipeDownKeepsItsMomentumAfterLettingGo() {
        nowPlaying()
        compose.mainClock.autoAdvance = false
        val collapse = compose.onNodeWithText("Now playing")
        val start = collapse.fetchSemanticsNode().positionInRoot.y
        val screenHeight = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        // Start on the Now Playing header, outside the artwork whose downward swipe adjusts volume.
        // A quick flick then carries the screen down with momentum.
        collapse.performTouchInput {
            down(Offset(centerX, centerY))
            moveTo(Offset(centerX, centerY + screenHeight * 0.2f), delayMillis = 30)
            moveTo(Offset(centerX, centerY + screenHeight * 0.5f), delayMillis = 30)
            up()
        }
        compose.mainClock.advanceTimeByFrame()
        val atRelease = collapse.fetchSemanticsNode().positionInRoot.y
        compose.mainClock.advanceTimeBy(48)
        val shortlyAfter = collapse.fetchSemanticsNode().positionInRoot.y
        assertTrue("moved with the finger: $start -> $atRelease", atRelease > start)
        // Right after release the screen is still travelling down at speed, not pausing.
        assertTrue("kept moving: $atRelease -> $shortlyAfter", shortlyAfter > atRelease + 40)
        assertEquals(listOf("collapse"), calls)
    }

    @Test
    fun theCloseArrowIsHiddenByDefaultButClosingStaysReachable() {
        nowPlaying()
        compose.onAllNodesWithContentDescription("Collapse player").assertCountEquals(0)
        compose.onNodeWithText("Now playing").performCustomAccessibilityActionWithLabel("Collapse player")
        assertEquals(listOf("collapse"), calls)
    }

    @Test
    fun theMiniPlayerSkipButtonIsHiddenByDefaultButSkippingStaysReachable() {
        miniPlayer()
        compose.onAllNodesWithContentDescription("Next track").assertCountEquals(0)
        mini.performCustomAccessibilityActionWithLabel("Next track")
        assertEquals(listOf("next"), calls)
    }

    @Test
    @Config(qualifiers = "w891dp-h560dp-land-xxhdpi")
    fun onATabletopTheTitleOffersTheHiddenHeartToScreenReaders() {
        tabletop(showTrackDetails = true)
        compose.onNodeWithText("Song").performCustomAccessibilityActionWithLabel("Add to favorites")
        assertEquals(listOf("favorite"), calls)
    }

    @Test
    @Config(qualifiers = "w891dp-h560dp-land-xxhdpi")
    fun onATabletopWithoutTheTitlePlayPauseOffersTheHiddenHeart() {
        tabletop(showTrackDetails = false)
        compose.onNodeWithContentDescription("Pause").performCustomAccessibilityActionWithLabel("Add to favorites")
        assertEquals(listOf("favorite"), calls)
    }

    private fun tabletop(showTrackDetails: Boolean) {
        compose.setContent {
            val fold = with(LocalDensity.current) { IntRect(0, 280.dp.roundToPx(), 891.dp.roundToPx(), 280.dp.roundToPx()) }
            PbmTheme {
                NowPlayingScreen(
                    state, actions, onCollapse = {},
                    buttons = PlayerButtons(nowPlayingFavorite = false),
                    showTrackDetails = showTrackDetails,
                    tabletopFold = fold,
                )
            }
        }
        compose.onAllNodesWithContentDescription("Add to favorites").assertCountEquals(0)
    }

    @Test
    fun optionalButtonsCanBeShown() {
        compose.setContent {
            PbmTheme {
                Column {
                    NowPlayingScreen(
                        state, actions, onCollapse = { calls += "collapse" },
                        modifier = Modifier.weight(1f),
                        buttons = PlayerButtons.All,
                    )
                    MiniPlayer(state, actions, onClick = {}, buttons = PlayerButtons.All)
                }
            }
        }
        compose.onNodeWithContentDescription("Collapse player").performClick()
        // Now Playing's controls have a "Next track" too; the mini player's is the second.
        compose.onAllNodesWithContentDescription("Next track").assertCountEquals(2)[1].performClick()
        assertEquals(listOf("collapse", "next"), calls)
    }

    @Test
    fun nowPlayingGesturesSetToNoneAreIgnored() {
        val none = PlayerGestureAction.None
        nowPlaying(
            PlayerGestures(
                artworkTap = none,
                artworkDoubleTap = none,
                artworkLongPress = none,
                artworkSwipeLeft = none,
                artworkSwipeRight = none,
                nowPlayingSwipeDown = none,
            ),
        )
        artwork.gesture { click() }
        artwork.gesture { doubleClick() }
        artwork.gesture { longClick() }
        artwork.gesture { swipeLeft() }
        artwork.gesture { swipeRight() }
        artwork.gesture { swipeDown() }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun tapFiresWithoutWaitingForADoubleTapWhenDoubleTapIsNone() {
        nowPlaying(PlayerGestures(artworkDoubleTap = PlayerGestureAction.None))
        compose.mainClock.autoAdvance = false
        artwork.performTouchInput { click() }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(listOf("playPause"), calls)
    }

    @Test
    fun customConfigRemapsGestures() {
        nowPlaying(PlayerGestures(artworkSwipeLeft = PlayerGestureAction.PlayPause, artworkTap = PlayerGestureAction.ShowArtist))
        artwork.gesture { swipeLeft() }
        artwork.gesture { click() }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("playPause", "artist"), calls)
    }

    @Test
    fun miniPlayerSwipesSkipAndASwipeUpOrATapOpens() {
        miniPlayer()
        mini.gesture { swipeLeft() }
        mini.gesture { swipeRight() }
        mini.gesture { swipeUp() }
        artwork.gesture { click() }
        assertEquals(listOf("next", "previous", "open", "open"), calls)
    }

    @Test
    fun miniPlayerGesturesSetToNoneAreIgnored() {
        val none = PlayerGestureAction.None
        miniPlayer(PlayerGestures(miniPlayerSwipeLeft = none, miniPlayerSwipeRight = none, miniPlayerSwipeUp = none))
        mini.gesture { swipeLeft() }
        mini.gesture { swipeRight() }
        // The card's own click may still see a drag that ends inside it; no skip may happen.
        assertEquals(emptyList<String>(), calls.filter { it == "next" || it == "previous" })
        calls.clear()
        mini.gesture { swipeUp() }
        assertEquals(emptyList<String>(), calls)
    }

    private fun miniActions() = mini.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    @Test
    fun screenReadersGetWhatTheMiniPlayersSwipesDoAndDismissing() {
        miniPlayer()
        assertEquals(listOf("Next track", "Previous track", "Open Now Playing", "Dismiss player"), miniActions())
        mini.performCustomAccessibilityActionWithLabel("Previous track")
        mini.performCustomAccessibilityActionWithLabel("Open Now Playing")
        assertEquals(listOf("previous", "open"), calls)
    }

    @Test
    fun screenReadersGetOnlyTheMiniSwipesThatAreOnAndCanAlwaysSkip() {
        val none = PlayerGestureAction.None
        miniPlayer(PlayerGestures(miniPlayerSwipeLeft = PlayerGestureAction.PlayPause, miniPlayerSwipeRight = PlayerGestureAction.PlayPause,
            miniPlayerSwipeUp = none))
        assertEquals(listOf("Play / pause", "Next track", "Dismiss player"), miniActions())
        mini.performCustomAccessibilityActionWithLabel("Play / pause")
        assertEquals(listOf("playPause"), calls)
    }

    private fun effect(action: PlayerGestureAction) = when (action) {
        PlayerGestureAction.PlayPause -> "playPause"
        PlayerGestureAction.Next -> "next"
        PlayerGestureAction.Previous -> "previous"
        PlayerGestureAction.ShowAlbum -> "album"
        PlayerGestureAction.ShowArtist -> "artist"
        PlayerGestureAction.OpenPlayer -> "open"
        PlayerGestureAction.ClosePlayer -> "collapse"
        PlayerGestureAction.SeekBackTenSeconds -> "seek -10000"
        PlayerGestureAction.SeekForwardTenSeconds -> "seek 10000"
        PlayerGestureAction.Favorite -> "favorite"
        PlayerGestureAction.None, PlayerGestureAction.QueueBack, PlayerGestureAction.QueueFront -> error("not a player's: $action")
    }

    @Test
    fun everyActionOfferedForTheMiniPlayerDoesSomethingThere() {
        var gestures by mutableStateOf(PlayerGestures.Default)
        compose.setContent {
            PbmTheme {
                MiniPlayer(state, actions, onClick = { calls += "open" }, gestures = gestures,
                    onShowAlbum = { calls += "album" }, onShowArtist = { calls += "artist" })
            }
        }
        for (action in GesturePlace.MiniPlayer.actions - PlayerGestureAction.None) {
            gestures = PlayerGestures(miniPlayerSwipeUp = action)
            compose.waitForIdle()
            calls.clear()
            mini.gesture { swipeUp() }
            assertEquals(action.name, listOf(effect(action)), calls)
        }
    }

    @Test
    fun everyActionOfferedForNowPlayingDoesSomethingThere() {
        var gestures by mutableStateOf(PlayerGestures.Default)
        compose.setContent {
            PbmTheme {
                NowPlayingScreen(state, actions, onCollapse = { calls += "collapse" }, gestures = gestures,
                    onShowAlbum = { calls += "album" }, onShowArtist = { calls += "artist" })
            }
        }
        for (action in GesturePlace.NowPlaying.actions - PlayerGestureAction.None) {
            gestures = PlayerGestures(artworkTap = action, artworkDoubleTap = PlayerGestureAction.None)
            compose.waitForIdle()
            calls.clear()
            artwork.gesture { click() }
            assertEquals(action.name, listOf(effect(action)), calls)
        }
    }

    @Test
    fun songChangeKeepsOnlyTheNewArtworkOnceSettled() {
        var shown by mutableStateOf(state)
        compose.setContent { PbmTheme { NowPlayingScreen(shown, actions, onCollapse = {}) } }
        shown = shown.copy(currentTrackId = "2", title = "Other song")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Album artwork").assertExists()
        compose.onNodeWithTextExists("Other song")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithTextExists(text: String) {
        onNodeWithText(text).assertExists()
    }
}
