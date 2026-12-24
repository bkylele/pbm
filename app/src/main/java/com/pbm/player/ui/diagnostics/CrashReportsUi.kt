package com.pbm.player.ui.diagnostics

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pbm.player.R
import kotlinx.coroutines.launch

/** Opens the system share sheet with [text], the crash reports. Large text goes through Binder, so a failure to open the sheet is reported, not thrown. */
private fun shareReports(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.diagnostics_share_subject))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.diagnostics_share_chooser))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(chooser)
    } catch (e: RuntimeException) {
        // E.g. TransactionTooLargeException (wrapped), or no activity to handle it.
        Toast.makeText(context, R.string.diagnostics_share_failed, Toast.LENGTH_LONG).show()
    }
}

/** Re-reads the reports whenever the app comes to the foreground. */
@Composable
fun RefreshCrashReportsOnStart(viewModel: CrashReportsViewModel) {
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.refresh() }
}

/** Tells the user once per new report that the app crashed or froze, and offers to share it. */
@Composable
fun CrashReportDialog(viewModel: CrashReportsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.showDialog) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = viewModel::dismissDialog,
        title = { Text(stringResource(R.string.diagnostics_dialog_title)) },
        text = { Text(stringResource(R.string.diagnostics_dialog_body)) },
        confirmButton = {
            TextButton(onClick = {
                // Dismiss only afterwards: closing the dialog would cancel this scope first.
                scope.launch {
                    shareReports(context, viewModel.shareText())
                    viewModel.dismissDialog()
                }
            }) { Text(stringResource(R.string.diagnostics_dialog_share)) }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissDialog) { Text(stringResource(R.string.diagnostics_dialog_dismiss)) }
        },
    )
}

/**
 * Shown instead of the app when it keeps crashing right after opening: there, [CrashReportDialog]
 * would be gone before it could be used. Stays up after sharing; [onOpen] tries the app again.
 */
@Composable
fun LaunchCrashDialog(onOpen: () -> Unit) {
    val viewModel: CrashReportsViewModel = viewModel(factory = CrashReportsViewModel.Factory)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = {}, // Only the buttons: a stray tap would start the next crash.
        title = { Text(stringResource(R.string.diagnostics_launch_title)) },
        text = { Text(stringResource(R.string.diagnostics_launch_body)) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    shareReports(context, viewModel.shareText())
                    viewModel.dismissDialog() // Not offered again inside the app.
                }
            }) { Text(stringResource(R.string.diagnostics_dialog_share)) }
        },
        dismissButton = {
            TextButton(onClick = onOpen) { Text(stringResource(R.string.diagnostics_launch_open)) }
        },
    )
}

/** Top bar overflow menu (share / delete reports). Shows nothing while there are no reports. */
@Composable
fun CrashReportsMenu(viewModel: CrashReportsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.reportCount == 0) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Rounded.MoreVert, stringResource(R.string.diagnostics_more_options))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.diagnostics_share_reports)) },
            onClick = {
                expanded = false
                scope.launch { shareReports(context, viewModel.shareText()) }
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.diagnostics_delete_reports)) },
            onClick = {
                expanded = false
                viewModel.deleteReports()
            },
        )
    }
}
