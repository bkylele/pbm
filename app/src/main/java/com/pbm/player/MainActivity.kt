package com.pbm.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.pbm.player.diagnostics.CrashLog
import com.pbm.player.ui.MusicApp
import com.pbm.player.ui.diagnostics.LaunchCrashDialog
import com.pbm.player.ui.theme.PbmTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val crashLog = (application as PbmApplication).crashLog
        setContent {
            PbmTheme {
                // Nothing of the app itself (library, player) starts until the user opens it here.
                var opened by rememberSaveable { mutableStateOf(!crashLog.keepsCrashingAtLaunch()) }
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
