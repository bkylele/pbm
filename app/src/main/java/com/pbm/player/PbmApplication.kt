package com.pbm.player

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.playback.PlaybackHistory
import com.pbm.player.playback.PlaybackPreloadCache
import com.pbm.player.ui.components.artworkImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application class: starts crash logging and provides the app-wide artwork image loader to Coil.
 */
class PbmApplication : Application(), SingletonImageLoader.Factory {
    internal val playbackCache by lazy { PlaybackPreloadCache(this) }
    internal val playbackHistory = PlaybackHistory()
    internal val playbackFiles = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    override fun onCreate() {
        super.onCreate()
        // First, so that a crash in anything below is captured too.
        val crashLog = CrashLog(this)
        crashLog.install()
        // File I/O (and reading the exit history): keep it off the main thread, and never fatal.
        Thread({ crashLog.recordExitReasons() }, "crash-log-exit-reasons").start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = artworkImageLoader(context)
}
