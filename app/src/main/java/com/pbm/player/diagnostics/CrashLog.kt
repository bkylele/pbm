package com.pbm.player.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** What went wrong. [code] is part of the report's file name, [label] is shown to people. */
enum class CrashKind(val code: String, val label: String) {
    Crash("crash", "crash"),
    Freeze("anr", "freeze (ANR)"),
    Native("native", "native crash"),
}

/** One saved report. The text is read on demand: reports can be large and mostly aren't needed. */
data class CrashReport(val timeMs: Long, val kind: CrashKind, val file: File) {
    fun readText(): String = try {
        file.readText()
    } catch (_: Exception) {
        ""
    }
}

/**
 * Keeps crash, freeze (ANR) and native crash reports in the app's private files, so a tester can
 * send them from the phone without adb or logcat. Reports are plain text files named
 * `<time>-<kind>.txt` in [directory], newest [MAX_REPORTS] kept.
 *
 * Everything here is best effort: a crash logger that crashes would hide the original problem.
 * [install] and [recordExitReasons] never throw. The file work is blocking, so call
 * [recordExitReasons] and the readers off the main thread.
 *
 * Extension point: new report sources (e.g. a watchdog) only need to call [write].
 */
class CrashLog(
    private val context: Context,
    private val directory: File = File(context.filesDir, "crash_reports"),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Recent log lines of this process, or null. Injectable because logcat doesn't exist in unit tests. */
    private val recentLog: () -> String? = ::readOwnLogcat,
    prefsName: String = PREFS_NAME,
    /** Milliseconds that keep counting whatever the phone's clock is set to. */
    private val uptime: () -> Long = SystemClock::elapsedRealtime,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    /**
     * Writes a report for every uncaught exception, then hands over to the previous handler so
     * Android still shows its crash dialog and kills the process. Safe to call twice (tests,
     * restarts): an already installed handler is wrapped only once.
     */
    fun install() {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        val previous = if (current is Handler) current.previous else current
        Thread.setDefaultUncaughtExceptionHandler(Handler(previous, installedAt = uptime()))
    }

    private inner class Handler(
        val previous: Thread.UncaughtExceptionHandler?,
        private val installedAt: Long,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            try {
                write(CrashKind.Crash, nextStamp(), crashText(thread, throwable))
            } catch (_: Throwable) {
                // Never let reporting replace or hide the real crash.
            }
            try {
                // On disk before the process ends, so not apply().
                if (uptime() - installedAt < LAUNCH_MS) prefs.edit(commit = true) { putInt(KEY_LAUNCH_CRASHES, launchCrashes + 1) }
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * The time a new crash is filed under: now, but always after the reports already there. A
     * phone that ran out of power can start with its clock far back, and a report older than the
     * ones already seen would never be shown, or be deleted as the oldest. The report's text
     * still gives the phone's own time.
     */
    private fun nextStamp(): Long =
        maxOf(clock(), (reports().firstOrNull()?.timeMs ?: 0L) + 1, prefs.getLong(KEY_SEEN, 0L) + 1)

    private val launchCrashes get() = prefs.getInt(KEY_LAUNCH_CRASHES, 0)

    /**
     * True when the app crashed within [LAUNCH_MS] of starting, twice in a row. Opening it as
     * usual would likely crash again before anyone can reach the report, so the report comes first.
     */
    fun keepsCrashingAtLaunch(): Boolean = launchCrashes >= 2

    /** Call once the app has run for [LAUNCH_MS]: earlier crashes at launch no longer count. */
    fun launchSucceeded() {
        if (launchCrashes > 0) prefs.edit { remove(KEY_LAUNCH_CRASHES) }
    }

    /**
     * Saves a report for each freeze (ANR) or native crash since the last call. Java crashes are
     * skipped (already captured by [install]) and so are the normal kills (low memory, user
     * swipe, ...). The first run only remembers where the history ends, so old events aren't
     * reported as new. Needs API 30; does nothing before.
     */
    fun recordExitReasons() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return
            val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 0)
            val newest = exits.maxOfOrNull { it.timestamp } ?: 0L
            if (!prefs.contains(KEY_EXIT_HANDLED)) {
                prefs.edit { putLong(KEY_EXIT_HANDLED, newest) }
                return
            }
            val handled = prefs.getLong(KEY_EXIT_HANDLED, 0L)
            for (exit in exits.filter { it.timestamp > handled }.sortedBy { it.timestamp }) {
                val kind = when (exit.reason) {
                    ApplicationExitInfo.REASON_ANR -> CrashKind.Freeze
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.Native
                    else -> continue
                }
                try {
                    write(kind, exit.timestamp, exitText(kind, exit))
                } catch (_: Exception) {
                    // One unreadable entry shouldn't lose the others.
                }
            }
            if (newest > handled) prefs.edit { putLong(KEY_EXIT_HANDLED, newest) }
        } catch (_: Exception) {
        }
    }

    /** Saved reports, newest first. */
    fun reports(): List<CrashReport> =
        directory.listFiles().orEmpty().mapNotNull(::parse).sortedByDescending { it.file.name }

    /** Number of reports newer than the last [markAllSeen]. */
    fun unseenCount(): Int {
        val seen = prefs.getLong(KEY_SEEN, 0L)
        return reports().count { it.timeMs > seen }
    }

    fun markAllSeen() {
        val newest = reports().firstOrNull()?.timeMs ?: 0L
        prefs.edit { putLong(KEY_SEEN, maxOf(clock(), newest)) }
    }

    /** Deletes all reports. */
    fun clear() {
        directory.listFiles().orEmpty().forEach { it.delete() }
    }

    /**
     * All reports, newest first, as one text for a share intent. Capped at [MAX_SHARE_CHARS]: strings
     * cross Binder as UTF-16 (2 bytes a char) and EXTRA_TEXT is copied again into the intent's ClipData,
     * so this must stay far below the ~1 MB transaction limit. When it doesn't fit, the oldest reports are cut first.
     */
    fun shareText(): String {
        val out = StringBuilder()
        for (report in reports()) {
            val room = MAX_SHARE_CHARS - out.length
            if (room <= 0) break
            val text = "===== ${report.kind.label} ${report.file.name} =====\n${report.readText()}\n\n"
            out.append(if (text.length > room) text.take(room) else text)
        }
        return out.toString()
    }

    private fun write(kind: CrashKind, timeMs: Long, text: String) {
        directory.mkdirs()
        // Zero-padded time sorts by name; bump the time on the rare clash so no report is lost.
        var stamp = timeMs
        var file = File(directory, "%015d-%s.txt".format(stamp, kind.code))
        while (file.exists()) {
            stamp++
            file = File(directory, "%015d-%s.txt".format(stamp, kind.code))
        }
        file.writeText(text.take(MAX_REPORT_CHARS))
        directory.listFiles().orEmpty().sortedByDescending { it.name }.drop(MAX_REPORTS).forEach { it.delete() }
    }

    private fun parse(file: File): CrashReport? {
        val match = FILE_NAME.matchEntire(file.name) ?: return null
        val kind = CrashKind.entries.firstOrNull { it.code == match.groupValues[2] } ?: return null
        return CrashReport(match.groupValues[1].toLong(), kind, file)
    }

    private fun crashText(thread: Thread, throwable: Throwable): String {
        val head = header(CrashKind.Crash, clock(), "Thread: ${thread.name}") +
            "\n" + throwable.stackTraceToString().take(MAX_TRACE_CHARS)
        val log = try {
            recentLog()
        } catch (_: Throwable) {
            null
        }
        if (log.isNullOrBlank()) return head
        // Keep the end of the log: the lines just before the crash matter most.
        val room = MAX_REPORT_CHARS - head.length - LOG_TITLE.length
        return if (room <= 0) head else head + LOG_TITLE + log.takeLast(room)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun exitText(kind: CrashKind, exit: ApplicationExitInfo): String {
        val extra = "Process: ${exit.processName}\nDescription: ${exit.description}\nStatus: ${exit.status}\n" +
            "Importance: ${exit.importance}\n"
        val head = header(kind, exit.timestamp, extra.trimEnd())
        // ANR traces are text thread dumps. The native crash stream is a binary tombstone: skip it.
        if (kind != CrashKind.Freeze) return head + "\n"
        val trace = try {
            exit.traceInputStream?.use { it.readCapped(MAX_TRACE_CHARS) }
        } catch (_: Exception) {
            null
        }
        return head + "\nThread dump:\n" + (trace ?: "(not available)") + "\n"
    }

    private fun header(kind: CrashKind, timeMs: Long, vararg extra: String): String {
        val info = context.applicationInfo
        val (versionName, versionCode) = try {
            @Suppress("DEPRECATION")
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            (pkg.versionName ?: "?") to PackageInfoCompat.getLongVersionCode(pkg).toString()
        } catch (_: Exception) {
            "?" to "?"
        }
        val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(timeMs), zone)
        return buildString {
            appendLine("PBM ${kind.label} report")
            appendLine("Time: ${DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time)}")
            appendLine("App: $versionName ($versionCode), ${if (info.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) "debug" else "release"}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            if (kind == CrashKind.Crash) appendLine("Process: ${processName()}")
            extra.forEach { appendLine(it) }
        }
    }

    private fun processName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) android.app.Application.getProcessName() else context.packageName

    companion object {
        const val MAX_REPORTS = 10
        /** A crash this soon after the start counts as a crash at launch. */
        const val LAUNCH_MS = 10_000L
        const val MAX_REPORT_CHARS = 256 * 1024
        const val MAX_SHARE_CHARS = 64 * 1024
        private const val MAX_TRACE_CHARS = 128 * 1024
        private const val LOG_LINES = 400
        private const val LOGCAT_TIMEOUT_MS = 2_000L
        private const val LOG_TITLE = "\nRecent log:\n"
        private const val PREFS_NAME = "crash_log"
        private const val KEY_SEEN = "seen_ms"
        private const val KEY_LAUNCH_CRASHES = "launch_crashes"
        private const val KEY_EXIT_HANDLED = "exit_handled_ms"
        private val FILE_NAME = Regex("(\\d{15})-([a-z]+)\\.txt")

        /**
         * This process's last log lines. Apps may read their own process's logcat without any
         * permission. Hard 2 s limit (the reading happens on another thread so a stuck logcat
         * can't hold up the crash); null if anything goes wrong.
         */
        fun readOwnLogcat(): String? {
            var process: java.lang.Process? = null
            try {
                process = ProcessBuilder("logcat", "-d", "-t", LOG_LINES.toString(), "--pid=${android.os.Process.myPid()}")
                    .redirectErrorStream(true)
                    .start()
                val output = StringBuilder()
                val reader = Thread {
                    try {
                        process.inputStream.bufferedReader().use { input ->
                            val buffer = CharArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                synchronized(output) { output.append(buffer, 0, n) }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                reader.isDaemon = true
                reader.start()
                if (!process.waitFor(LOGCAT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) process.destroyForcibly()
                reader.join(500)
                return synchronized(output) { output.toString() }
            } catch (_: Throwable) {
                return null
            } finally {
                process?.destroy()
            }
        }

        private fun InputStream.readCapped(maxChars: Int): String {
            val out = StringBuilder()
            val reader = bufferedReader()
            val buffer = CharArray(8192)
            while (out.length < maxChars) {
                val n = reader.read(buffer, 0, minOf(buffer.size, maxChars - out.length))
                if (n < 0) break
                out.append(buffer, 0, n)
            }
            return out.toString()
        }
    }
}
