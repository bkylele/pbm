package com.pbm.player.ui.diagnostics

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.testing.waitUntil
import java.io.File
import kotlinx.coroutines.job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashReportsUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val log = CrashLog(app)

    @Before
    fun setUp() {
        File(app.filesDir, "crash_reports").deleteRecursively()
        app.getSharedPreferences("crash_log", 0).edit().clear().commit()
    }

    private fun addReport() {
        val old = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            CrashLog(app, recentLog = { null }).also { it.install() }
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("kaboom"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old)
        }
        assertEquals(1, log.reports().size)
    }

    @Composable
    private fun Host() {
        val vm: CrashReportsViewModel = viewModel(factory = CrashReportsViewModel.Factory)
        CrashReportsMenu(vm)
        CrashReportDialog(vm)
    }

    @Test
    fun dialogShowsOnceAndShareSendsChooserAndMarksSeen() {
        addReport()
        compose.setContent { Host() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("PBM stopped unexpectedly").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("PBM stopped unexpectedly").assertIsDisplayed()

        compose.onNodeWithText("Share report").performClick()
        compose.waitUntil(5_000) { shadowOf(app).peekNextStartedActivity() != null }

        val chooser = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals("PBM crash report", send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(send.getStringExtra(Intent.EXTRA_TEXT)!!.contains("kaboom"))
        compose.onNodeWithText("PBM stopped unexpectedly").assertDoesNotExist()
        compose.waitUntil(5_000) { log.unseenCount() == 0 }
    }

    @Test
    fun notNowMarksSeenAndMenuOffersShareAndDelete() {
        addReport()
        compose.setContent { Host() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("PBM stopped unexpectedly").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Not now").performClick()
        compose.waitUntil(5_000) { log.unseenCount() == 0 }
        compose.onNodeWithText("PBM stopped unexpectedly").assertDoesNotExist()

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Share crash reports").assertIsDisplayed()
        compose.onNodeWithText("Delete crash reports").performClick()
        compose.waitUntil(5_000) { log.reports().isEmpty() }
        compose.onNodeWithContentDescription("More options").assertDoesNotExist()
    }

    @Test
    fun noReportsMeansNoMenuAndNoDialog() {
        lateinit var vm: CrashReportsViewModel
        compose.setContent {
            vm = viewModel(factory = CrashReportsViewModel.Factory)
            Host()
        }
        compose.waitForIdle()
        // The reports are read on another thread: only after that is "nothing" an answer.
        waitUntil { vm.viewModelScope.coroutineContext.job.children.none() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More options").assertDoesNotExist()
        compose.onNodeWithText("PBM stopped unexpectedly").assertDoesNotExist()
    }
}
