package com.pbm.player.ui

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.pbm.player.MainActivity
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.playback.PlaybackService
import com.pbm.player.testing.FakeDocuments
import com.pbm.player.testing.startBindablePlaybackService
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * The whole app under Robolectric: the real activity, view models and playback service, with a
 * folder served by [FakeDocuments]. Songs can't actually be decoded here, so the flow checks
 * the UI: library -> tap a song -> mini player -> Now Playing -> back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AppFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var service: ServiceController<PlaybackService>

    @Before
    fun setUp() {
        listOf("library_cache.json", "queue.json").forEach { File(app.filesDir, it).delete() }
        listOf("library", "playback").forEach { app.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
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
    fun browsePlayExpandAndCollapse() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // The saved folder is scanned on launch.
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("My Music").assertIsDisplayed()
            compose.onNodeWithText("Alpha").assertIsDisplayed()

            // Tapping a song brings up the mini player (the only place with an "Album artwork" image here).
            compose.onNodeWithText("Beta").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasContentDescription("Album artwork")).fetchSemanticsNodes().isNotEmpty()
            }

            // The mini player opens Now Playing; collapsing returns to the library.
            compose.onNodeWithContentDescription("Album artwork").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodes(hasContentDescription("Collapse player")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Now playing").assertIsDisplayed()
            compose.onNodeWithContentDescription("Collapse player").performClick()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("2 songs")).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
