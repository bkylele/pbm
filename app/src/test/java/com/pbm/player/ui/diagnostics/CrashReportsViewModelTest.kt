package com.pbm.player.ui.diagnostics

import android.app.Application
import com.pbm.player.diagnostics.CrashLog
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashReportsViewModelTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val log = CrashLog(app, recentLog = { null })

    @Before
    fun setUp() {
        File(app.filesDir, "crash_reports").deleteRecursively()
        app.getSharedPreferences("crash_log", 0).edit().clear().commit()
    }

    private fun addReport() {
        val old = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            log.install()
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("late"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old)
        }
    }

    @Test
    fun refreshWaitsForExitReasonsToBeRecorded() {
        val recorded = CompletableDeferred<Unit>()
        val vm = CrashReportsViewModel(app, log, recorded)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        // The report is written after the view model started refreshing, like the exit-reasons thread does.
        addReport()
        assertFalse(vm.state.value.showDialog)

        recorded.complete(Unit)
        // refresh() hops to Dispatchers.IO; give it time to come back to the main looper.
        val deadline = System.currentTimeMillis() + 5_000
        while (!vm.state.value.showDialog && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(vm.state.value.showDialog)
    }
}
