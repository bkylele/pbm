package com.pbm.player.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Saves and restores a [Backup]. A cloud drive can take a while for it, and the screen may be made
 * anew meanwhile (the phone is turned): the [result] waits here for whichever screen is there.
 */
class BackupViewModel(application: Application) : AndroidViewModel(application) {
    private val _result = MutableStateFlow<Backup.Result?>(null)

    /** How the last one went, until it was [handled]. */
    internal val result: StateFlow<Backup.Result?> = _result.asStateFlow()

    fun save(file: Uri) {
        viewModelScope.launch { _result.value = Backup.save(getApplication(), file) }
    }

    fun restore(file: Uri) {
        viewModelScope.launch { _result.value = Backup.restore(getApplication(), file) }
    }

    internal fun handled(result: Backup.Result) {
        _result.compareAndSet(result, null)
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { BackupViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!) }
        }
    }
}
