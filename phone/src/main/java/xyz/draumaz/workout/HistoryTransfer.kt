package xyz.draumaz.workout

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class HistoryTransfer(app: Application) : AndroidViewModel(app) {
    private val history = History.get(app)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    fun run(uri: Uri?, export: Boolean) {
        if (busy || uri == null) return
        val app = getApplication<Application>()
        busy = true
        viewModelScope.launch {
            try {
                message = if (export) app.getString(R.string.export_success, history.exportTo(uri))
                else history.importFrom(uri).let { app.getString(R.string.import_success, it.added, it.skipped) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = app.getString(if (export) R.string.export_failure else R.string.import_failure)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun TransferMenu(hasHistory: Boolean, snackbar: SnackbarHostState, transfer: HistoryTransfer = viewModel()) {
    val progress = stringResource(R.string.transfer_progress)
    var menu by remember { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        transfer.run(it, export = true)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        transfer.run(it, export = false)
    }
    LaunchedEffect(transfer.message) {
        val message = transfer.message ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        transfer.message = null
    }
    Box {
        IconButton(onClick = LocalView.current.withKeyTap { menu = true }, enabled = !transfer.busy) {
            if (transfer.busy) CircularProgressIndicator(Modifier.semantics { contentDescription = progress })
            else Icon(Icons.Rounded.MoreVert, stringResource(R.string.history_transfer))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val view = LocalView.current
            DropdownMenuItem(onClick = view.withKeyTap { menu = false; exporting = true }, enabled = hasHistory,
                text = { Text(stringResource(R.string.export_history)) },
                leadingIcon = { Icon(Icons.Rounded.FileUpload, null) })
            DropdownMenuItem(onClick = view.withKeyTap { menu = false; exporting = false },
                text = { Text(stringResource(R.string.import_history)) },
                leadingIcon = { Icon(Icons.Rounded.FileDownload, null) })
        }
    }
    exporting?.let { export ->
        val failure = stringResource(if (export) R.string.export_failure else R.string.import_failure)
        val title = stringResource(if (export) R.string.export_history else R.string.import_history)
        AlertDialog(onDismissRequest = { exporting = null },
            title = { Text(title) },
            text = { Text(stringResource(if (export) R.string.export_warning else R.string.import_help)) },
            confirmButton = {
                TextButton(onClick = LocalView.current.withKeyTap {
                    exporting = null
                    try {
                        if (export) create.launch("Pacepip-" + LocalDate.now() + ".pacepip")
                        else open.launch(arrayOf("*/*"))
                    } catch (_: android.content.ActivityNotFoundException) {
                        transfer.message = failure
                    }
                }) { Text(title) }
            },
            dismissButton = {
                TextButton(onClick = LocalView.current.withKeyTap { exporting = null }) {
                    Text(stringResource(R.string.cancel))
                }
            })
    }
}
