package com.pbm.player.ui.player

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi

/**
 * Counts how often each composable function runs (a first composition or a recomposition; a
 * skipped call isn't counted), by name, using the trace calls the Compose compiler puts at the
 * start of every composable (the ones Perfetto's composition tracing reads).
 *
 * Install it around the code to measure and [reset] it once the screen has settled.
 */
@OptIn(InternalComposeTracingApi::class)
internal class RecompositionCounter : CompositionTracer {
    private val counts = mutableMapOf<String, Int>()

    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
        // info is "fully.qualified.Name (File.kt:line)".
        counts.merge(info, 1, Int::plus)
    }

    override fun traceEventEnd() = Unit

    override fun isTraceInProgress() = true

    fun install() = Composer.setTracer(this)

    fun uninstall() = Composer.setTracer(null)

    fun reset() = counts.clear()

    /** Runs of the composable function [qualifiedName], e.g. "com.pbm.player.ui.player.QueueRow". */
    fun count(qualifiedName: String): Int = counts.entries.sumOf { (info, n) -> if (info.substringBefore(" (") == qualifiedName) n else 0 }

    /** Runs of every composable function and lambda defined in [file], e.g. "SeekBar.kt". */
    fun countInFile(file: String): Int = counts.entries.sumOf { (info, n) -> if (info.contains("($file:")) n else 0 }

    /** Runs of everything, minus what [exclude] matches (by its info string). */
    fun total(exclude: (String) -> Boolean = { false }): Int = counts.entries.sumOf { (info, n) -> if (exclude(info)) 0 else n }

    /** The busiest entries, for reading measurements in the test output. */
    fun summary(limit: Int = 25): String =
        counts.entries.sortedByDescending { it.value }.take(limit).joinToString("\n") { (info, n) -> "%6d  %s".format(n, info) }
}
