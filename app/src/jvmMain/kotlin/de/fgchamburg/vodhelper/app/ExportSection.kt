package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportProgress

/** Where an export is. [Finished.video] is set when a video was saved; [Finished.error] shows the message in the error colour. */
sealed interface ExportState {
    data object Idle : ExportState

    data class Running(val progress: ExportProgress) : ExportState

    data class Finished(val message: String, val note: String? = null, val video: String? = null, val error: Boolean = false) : ExportState
}

/**
 * The export title, "Save locally" and, while it runs, its progress and Cancel. [blocked] says why export
 * can't start yet and disables the button. [placeholder] is the title used while none is typed.
 */
@Composable
fun ExportSection(
    title: String,
    placeholder: String,
    onTitleChange: (String) -> Unit,
    state: ExportState,
    blocked: String?,
    onSaveLocally: () -> Unit,
    onCancel: () -> Unit,
    onShowInFolder: (String) -> Unit,
) {
    val running = state is ExportState.Running
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ExportMessages.SECTION, style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(ExportMessages.TITLE_LABEL) },
            placeholder = { Text(placeholder) },
            supportingText = { Text(ExportMessages.titleHint(placeholder), modifier = Modifier.testTag("export-title-hint")) },
            singleLine = true,
            enabled = !running,
            modifier = Modifier.fillMaxWidth().testTag("export-title"),
        )
        when (state) {
            is ExportState.Running -> {
                LinearProgressIndicator(
                    progress = { state.progress.overall.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().testTag("export-progress"),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(ExportMessages.step(state.progress), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("export-step"))
                    OutlinedButton(onClick = onCancel, modifier = Modifier.testTag("export-cancel")) { Text(ExportMessages.CANCEL) }
                }
            }
            else -> {
                Button(onClick = onSaveLocally, enabled = blocked == null, modifier = Modifier.testTag("export-save")) {
                    Text(ExportMessages.SAVE_LOCALLY)
                }
                blocked?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("export-blocked")) }
            }
        }
        if (state is ExportState.Finished) {
            Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("export-message"),
            )
            state.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("export-note")) }
            state.video?.let { video ->
                OutlinedButton(onClick = { onShowInFolder(video) }, modifier = Modifier.testTag("export-show")) { Text(ExportMessages.SHOW_IN_FOLDER) }
            }
        }
    }
}
