package com.pbm.player.ui

import android.app.Activity
import android.app.Application
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.pbm.player.MainActivity
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.playback.PlaybackService
import com.pbm.player.playback.toMediaItem
import com.pbm.player.testing.FakeDocuments
import com.pbm.player.testing.PLAYER_STEP
import com.pbm.player.testing.silentSong
import com.pbm.player.testing.startBindablePlaybackService
import com.pbm.player.testing.waitUntil
import com.pbm.player.ui.components.ALPHABET_INDEX_TAG
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.player.MINI_PLAYER_TAG
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.QUEUE_LIST_TAG
import com.pbm.player.ui.player.SPLIT_DIVIDER_TAG
import com.pbm.player.ui.player.TURNTABLE_ARM_TAG
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SkipAnimation
import com.pbm.player.ui.settings.SettingsPreferences
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import com.pbm.player.ui.settings.Backup
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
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
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

/**
 * The whole app under Robolectric: the real activity, view models and playback service, with a
 * folder served by [FakeDocuments]. Songs can't actually be decoded here, so the flows check
 * the UI: library -> tap a song -> mini player -> Now Playing -> back, and the tabs, sorting and
 * album / artist pages built from fake tags.
 */
@OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AppFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>

    @Before
    fun setUp() {
        listOf("library_cache.json", "queue.json", "favorites.json").forEach { File(app.filesDir, it).delete() }
        listOf("library", "playback", "settings").forEach { app.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        FakeDocuments.reset()
        FakeDocuments.dir("music", "My Music", "Alpha.mp3" to "audio/mpeg", "Beta.flac" to "audio/flac", "notes.txt" to "text/plain")
        FakeDocuments.install()
        LibraryPreferences(app).folderUri = FakeDocuments.treeUri("music")
        service = startBindablePlaybackService(app)
    }

    @After
    fun tearDown() {
        service.destroy()
    }

    @Test
    fun aSongsLyricsFileShowsOnNowPlaying() {
        FakeDocuments.dir("music", "My Music", "Alpha.mp3" to "audio/mpeg", "Beta.flac" to "audio/flac", "Beta.lrc" to "text/plain")
        FakeDocuments.content("music/Beta.lrc", File(app.cacheDir, "Beta.lrc").apply { writeText("[00:00.00]The first line\n[00:20.00]The second") })
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Album artwork").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasContentDescription("Lyrics")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Lyrics").performClick()
            compose.onNodeWithText("The first line").assertIsDisplayed()
            compose.onNodeWithText("The second").assertIsDisplayed()
        }
    }

    @Test
    fun savesABackupAndRestoresIt() {
        val file = File(app.cacheDir, "picked.json").apply { delete() }
        SettingsPreferences(app).run { write(read().copy(relativeSeeking = true)) }
        LibraryPreferences(app).songSort = SortOrder(SongSortKey.Title, reversed = true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
            assertTrue(top("Beta") < top("Alpha"))
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("General").performClick()

            /** The user picks [file] in the system's file picker. */
            fun pick(button: String, action: String, message: String) {
                compose.onNodeWithText(button).performClick()
                compose.waitForIdle()
                scenario.onActivity { activity ->
                    val request = shadowOf(activity).nextStartedActivityForResult
                    assertEquals(action, request.intent.action)
                    shadowOf(activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
                }
                compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText(message)).fetchSemanticsNodes().isNotEmpty() }
            }
            pick("Save to file", Intent.ACTION_CREATE_DOCUMENT, "Saved your settings and 0 favorites")

            // Changed in the app, which has to notice the old values when they return.
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Playback").performClick()
            compose.onNodeWithText("Relative seeking").performClick()
            compose.onNodeWithText("Relative seeking").assertIsOff()
            LibraryPreferences(app).songSort = SortOrder(SongSortKey.Title)
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("General").performClick()

            pick("Restore", Intent.ACTION_OPEN_DOCUMENT, "Restored your settings and 0 favorites")
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Playback").performClick()
            compose.onNodeWithText("Relative seeking").assertIsOn()
            assertEquals(SortOrder(SongSortKey.Title, reversed = true), LibraryPreferences(app).songSort)
        }
    }

    /** Restoring writes the settings first and then waits for the library, and the screen is usable meanwhile. */
    @Test
    fun aSwitchToggledAfterARestoreWroteTheSettingsKeepsThem() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("Playback").performClick()
            Backup(app).restore("""{"app": "PBM", "version": 1, "settings": {"relative_seeking": true}}""")
            compose.onNodeWithText("Keep playing after closing the app").performClick()
            compose.waitForIdle()
            assertTrue(SettingsPreferences(app).read().run { relativeSeeking && keepPlayingWhenClosed })
            compose.onNodeWithText("Relative seeking").assertIsOn()
        }
    }

    @Test
    fun theMiniPlayersSwipesOpenTheSongsAlbumAndArtist() {
        tag("music/Alpha.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Beta.flac", "Beta", "Amy", "Silver", track = 1)
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("mini_swipe_up", PlayerGestureAction.ShowAlbum.name)
            .putString("mini_swipe_left", PlayerGestureAction.ShowArtist.name).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(MINI_PLAYER_TAG).performTouchInput { swipeUp() }
            waitForText(app.getString(R.string.album_add_to_queue))
            compose.onNodeWithContentDescription("Back").performClick()
            waitForText("2 songs")
            compose.onNodeWithTag(MINI_PLAYER_TAG).performTouchInput { swipeLeft() }
            waitForText(app.getString(R.string.artist_queue_artist))
        }
    }

    @Test
    fun playsWhatAnAssistantWasAskedFor() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, "beta").setPackage(app.packageName)
            assertEquals(MainActivity::class.java.name, app.packageManager.resolveActivity(intent, 0)?.activityInfo?.name)
            scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
            compose.waitUntil(TIMEOUT_MS) {
                shadowOf(Looper.getMainLooper()).idle()
                compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodesWithText("Beta").assertCountEquals(2) // In the list and in the mini player.
        }
    }

    @Test
    fun saysWhenItDoesNotHaveWhatAnAssistantWasAskedFor() {
        listOf("Alpha.mp3", "Beta.flac").forEach { FakeDocuments.content("music/$it", silentSong(File(app.cacheDir, "$it.wav"))) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            val session = service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(app.packageName, 1, 1, 0, 0, true, Bundle.EMPTY, true))!!
            compose.onNodeWithText("Beta").performClick()
            fun waitForPlayer(condition: Player.() -> Boolean) = compose.waitUntil(TIMEOUT_MS) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
                session.player.condition()
            }
            waitForPlayer { isPlaying }
            session.player.pause()
            waitForPlayer { !isPlaying }
            fun say(query: String, extras: Bundle = Bundle()) {
                val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, query).putExtras(extras)
                scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
            }
            say("Zebra")
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("PBM didn't find “Zebra”")).fetchSemanticsNodes().isNotEmpty() }
            assertFalse("what was paused stays paused", session.player.playWhenReady)
            assertEquals("Beta", session.player.mediaMetadata.title)
            say("alpha")
            waitForPlayer { isPlaying && mediaMetadata.title == "Alpha" }
        }
    }

    /** A cloud drive can take its time, and Android makes the screen anew when the phone is turned. */
    @Test
    fun aBackupRestoredWhileThePhoneIsTurnedIsNotUndone() {
        val file = Uri.parse("content://cloud/backup.json")
        val saved = """{"app": "PBM", "version": 1, "settings": {"relative_seeking": true}, "sorting": {"song_sort_reversed": true}}"""
        val slow = CountDownLatch(1)
        shadowOf(app.contentResolver).registerInputStream(file, object : ByteArrayInputStream(saved.toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                slow.await(20, TimeUnit.SECONDS)
                return super.read(b, off, len)
            }
        })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("General").performClick()
            compose.onNodeWithText("Restore").performClick()
            compose.waitForIdle()
            scenario.onActivity { shadowOf(it).receiveResult(shadowOf(it).nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(file)) }
            scenario.recreate()
            slow.countDown()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("Restored your settings and 0 favorites")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Playback").performClick()
            compose.onNodeWithText("Relative seeking").assertIsOn()
            // Changing another setting must not bring the old ones back.
            compose.onNodeWithText("Keep playing after closing the app").performClick()
            assertTrue(SettingsPreferences(app).read().run { relativeSeeking && keepPlayingWhenClosed })
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("Beta")).fetchSemanticsNodes().isNotEmpty() }
            fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
            assertTrue("the songs are sorted anew", top("Beta") < top("Alpha"))
        }
    }

    @Test
    fun browsePlayExpandAndCollapse() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // The saved folder is scanned on launch.
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("PBM").assertIsDisplayed()
            compose.onNodeWithText("Alpha").assertIsDisplayed()

            // Tapping a song brings up the mini player (the only place with an "Album artwork" image here).
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty()
            }

            // The mini player opens Now Playing; collapsing returns to the library.
            compose.onNodeWithContentDescription("Album artwork").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasText("Now playing")).fetchSemanticsNodes().isNotEmpty()
            }
            // A phone has no room for the queue beside the player.
            compose.onNodeWithTag(SPLIT_DIVIDER_TAG).assertDoesNotExist()
            compose.onNodeWithTag(QUEUE_LIST_TAG).assertDoesNotExist()
            compose.onNodeWithText("Now playing").assertIsDisplayed()
            // The close arrow is hidden by default; the title offers closing as a screen-reader action.
            compose.onNodeWithText("Now playing").performCustomAccessibilityActionWithLabel("Collapse player")
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun swipingDownDismissesTheMiniPlayerUntilAnotherSongIsSelected() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            val miniPlayer = compose.onNodeWithTag(MINI_PLAYER_TAG)
            val shuffle = compose.onNodeWithContentDescription("Shuffle")
            val restingShuffleTop = shuffle.fetchSemanticsNode().positionInRoot.y
            miniPlayer.assertDoesNotExist()

            compose.onNodeWithText("Alpha").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(MINI_PLAYER_TAG)).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            assertTrue(shuffle.fetchSemanticsNode().positionInRoot.y < restingShuffleTop)
            compose.mainClock.autoAdvance = false
            try {
                miniPlayer.performTouchInput { swipeDown() }
                compose.waitUntil(TIMEOUT_MS) {
                    compose.mainClock.advanceTimeByFrame()
                    shadowOf(Looper.getMainLooper()).idle()
                    service.get().sessions.single().player.mediaItemCount == 0
                }
                compose.mainClock.advanceTimeBy(80)
                assertEquals(restingShuffleTop, shuffle.fetchSemanticsNode().positionInRoot.y, 0.5f)
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(MINI_PLAYER_TAG)).fetchSemanticsNodes().isEmpty() }

            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(MINI_PLAYER_TAG)).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun draggingTheMiniPlayerRevealsTheSongsBehindIt() {
        val songs = List(30) { "Song ${(it + 1).toString().padStart(2, '0')}.mp3" to "audio/mpeg" }
        FakeDocuments.dir("music", "My Music", *songs.toTypedArray())
        // Songs that play, or a message about ones that don't would cover the picture.
        val song = silentSong(File(app.cacheDir, "long.wav"), durationSeconds = 240)
        songs.forEach { (name, _) -> FakeDocuments.content("music/$name", song) }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("30 songs")
            val inMiniPlayer = hasTestTag(MINI_PLAYER_TAG) or hasAnyAncestor(hasTestTag(MINI_PLAYER_TAG))
            val songRows = compose.onAllNodes(hasText("Song ", substring = true) and !inMiniPlayer)
            fun bottomOfSongs() = songRows.fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
            val originalListBottom = bottomOfSongs()

            compose.onNodeWithText("Song 01").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(MINI_PLAYER_TAG)).fetchSemanticsNodes().isNotEmpty() }
            val miniPlayer = compose.onNodeWithTag(MINI_PLAYER_TAG)
            fun cardTop() = miniPlayer.fetchSemanticsNode().boundsInRoot.top
            val restingCardTop = cardTop()
            val alphabetBottom = compose.onNodeWithTag(ALPHABET_INDEX_TAG).fetchSemanticsNode().boundsInRoot.bottom
            assertTrue(alphabetBottom <= restingCardTop)
            miniPlayer.performTouchInput {
                down(center)
                moveBy(Offset(0f, height * 0.5f), delayMillis = 200)
            }

            assertTrue(cardTop() > restingCardTop)
            assertEquals(originalListBottom, bottomOfSongs(), 1f)
            val screenshotDir = File("build/screenshots").apply { mkdirs() }
            File(screenshotDir, "mini_player_drag.png").outputStream().use {
                check(compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }

            miniPlayer.performTouchInput { cancel() }
            assertEquals(restingCardTop, cardTop(), 1f)

            val verticalList = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            compose.onNode(verticalList).performScrollToIndex(songs.size)
            val lastSong = compose.onNode(hasText("Song 30") and !inMiniPlayer).fetchSemanticsNode()
            assertTrue(lastSong.boundsInRoot.bottom < cardTop())
        }
    }

    /** Picked in the settings, on the player at once, and still there after a restart. */
    @Test
    fun aPlayerStylePickedInTheSettingsIsUsedByThePlayer() {
        fun open(vararg labels: String) = labels.forEach { compose.onNodeWithText(it).performClick() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Settings").performClick()
            open("Appearance", "Player style", "Turntable", "Card deck", "Squiggle")
            val picked = PlayerStyle(CoverShape.Vinyl, SkipAnimation.CardDeck, SeekBarStyle.Squiggle)
            assertEquals(picked, SettingsPreferences(app).read().appearance.playerStyle)
            // Back through the pages it came from.
            listOf("Show the large cover", "General", "2 songs").forEach { page ->
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText(page)).fetchSemanticsNodes().isNotEmpty() }
            }
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Album artwork").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("Now playing")).fetchSemanticsNodes().isNotEmpty() }
            // Only the turntable has an arm.
            compose.onNodeWithTag(TURNTABLE_ARM_TAG, useUnmergedTree = true).assertIsDisplayed()

            scenario.recreate()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(TURNTABLE_ARM_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun backFromEverySettingsPageReturnsToWhereItWasOpenedFrom() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            val hub = "Gestures" // The hub's last link: no page of the settings shows it.
            // Each page: the link that opens it, something only it shows, and the pages it leads on to.
            class Page(val link: String, val content: String, val pages: List<Page> = emptyList())
            val pages = listOf(
                Page("General", "Choose folder"),
                Page("Playback", "Relative seeking"),
                Page("Sound", "Crossfade", listOf(Page("Equalizer", "Use equalizer"))),
                Page("Appearance", "Show the large cover", listOf(Page("Player style", "Turntable"))),
                Page("Gestures", "Artwork · tap"),
            )
            fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
            fun visit(page: Page, from: String) {
                compose.onNodeWithText(page.link).performClick()
                compose.onNodeWithText(page.content).assertIsDisplayed()
                page.pages.forEach { visit(it, from = page.content) }
                back()
                compose.onNodeWithText(from).assertIsDisplayed()
                assertFalse("${page.link} is still there", page.content != "Artwork · tap" && shows(page.content))
            }
            pages.forEach { visit(it, from = hub) }
            compose.onNodeWithText("Settings").assertIsDisplayed()

            back()
            compose.onNodeWithText("PBM").assertIsDisplayed()
        }
    }

    @Test
    fun aSecondBackTapOnAClosingPageDoesNotCloseThePageBelow() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("General").performClick()
            compose.onNodeWithText("Choose folder").assertIsDisplayed()

            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("Back").performClick()
            compose.mainClock.advanceTimeBy(120)
            // Mid-slide both pages show a back arrow; the closing page's has moved further right.
            val arrows = compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes()
            assertEquals(2, arrows.size)
            val closing = arrows.maxBy { it.boundsInRoot.left }
            compose.onAllNodesWithContentDescription("Back")[arrows.indexOf(closing)].performClick()
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()

            // Only General closed: the settings hub is showing, not the library (or nothing).
            compose.onNodeWithText("Appearance").assertIsDisplayed()
            compose.onAllNodesWithText("2 songs").assertCountEquals(0)
        }
    }

    @Test
    fun aSongRowSwipeSetToClosePlayerLeavesTheLibraryAlone() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("list_swipe_left", PlayerGestureAction.ClosePlayer.name).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            // Most of the row's width, starting clear of the fast-scroll strip at the right edge.
            compose.onNodeWithText("Alpha").performTouchInput {
                swipe(Offset(width - 64.dp.toPx(), centerY), Offset(8.dp.toPx(), centerY), 300)
            }
            compose.waitForIdle()
            // There is no player to close. The library page used to be popped off the back stack,
            // so later navigation had nothing to come back to.
            compose.onNodeWithText("2 songs").assertIsDisplayed()
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("Appearance").assertIsDisplayed()
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("2 songs").assertIsDisplayed()
        }
    }

    @Test
    fun theMiniPlayerGlidesAsTheLibraryTabsLeaveWithThePage() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR)
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold", track = 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("1 song")
            compose.onNodeWithText("Alpha").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(MINI_PLAYER_TAG)).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            fun miniPlayerTop() = compose.onNodeWithTag(MINI_PLAYER_TAG).fetchSemanticsNode().boundsInRoot.top
            val withTabs = miniPlayerTop()

            compose.onNodeWithContentDescription("Albums").performClick()
            compose.waitForIdle()

            compose.mainClock.autoAdvance = false
            compose.onAllNodesWithText("Gold").onFirst().performClick()
            compose.mainClock.advanceTimeBy(MOTION_MEDIUM / 2L)
            val midway = miniPlayerTop()
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            val withoutTabs = miniPlayerTop()
            // The album page has no tabs, so the mini player sits lower; halfway through the
            // page transition the tabs were still shrinking, so it was on its way, not there yet.
            assertTrue("mini player at $midway, $withTabs with tabs, $withoutTabs without", midway > withTabs && midway < withoutTabs)
        }
    }

    @Test
    fun settledSettingsBackRewindsTheOpeningSlide() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            val hubTitle = compose.onNodeWithText("Settings")
            val hubLeft = hubTitle.fetchSemanticsNode().positionInRoot.x
            compose.onNodeWithText("Playback").performClick()
            val submenu = compose.onNodeWithText("Relative seeking")
            val submenuLeft = submenu.fetchSemanticsNode().positionInRoot.x
            val screenWidth = compose.onRoot().fetchSemanticsNode().size.width.toFloat()

            compose.mainClock.autoAdvance = false
            try {
                compose.onNodeWithContentDescription("Back").performClick()
                // Both slides have finished at the end of opening, so they start Back in place.
                compose.mainClock.advanceTimeBy(48)
                assertEquals(submenuLeft, submenu.fetchSemanticsNode().positionInRoot.x, 0.5f)
                assertEquals(hubLeft - screenWidth / 5, hubTitle.fetchSemanticsNode().positionInRoot.x, 1f)
                compose.mainClock.advanceTimeBy(176)
                val outgoingDelta = submenu.fetchSemanticsNode().positionInRoot.x - submenuLeft
                val incomingDelta = hubTitle.fetchSemanticsNode().positionInRoot.x - hubLeft
                assertTrue("Submenu moved $outgoingDelta px", outgoingDelta in 1f..screenWidth / 5)
                assertTrue("Settings hub moved $incomingDelta px", incomingDelta in -screenWidth / 5..-1f)
            } finally {
                compose.mainClock.autoAdvance = true
            }
            submenu.assertDoesNotExist()
            hubTitle.assertIsDisplayed()
        }
    }

    @Test
    fun backDuringOpeningRewindsTheSettingsTransition() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("Settings").assertIsDisplayed()
            val submenu = compose.onNodeWithText("Relative seeking")
            compose.mainClock.autoAdvance = false
            try {
                compose.onNodeWithText("Playback").performClick()
                compose.mainClock.advanceTimeBy(96)
                val openingLeft = submenu.fetchSemanticsNode().positionInRoot.x
                assertTrue(openingLeft > 0f)

                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                val returningPositions = List(10) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.onAllNodes(hasText("Relative seeking")).fetchSemanticsNodes()
                        .singleOrNull()?.positionInRoot?.x
                }
                assertTrue(
                    "Opening was at $openingLeft px and Back moved it through $returningPositions",
                    returningPositions.any { it != null && it > openingLeft },
                )
            } finally {
                compose.mainClock.autoAdvance = true
            }
            submenu.assertDoesNotExist()
            compose.onNodeWithText("Settings").assertIsDisplayed()
        }
    }

    @Test
    fun playbackTogglesStartWithDefaultsAndSurviveActivityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithText("Playback").performClick()
            val clearQueue = compose.onNodeWithText("Clear queue on shuffle play")
            val relativeSeek = compose.onNodeWithText("Relative seeking")
            clearQueue.assertIsOn().performClick().assertIsOff()
            relativeSeek.assertIsOff().performClick().assertIsOn()

            scenario.recreate()
            clearQueue.assertIsOff()
            relativeSeek.assertIsOn()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Settings").assertIsDisplayed()
        }
    }

    @Test
    fun openingSettingsHidesTheMiniPlayer() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Choose folder").assertDoesNotExist()
            compose.onNodeWithText("Alpha").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty()
            }

            compose.onNodeWithContentDescription("Settings").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("Settings")).fetchSemanticsNodes().isNotEmpty() }

            assertTrue(compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodes(hasText("Now playing")).fetchSemanticsNodes().isEmpty())

            compose.onNodeWithText("General").performClick()
            waitForText("Choose folder")
            compose.onNodeWithText("My Music").assertIsDisplayed()
            compose.onNodeWithContentDescription("Album artwork").assertDoesNotExist()

            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Settings").assertIsDisplayed()
        }
    }

    @Test
    fun firstRunFolderSetupOpensGeneralSettings() {
        LibraryPreferences(app).folderUri = null
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("Choose your music folder")
            compose.onNodeWithText("Choose folder").performClick()
            waitForText("No folder selected")
            compose.onNodeWithText("General").assertIsDisplayed()
            compose.onNodeWithText("Choose folder").assertIsDisplayed()
        }
    }

    @Test
    fun browseAlbumsAndArtistsAndSortSongs() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR, "Gamma.mp3" to "audio/mpeg")
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        // An album title with characters that need escaping in a navigation route.
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold/Silver 100%", track = 2)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold/Silver 100%", track = 1)
        tag("music/Gamma.mp3", "Gamma", "Zed", "Other", track = 1)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("3 songs")

            // Reversing the title order puts Gamma above Alpha.
            assertTrue(top("Alpha") < top("Gamma"))
            compose.onNodeWithContentDescription("Sort by Title, ascending").performClick()
            compose.onNodeWithText("Reverse order").performClick()
            compose.waitUntil(TIMEOUT_MS) { top("Gamma") < top("Alpha") }

            // Albums tab -> album: songs in track-number order, with the artist linked.
            compose.onNodeWithContentDescription("Albums").performClick()
            waitForText("2 albums")
            compose.onNodeWithText("Gold/Silver 100%").performClick()
            waitForText("Beta")
            assertTrue(top("Beta") < top("Alpha"))
            compose.onNodeWithText("Play").performClick()
            // The mini player (with its own artwork) appears under the album's cover.
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().size == 2
            }

            // Album -> its artist: their album and both songs.
            // (The first "Amy" is the album's artist line; the rows and mini player show it too.)
            compose.onAllNodesWithText("Amy").onFirst().performClick()
            waitForText("1 album · 2 songs")
            compose.onNodeWithText("Songs").assertIsDisplayed()

            // Back twice to the library, then the Artists tab.
            compose.onNodeWithContentDescription("Back").performClick()
            waitForText("Gold/Silver 100%")
            compose.onNodeWithContentDescription("Back").performClick()
            waitForText("2 albums")
            compose.onNodeWithContentDescription("Artists").performClick()
            waitForText("2 artists")
            compose.onNodeWithText("Zed").performClick()
            waitForText("Gamma")
            compose.onNodeWithText("1 album · 1 song").assertIsDisplayed()
        }
    }

    @Test
    fun aQueueConfirmationReplacesTheOneOnScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            // Beta first: once it is queued the mini player names it too, and Alpha's row is still the only "Alpha".
            fun queue(title: String) =
                compose.onNodeWithText(title).performCustomAccessibilityActionWithLabel(app.getString(R.string.queue_add_end))
            queue("Beta")
            waitForText(app.getString(R.string.queue_added_end, "Beta"))
            queue("Alpha")
            // Long before the first message's time is up.
            compose.mainClock.advanceTimeBy(1_000)
            compose.onNodeWithText(app.getString(R.string.queue_added_end, "Alpha")).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.queue_added_end, "Beta")).assertDoesNotExist()
        }
    }

    @Test
    fun addingAnAlbumEnqueuesItsSongsAndShowsConfirmation() {
        tag("music/Alpha.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Beta.flac", "Beta", "Amy", "Gold", track = 2)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Albums").performClick()
            waitForText("1 album")
            compose.onNodeWithText("Gold").performClick()
            compose.onNodeWithText(app.getString(R.string.album_add_to_queue)).performClick()

            waitForQueueConfirmation(R.string.queue_album_added, expectedSongs = 2)
        }
    }

    @Test
    fun addingAnArtistEnqueuesTheirSongsAcrossAlbumsAndShowsConfirmation() {
        tag("music/Alpha.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Beta.flac", "Beta", "Amy", "Silver", track = 1)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Artists").performClick()
            waitForText("1 artist")
            compose.onNodeWithText("Amy").performClick()
            compose.onNodeWithText(app.getString(R.string.artist_queue_artist)).performClick()

            waitForQueueConfirmation(R.string.queue_artist_added, expectedSongs = 2)
        }
    }

    @Test
    fun addingSelectedSongsEnqueuesThemAndShowsConfirmation() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithText("Alpha").performTouchInput { longClick() }
            compose.onNodeWithText("Beta").performClick()
            compose.onNodeWithContentDescription(app.getString(R.string.library_queue_selected)).performClick()

            waitForQueueConfirmation(R.string.queue_selection_added, expectedSongs = 2)
        }
    }

    @Test
    fun addingSelectedArtistSongsQueuesOnlyTheSelectionAndShowsConfirmation() {
        tag("music/Alpha.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Beta.flac", "Beta", "Amy", "Silver", track = 1)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithContentDescription("Artists").performClick()
            waitForText("1 artist")
            compose.onNodeWithText("Amy").performClick()
            compose.onNodeWithText("Beta").performTouchInput { longClick() }
            compose.onNodeWithContentDescription(app.getString(R.string.library_queue_selected)).performClick()

            waitForQueueConfirmation(R.string.queue_selection_added, expectedSongs = 1)
            assertEquals("Beta", service.get().sessions.single().player.currentMediaItem?.mediaMetadata?.title)
        }
    }

    @Test
    fun heartsFromThePlayerAnAlbumAndASelectionMeetInTheFavoritesTab() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR, "c.mp3" to "audio/mpeg", "d.mp3" to "audio/mpeg")
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold", track = 2)
        tag("music/c.mp3", "Gamma", "Bo", "Loose", track = 1)
        tag("music/d.mp3", "Delta", "Bo", "Loose", track = 2)
        val add = app.getString(R.string.favorite_add)
        val remove = app.getString(R.string.favorite_remove)
        fun rowGamma() = compose.onAllNodesWithText("Gamma").onFirst() // The mini player names it too.

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("4 songs")
            // One song, from Now Playing. It is the last in the list, so the player stays on it although it can't be decoded here.
            compose.onNodeWithText("Gamma").performClick()
            openPlayer()
            compose.onNodeWithContentDescription(add).performClick()
            waitForDescription(remove)
            compose.onNodeWithText("Now playing").performCustomAccessibilityActionWithLabel("Collapse player")
            waitForText("4 songs")

            // Every song of an album, from its page.
            compose.onNodeWithContentDescription("Albums").performClick()
            compose.onNodeWithText("Gold").performClick()
            waitForDescription(add)
            compose.onNodeWithContentDescription(add).performClick()
            waitForText("2 songs added to favorites")
            compose.onNodeWithContentDescription("Back").performClick()
            waitForText("2 albums")

            compose.onNodeWithContentDescription("Favorites").performClick()
            waitForText("3 songs")
            compose.onNodeWithText("Delta").assertDoesNotExist()
            assertTrue(top("Alpha") < top("Beta") && top("Beta") < rowGamma().fetchSemanticsNode().positionInRoot.y) // The album was hearted last.

            // A selection takes several off at once, and undoing brings exactly those back.
            compose.onNodeWithText("Alpha").performTouchInput { longClick() }
            rowGamma().performClick()
            compose.onNodeWithContentDescription(remove).performClick()
            waitForText("2 songs removed from favorites")
            waitForText("1 song")
            compose.onNodeWithText(app.getString(R.string.favorite_undo)).performClick()
            waitForText("3 songs")
            assertTrue(top("Alpha") < top("Beta") && top("Beta") < rowGamma().fetchSemanticsNode().positionInRoot.y)

            // Playing from the tab queues the favorites only.
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                shadowOf(Looper.getMainLooper()).idle()
                service.get().sessions.single().player.mediaItemCount == 3
            }
        }
    }

    @Test
    fun aSongThatCannotBePlayedIsSkippedAndNamedOnceTheAppIsOnScreen() {
        val failures = (app as PbmApplication).playbackFailures
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            scenario.moveToState(Lifecycle.State.CREATED) // In the background.
            service.get().sessions.single().player.apply {
                setMediaItem(Track("gone", Uri.parse("content://test/gone"), "Gone song").toMediaItem())
                prepare()
                play()
            }
            waitUntil(step = PLAYER_STEP) { failures.state.value != null }
            assertEquals(1, failures.state.value?.songs)

            scenario.moveToState(Lifecycle.State.RESUMED)
            val message = "Couldn't play “Gone song”. The file is missing or can't be opened."
            waitForText(message)
            compose.onNodeWithText(message).assertIsDisplayed()
            compose.mainClock.advanceTimeBy(15_000)
            compose.onNodeWithText(message).assertDoesNotExist()
            assertEquals(null, failures.state.value)
        }
    }

    private fun waitForDescription(text: String) =
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithContentDescription(text).fetchSemanticsNodes().size == 1 }

    private fun waitForQueueConfirmation(messageId: Int, expectedSongs: Int) {
        val message = app.getString(messageId)
        waitForText(message)
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.waitUntil(TIMEOUT_MS) {
            service.get().sessions.single().player.mediaItemCount == expectedSongs
        }
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText(message).assertDoesNotExist()
    }

    @Test
    fun artworkGesturesOpenTheAlbumAndTheArtist() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR)
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy feat. Bo", "Gold", track = 1)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold", track = 2)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithText("Alpha").performClick()
            openPlayer()

            // Double tap on the artwork: the album of the song.
            compose.onNodeWithContentDescription("Album artwork").performTouchInput { doubleClick() }
            waitForText("Gold") // The album page's title (elsewhere "Gold" is only part of longer texts).
            compose.onNodeWithText("Gold").assertIsDisplayed()

            // Long press: its artist ("Amy feat. Bo" counts as Amy), with both songs.
            compose.onNodeWithContentDescription("Back").performClick()
            waitForText("2 songs")
            openPlayer()
            compose.onNodeWithContentDescription("Album artwork").performTouchInput { longClick() }
            waitForText("1 album · 2 songs")
            compose.onAllNodesWithText("Amy").onFirst().assertIsDisplayed()
        }
    }

    /** Every way to open a page that is open already: one Back must still leave it. */
    @Test
    fun aPageIsNotOpenedOverItself() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR)
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold", track = 2)
        SettingsPreferences(app).run { write(read().copy(gestures = PlayerGestures(listSwipeLeft = PlayerGestureAction.ShowAlbum))) }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
            // Two taps before the first one has shown anything.
            val settings = compose.onNodeWithContentDescription("Settings").fetchSemanticsNode()
            val tap = checkNotNull(settings.config[SemanticsActions.OnClick].action)
            compose.runOnIdle { repeat(2) { tap() } }
            compose.onNodeWithText("Appearance").assertIsDisplayed()
            back()
            compose.onNodeWithText("2 songs").assertIsDisplayed()

            // From the album's page, a swipe on its song and then the player lead to that page.
            compose.onNodeWithContentDescription("Albums").performClick()
            waitForText("1 album")
            compose.onNodeWithText("Gold").performClick()
            waitForText("Beta")
            compose.onNodeWithText("Beta").performTouchInput {
                swipe(Offset(width - 64.dp.toPx(), centerY), Offset(8.dp.toPx(), centerY), 300)
            }
            compose.waitForIdle()
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(MINI_PLAYER_TAG).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(MINI_PLAYER_TAG).performClick()
            waitForText("Now playing")
            compose.onNodeWithContentDescription("Album artwork").performTouchInput { doubleClick() }
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("Now playing").fetchSemanticsNodes().isEmpty() }
            compose.onAllNodesWithText("Gold").onFirst().assertIsDisplayed()
            back()
            compose.onNodeWithText("1 album").assertIsDisplayed()
        }
    }

    @Test
    fun theOpenQueueSurvivesTurningThePhone() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            compose.onNodeWithText("Alpha").performClick()
            openPlayer()
            compose.onNodeWithText("Up Next", substring = true).performClick()
            compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()

            // Closing the player closes it for good.
            repeat(2) { scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
            waitForText("2 songs")
            openPlayer()
            compose.onNodeWithTag(QUEUE_LIST_TAG).assertDoesNotExist()
        }
    }

    /** Downloaded, copied or synced while PBM is open, or while another app was: nobody has to pull down for it. */
    @Test
    fun songsThatArriveInTheFolderShowUpByThemselves() {
        fun waitForSongs(count: Int) = waitUntil(step = PLAYER_STEP) { compose.onAllNodes(hasText("$count songs")).fetchSemanticsNodes().isNotEmpty() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            waitUntil { FakeDocuments.watched == listOf("music") }
            FakeDocuments.arrives("music", "Gamma.mp3", "audio/mpeg")
            waitForSongs(3)
            compose.onNodeWithText("Gamma").assertIsDisplayed()

            // A new album, whose songs come in after its folder was seen.
            FakeDocuments.arrives("music", "Gold", DocumentsContract.Document.MIME_TYPE_DIR)
            waitUntil(step = PLAYER_STEP) { "music/Gold" in FakeDocuments.watched }
            FakeDocuments.arrives("music/Gold", "Delta.mp3", "audio/mpeg")
            waitForSongs(4)

            // In another app.
            scenario.moveToState(Lifecycle.State.CREATED)
            waitUntil(step = PLAYER_STEP) { FakeDocuments.openListings.isEmpty() }
            FakeDocuments.arrives("music/Gold", "Epsilon.mp3", "audio/mpeg")
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitForSongs(5)
        }
    }

    /** The folder's memory card is out for a moment, or a cloud drive doesn't answer. */
    @Test
    fun aFailedRescanLeavesTheSongsOnScreenAndOffersToTryAgain() {
        val failed = app.getString(R.string.library_scan_failed)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            FakeDocuments.offline += "music"
            fun pullDown() = compose.onNodeWithText("Alpha").performTouchInput { swipeDown(startY = centerY, endY = centerY + 300.dp.toPx()) }
            pullDown()
            waitForText(failed)
            compose.onNodeWithText("Alpha").assertIsDisplayed()
            // It was said: turning the phone doesn't say it again.
            scenario.recreate()
            waitForText("2 songs")
            compose.onNodeWithText(failed).assertDoesNotExist()

            // The next failure is. (Not before the first message is gone: it would pass for the second.)
            pullDown()
            waitForText(failed)
            compose.onNodeWithText("Alpha").assertIsDisplayed()
            FakeDocuments.offline.clear()
            FakeDocuments.dir("music", "My Music", "Alpha.mp3" to "audio/mpeg", "Beta.flac" to "audio/flac", "Gamma.mp3" to "audio/mpeg")
            compose.onNodeWithText(app.getString(R.string.library_error_retry)).performClick()
            waitForText("3 songs")
            compose.onNodeWithText(failed).assertDoesNotExist()
        }
    }

    @Test
    fun aFolderThatPbmMayNoLongerReadCanBeChosenAgain() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            FakeDocuments.failing += "music"
            compose.onNodeWithText("Alpha").performTouchInput { swipeDown(startY = centerY, endY = centerY + 300.dp.toPx()) }
            waitForText(app.getString(R.string.library_no_access))
            compose.onNodeWithText("Alpha").assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.library_action_choose_folder)).performClick()
            compose.waitForIdle()
            scenario.onActivity { assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, shadowOf(it).nextStartedActivityForResult?.intent?.action) }
        }
    }

    /** The queue plays on when a rescan finds one of its songs gone, so its rows still work. */
    @Test
    fun aQueueRowOfASongTheLibraryLostCanBeMadeAFavorite() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("queue_swipe_left", PlayerGestureAction.Favorite.name).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty() }
            FakeDocuments.dir("music", "My Music", "Alpha.mp3" to "audio/mpeg")
            compose.onNodeWithText("Alpha").performTouchInput { swipeDown(startY = centerY, endY = centerY + 300.dp.toPx()) }
            waitForText("1 song")
            openPlayer()
            compose.onNodeWithText("Up Next", substring = true).performClick()
            compose.onNode(hasText("Beta") and hasAnyAncestor(hasTestTag(QUEUE_LIST_TAG))).performTouchInput { swipeLeft() }
            waitForText(app.resources.getQuantityString(R.plurals.favorites_added, 1, 1))
            assertEquals(listOf("Beta"), (app as PbmApplication).favorites.state.value?.songs?.map { it.title })
        }
    }

    @Test
    @Config(qualifiers = "w690dp-h841dp-xxhdpi")
    fun anUnfoldedPhoneShowsTheQueueBesideThePlayer() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR)
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold", track = 2)

        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText("2 songs")
            compose.onNodeWithText("Alpha").performClick()
            openPlayer()
            // The queue is part of the screen, beside the player, with the divider between them.
            compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
            compose.onNodeWithTag(SPLIT_DIVIDER_TAG).assertIsDisplayed()
            val divider = compose.onNodeWithTag(SPLIT_DIVIDER_TAG).fetchSemanticsNode().boundsInRoot
            val queue = compose.onNodeWithTag(QUEUE_LIST_TAG).fetchSemanticsNode().boundsInRoot
            assertTrue(queue.left >= divider.center.x)

            // Drag the divider to either edge: the button on the side left over brings both back.
            for (edge in listOf(-1, 1)) {
                compose.onNodeWithTag(SPLIT_DIVIDER_TAG).performTouchInput {
                    swipe(center, center + Offset(edge * 330.dp.toPx(), 0f), 1_000)
                }
                compose.waitUntil(TIMEOUT_MS) {
                    compose.onAllNodesWithContentDescription("Show player and queue").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag(SPLIT_DIVIDER_TAG).assertDoesNotExist()
                compose.onNodeWithContentDescription("Show player and queue").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(SPLIT_DIVIDER_TAG).assertIsDisplayed()
                compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
                compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
            }
        }
    }

    @Test
    fun theBackGestureSlidesThePlayerDownAndRewindsMenuPages() {
        FakeDocuments.dir("music", "My Music", "Gold" to DocumentsContract.Document.MIME_TYPE_DIR)
        FakeDocuments.dir("music/Gold", "Gold", "a.mp3" to "audio/mpeg", "b.mp3" to "audio/mpeg")
        tag("music/Gold/a.mp3", "Alpha", "Amy", "Gold", track = 1)
        tag("music/Gold/b.mp3", "Beta", "Amy", "Gold", track = 2)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("2 songs")
            compose.onNodeWithText("Alpha").performClick()
            openPlayer()

            // Halfway through a back swipe the player has followed the finger down...
            val restingTop = top("Now playing")
            scenario.backGesture(progress = 0.5f)
            assertTrue(top("Now playing") > restingTop + 50)
            // ...and letting go finishes the slide back to the library.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasText("Now playing")).fetchSemanticsNodes().isEmpty()
            }

            // Either edge scrubs the same rewind, so the album moves back toward its opening position.
            compose.onNodeWithContentDescription("Albums").performClick()
            waitForText("1 album")
            compose.onNodeWithText("Gold").performClick()
            waitForText("Beta")
            val back = compose.onNodeWithContentDescription("Back")
            val restingBounds = back.fetchSemanticsNode().boundsInRoot
            val screenWidth = compose.onRoot().fetchSemanticsNode().size.width.toFloat()
            scenario.backGesture(progress = 0.75f)
            val leftSwipeBounds = back.fetchSemanticsNode().boundsInRoot
            assertEquals(restingBounds.width, leftSwipeBounds.width, 0.5f)
            assertTrue(leftSwipeBounds.left - restingBounds.left in 1f..screenWidth / 5)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("1 album")

            compose.onNodeWithText("Gold").performClick()
            waitForText("Beta")
            scenario.backGesture(progress = 0.75f, edge = BackEventCompat.EDGE_RIGHT)
            assertEquals(leftSwipeBounds, back.fetchSemanticsNode().boundsInRoot)
            scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            compose.onNodeWithText("PBM").assertDoesNotExist()
            assertEquals(restingBounds, back.fetchSemanticsNode().boundsInRoot)
        }
    }

    /** Starts a predictive back swipe from [edge] and holds it at [progress]. */
    private fun ActivityScenario<MainActivity>.backGesture(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) {
        onActivity {
            val dispatcher = it.onBackPressedDispatcher
            val origin = if (edge == BackEventCompat.EDGE_LEFT) 10f else it.resources.displayMetrics.widthPixels - 10f
            val travel = if (edge == BackEventCompat.EDGE_LEFT) 190f else -190f
            dispatcher.dispatchOnBackStarted(BackEventCompat(origin, 800f, 0f, edge))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(origin + travel, 800f, progress, edge))
        }
        compose.waitForIdle()
    }

    /** Opens Now Playing from the mini player (the only artwork on the library screen). */
    private fun openPlayer() {
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Album artwork").performClick()
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodes(hasText("Now playing")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun tag(id: String, title: String, artist: String, album: String, track: Int) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(FakeDocuments.treeUri("music"), id)
        val source = DataSource.toDataSource(app, uri)
        mapOf(
            MediaMetadataRetriever.METADATA_KEY_TITLE to title,
            MediaMetadataRetriever.METADATA_KEY_ARTIST to artist,
            MediaMetadataRetriever.METADATA_KEY_ALBUM to album,
            MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER to "$track",
        ).forEach { (key, value) -> ShadowMediaMetadataRetriever.addMetadata(source, key, value) }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Vertical position of the node showing [text], to check the order of list rows. */
    private fun top(text: String): Float = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
