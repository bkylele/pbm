package com.pbm.player.ui.diagnostics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pbm.player.PbmApplication
import com.pbm.player.diagnostics.CrashLog
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the UI needs to know about saved crash reports. */
data class CrashReportsState(
    val reportCount: Int = 0,
    /** True while there are reports the user hasn't been told about yet. */
    val showDialog: Boolean = false,
)

/** Exposes [CrashLog] to the UI. All file access runs on [Dispatchers.IO]. */
class CrashReportsViewModel(
    application: Application,
    private val crashLog: CrashLog = CrashLog(application),
    /** Completes when the exit reasons of the previous run have been recorded; refresh waits for it. */
    private val exitReasonsRecorded: Deferred<Unit>? = (application as? PbmApplication)?.exitReasonsRecorded,
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(CrashReportsState())
    val state: StateFlow<CrashReportsState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** Re-reads the reports; call when the app comes to the foreground (a freeze is only recorded on the next start). */
    fun refresh() {
        viewModelScope.launch {
            exitReasonsRecorded?.await()
            val (count, unseen) = withContext(Dispatchers.IO) { crashLog.reports().size to crashLog.unseenCount() }
            _state.value = CrashReportsState(count, showDialog = unseen > 0)
        }
    }

    /** Closes the dialog; the reports so far won't trigger it again. */
    fun dismissDialog() {
        _state.value = _state.value.copy(showDialog = false)
        viewModelScope.launch { withContext(Dispatchers.IO) { crashLog.markAllSeen() } }
    }

    /** The text to share: all reports, newest first. */
    suspend fun shareText(): String = withContext(Dispatchers.IO) { crashLog.shareText() }

    fun deleteReports() {
        _state.value = CrashReportsState()
        viewModelScope.launch { withContext(Dispatchers.IO) { crashLog.clear() } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { CrashReportsViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }
    }
}
