package com.pbm.player

import android.app.Application
import android.media.AudioManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.pbm.player.data.FavoritesStore
import com.pbm.player.data.SharedLibrary
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.playback.PlaybackFailures
import com.pbm.player.playback.PlaybackHistory
import com.pbm.player.playback.PlaybackPreloadCache
import com.pbm.player.playback.TagLyrics
import com.pbm.player.playback.browse.Browsing
import com.pbm.player.ui.components.artworkImageLoader
import com.pbm.player.ui.settings.SettingsPreferences
import com.pbm.player.widget.PlayerWidgets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Holds what the app's parts share: the UI, the playback service, the widgets and cars all run in
 * this process, and find each other's stores and state here. Everything is made when first used.
 *
 * It also starts crash logging, and provides the artwork image loader to Coil.
 */
class PbmApplication : Application(), SingletonImageLoader.Factory {
    internal val crashLog by lazy { CrashLog(this) }
    /** The settings, shared by the screens, the playback service, backups and cars. */
    internal val settings by lazy { SettingsPreferences(this) }
    internal val playbackCache by lazy { PlaybackPreloadCache(this) }
    internal val playbackHistory = PlaybackHistory()
    /** Songs the playback service had to skip, for the app to mention. */
    internal val playbackFailures = PlaybackFailures()
    /** Names PBM's sound towards the phone, the same as long as the app runs. */
    internal val audioSessionId by lazy { getSystemService(AudioManager::class.java).generateAudioSessionId() }
    /** The lyrics in the current song's file. */
    internal val tagLyrics = TagLyrics()
    /** The hearted songs, shared by every screen and the playback service. */
    internal val favorites by lazy { FavoritesStore(this).also { widgets.followFavorites(it.state) } }
    /** The library for those who show it outside the app's screens. */
    internal val library by lazy { SharedLibrary(this) }
    internal val browsing by lazy { Browsing(this, library, favorites) }
    /** Where the songs that play now are from, for the queue's header ("Next from: Songs"). Set it before they start. */
    internal val playbackContextName = MutableStateFlow<String?>(null)
    internal val widgets by lazy { PlayerWidgets(this) }
    /** Completed once the previous run's exit reasons are on disk, so the crash dialog can't miss them. */
    internal val exitReasonsRecorded = CompletableDeferred<Unit>()
    /** For the playback service's files, one task at a time. */
    internal val playbackFiles = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    override fun onCreate() {
        super.onCreate()
        // First, so that a crash in anything below is captured too.
        crashLog.install()
        // File I/O (and reading the exit history): keep it off the main thread, and never fatal.
        Thread({
            try {
                crashLog.recordExitReasons()
            } finally {
                exitReasonsRecorded.complete(Unit)
            }
        }, "crash-log-exit-reasons").start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = artworkImageLoader(context)
}
