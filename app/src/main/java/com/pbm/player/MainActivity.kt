package com.pbm.player

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.playback.PlayerViewModel
import com.pbm.player.ui.MusicApp
import com.pbm.player.ui.diagnostics.LaunchCrashDialog
import com.pbm.player.ui.theme.PbmTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val player: PlayerViewModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        playWhatWasSaid(intent)
    }

    /** "Play Yellow on PBM", said to the phone's assistant, opens the app with this request. */
    private fun playWhatWasSaid(intent: Intent) {
        if (intent.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return // Opened from recents: said long ago.
        player.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent.extras)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val crashLog = (application as PbmApplication).crashLog
        val keepsCrashing = crashLog.keepsCrashingAtLaunch()
        if (savedInstanceState == null && !keepsCrashing) playWhatWasSaid(intent)
        setContent {
            PbmTheme {
                // Nothing of the app itself (library, player) starts until the user opens it here.
                var opened by rememberSaveable { mutableStateOf(!keepsCrashing) }
                if (opened) {
                    MusicApp()
                    LaunchedEffect(Unit) {
                        delay(CrashLog.LAUNCH_MS)
                        crashLog.launchSucceeded()
                    }
                } else {
                    LaunchCrashDialog(onOpen = { opened = true })
                }
            }
        }
    }
}
