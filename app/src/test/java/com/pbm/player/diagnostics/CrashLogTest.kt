package com.pbm.player.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.time.ZoneOffset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashLogTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    // Own prefs file: the Application's own CrashLog (started by Robolectric) uses the default one.
    private val PREFS = "crash_log_test"
    private val dir = File(context.filesDir, "test_crash_reports")
    private var now = 1_700_000_000_000L
    private var uptime = 5_000L
    private val originalHandler = Thread.getDefaultUncaughtExceptionHandler()

    private fun newLog(log: String? = "line 1\nline 2\n") =
        CrashLog(context, dir, clock = { now }, zone = ZoneOffset.UTC, recentLog = { log }, prefsName = PREFS, uptime = { uptime })

    @Before
    fun setUp() {
        dir.deleteRecursively()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
    }

    private fun crash(log: CrashLog, message: String = "boom") {
        val handler = Thread.getDefaultUncaughtExceptionHandler()!!
        handler.uncaughtException(Thread.currentThread(), IllegalStateException(message, RuntimeException("the cause")))
    }

    @Test
    fun uncaughtExceptionWritesReportAndCallsPreviousHandler() {
        var seen: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> seen = e }
        val log = newLog()
        log.install()

        crash(log)

        assertEquals("boom", seen?.message)
        val report = log.reports().single()
        assertEquals(CrashKind.Crash, report.kind)
        assertEquals(now, report.timeMs)
        val text = report.readText()
        assertTrue(text, "Time: 2023-11-14T22:13:20Z" in text)
        assertTrue(text, "App: " in text && "release" in text || "debug" in text)
        assertTrue(text, "Android: " in text && "SDK 36" in text)
        assertTrue(text, "Device: " in text)
        assertTrue(text, "Process: " in text)
        assertTrue(text, "Thread: ${Thread.currentThread().name}" in text)
        assertTrue(text, "java.lang.IllegalStateException: boom" in text)
        assertTrue(text, "Caused by: java.lang.RuntimeException: the cause" in text)
        assertTrue(text, "line 2" in text)
    }

    @Test
    fun failingLogReaderOrWriterNeverThrows() {
        var called = false
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> called = true }
        val log = CrashLog(context, dir, clock = { now }, recentLog = { error("no logcat") }, prefsName = PREFS)
        log.install()
        crash(log)
        assertTrue(called)
        assertEquals(1, log.reports().size)

        // Unwritable directory: a plain file where the directory should be.
        val blocked = File(context.filesDir, "blocked").apply { delete(); writeText("x") }
        called = false
        val broken = CrashLog(context, File(blocked, "sub"), recentLog = { null }, prefsName = PREFS)
        broken.install()
        crash(broken)
        assertTrue(called)
    }

    @Test
    fun installingTwiceDoesNotWriteTwice() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog()
        log.install()
        log.install()
        crash(log)
        assertEquals(1, log.reports().size)
    }

    @Test
    fun keepsOnlyNewestTen() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog()
        log.install()
        repeat(13) { i ->
            now += 1_000
            crash(log, "crash $i")
        }
        val reports = log.reports()
        assertEquals(10, reports.size)
        assertTrue(reports.first().readText().contains("crash 12"))
        assertTrue(reports.last().readText().contains("crash 3"))
        assertEquals(10, dir.listFiles()!!.size)
    }

    @Test
    fun seenBookkeepingAndClear() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog()
        log.install()
        assertEquals(0, log.unseenCount())
        now += 1_000
        crash(log)
        assertEquals(1, log.unseenCount())
        log.markAllSeen()
        assertEquals(0, log.unseenCount())
        now += 1_000
        crash(log)
        assertEquals(1, log.unseenCount())
        assertEquals(2, log.reports().size)
        log.clear()
        assertTrue(log.reports().isEmpty())
        assertEquals("", log.shareText())
    }

    /** A phone whose battery ran out can start with its clock set years back. */
    @Test
    fun aCrashIsShownEvenWhenTheClockWentBack() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog()
        log.install()
        repeat(CrashLog.MAX_REPORTS) {
            now += 1_000
            crash(log, "old crash")
        }
        log.markAllSeen()

        now = 1_600_000_000_000L
        crash(log, "crash with a wrong clock")

        assertEquals(1, log.unseenCount())
        assertEquals(CrashLog.MAX_REPORTS, log.reports().size)
        val newest = log.reports().first().readText()
        assertTrue(newest, "crash with a wrong clock" in newest)
        assertTrue(newest, "Time: 2020-09-13T" in newest)
    }

    @Test
    fun onlyRepeatedCrashesSoonAfterTheStartCountAsCrashingAtLaunch() {
        fun runUntilCrash(afterMs: Long) {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            val log = newLog()
            log.install()
            uptime += afterMs
            crash(log)
        }
        runUntilCrash(afterMs = 800)
        assertFalse("once", newLog().keepsCrashingAtLaunch())
        runUntilCrash(afterMs = CrashLog.LAUNCH_MS)
        assertFalse("the second one was later", newLog().keepsCrashingAtLaunch())
        runUntilCrash(afterMs = 800)
        assertTrue("twice", newLog().keepsCrashingAtLaunch())
        newLog().launchSucceeded()
        assertFalse("after a launch that went well", newLog().keepsCrashingAtLaunch())
    }

    @Test
    fun sameMillisecondCrashesDoNotOverwrite() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog()
        log.install()
        crash(log, "first")
        crash(log, "second")
        assertEquals(2, log.reports().size)
    }

    @Test
    fun reportIsCapped() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog(log = "x".repeat(1_000_000))
        log.install()
        crash(log)
        val text = log.reports().single().readText()
        assertTrue(text.length <= CrashLog.MAX_REPORT_CHARS)
        assertTrue("IllegalStateException: boom" in text)
    }

    @Test
    fun shareTextIsNewestFirstAndCapped() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog(log = "y".repeat(100_000))
        log.install()
        repeat(4) { i ->
            now += 1_000
            crash(log, "crash $i")
        }
        val text = log.shareText()
        assertTrue(text.length <= CrashLog.MAX_SHARE_CHARS)
        // The newest report is first and always present; older ones are cut when over the cap.
        assertTrue(text.startsWith("===== crash ") && "crash 3" in text)
        assertTrue("IllegalStateException: crash 0" !in text)
        // Small reports all fit, in order.
        log.clear()
        val small = newLog()
        small.install()
        repeat(3) { i ->
            now += 1_000
            crash(small, "small $i")
        }
        val all = small.shareText()
        assertTrue(all.indexOf("small 2") < all.indexOf("small 1"))
        assertTrue(all.indexOf("small 1") < all.indexOf("small 0"))
    }

    @Test
    fun shareTextNeverExceedsCapWithLargeReports() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val log = newLog(log = "z".repeat(100_000))
        log.install()
        repeat(5) { i ->
            now += 1_000
            crash(log, "big $i")
        }
        val text = log.shareText()
        assertEquals(CrashLog.MAX_SHARE_CHARS, text.length)
        assertTrue("big 4" in text)
    }

    private fun addExit(reason: Int, timestamp: Long, description: String, trace: String? = null) {
        val builder = ApplicationExitInfoBuilder.newBuilder()
            .setReason(reason)
            .setTimestamp(timestamp)
            .setDescription(description)
            .setProcessName(context.packageName)
            .setStatus(0)
        if (trace != null) builder.setTraceInputStream(ByteArrayInputStream(trace.toByteArray()))
        val manager = context.getSystemService(ActivityManager::class.java)
        shadowOf(manager).addApplicationExitInfo(builder.build())
    }

    @Test
    fun exitReasonsRecordOnlyNewAnrsAndNativeCrashes() {
        val log = newLog()
        // Old history is remembered, not reported.
        addExit(ApplicationExitInfo.REASON_ANR, 1_000, "old anr", "old trace")
        log.recordExitReasons()
        assertTrue(log.reports().isEmpty())

        addExit(ApplicationExitInfo.REASON_ANR, 2_000, "Input dispatching timed out", "\"main\" prio=5 tid=1 Blocked\n  at Foo.bar")
        addExit(ApplicationExitInfo.REASON_LOW_MEMORY, 3_000, "lowmem")
        addExit(ApplicationExitInfo.REASON_CRASH, 4_000, "java crash")
        addExit(ApplicationExitInfo.REASON_CRASH_NATIVE, 5_000, "signal 11", "BINARY-TOMBSTONE")
        log.recordExitReasons()

        val reports = log.reports()
        assertEquals(listOf(CrashKind.Native, CrashKind.Freeze), reports.map { it.kind })
        assertEquals(listOf(5_000L, 2_000L), reports.map { it.timeMs })
        val anr = reports[1].readText()
        assertTrue(anr, "Input dispatching timed out" in anr)
        assertTrue(anr, "\"main\" prio=5 tid=1 Blocked" in anr)
        assertTrue(anr, "Time: 1970-01-01T00:00:02Z" in anr)
        val native = reports[0].readText()
        assertTrue(native, "signal 11" in native)
        assertFalse(native, "BINARY-TOMBSTONE" in native)

        // Nothing new: nothing more is written.
        log.recordExitReasons()
        assertEquals(2, log.reports().size)
    }

    @Test
    fun exitReasonReportsCountAsUnseen() {
        val log = newLog()
        log.recordExitReasons()
        addExit(ApplicationExitInfo.REASON_ANR, now + 5_000, "anr", "trace")
        log.recordExitReasons()
        assertEquals(1, log.unseenCount())
        log.markAllSeen()
        assertEquals(0, log.unseenCount())
        assertSame(CrashKind.Freeze, log.reports().single().kind)
    }
}
