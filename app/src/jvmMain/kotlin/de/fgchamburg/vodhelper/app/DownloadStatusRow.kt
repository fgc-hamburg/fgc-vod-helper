package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.download.DownloadAction
import de.fgchamburg.vodhelper.core.download.DownloadMessages
import de.fgchamburg.vodhelper.core.download.DownloadStatusView

/** A VOD's download: what it is doing, a progress bar while it runs, and its buttons. */
@Composable
fun DownloadStatusRow(status: DownloadStatusView, onAction: (DownloadAction) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            status.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (status.problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        status.progress?.let { progress ->
            if (progress.isNaN()) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (status.actions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                status.actions.forEach { action ->
                    when (action) {
                        DownloadAction.DOWNLOAD, DownloadAction.RESUME, DownloadAction.TRY_AGAIN ->
                            Button(onClick = { onAction(action) }) { Text(label(action)) }
                        DownloadAction.PAUSE, DownloadAction.CANCEL ->
                            OutlinedButton(onClick = { onAction(action) }) { Text(label(action)) }
                    }
                }
            }
        }
    }
}

private fun label(action: DownloadAction) = when (action) {
    DownloadAction.DOWNLOAD -> DownloadMessages.DOWNLOAD
    DownloadAction.PAUSE -> DownloadMessages.PAUSE
    DownloadAction.RESUME -> DownloadMessages.RESUME
    DownloadAction.TRY_AGAIN -> DownloadMessages.TRY_AGAIN
    DownloadAction.CANCEL -> DownloadMessages.CANCEL
}

/** Asked before downloading when the disk looks too small; the size is an estimate, so the user can go ahead. */
@Composable
fun DiskSpaceWarning(message: String, onDownloadAnyway: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(DownloadMessages.DISK_TITLE) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDownloadAnyway) { Text(DownloadMessages.DISK_ANYWAY) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(DownloadMessages.DISK_CANCEL) } },
    )
}
