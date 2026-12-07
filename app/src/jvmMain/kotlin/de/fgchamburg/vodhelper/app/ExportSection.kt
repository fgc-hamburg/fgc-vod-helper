package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportProgress
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.youtube.UploadMessages
import de.fgchamburg.vodhelper.core.youtube.UploadProgress

/**
 * Where an export (and its upload) is. [Finished.video] is set when a video was saved; [Finished.error] shows the message
 * in the error colour; [Finished.studioUrl] is the uploaded video in YouTube Studio; [Finished.resumable]: an upload stopped
 * and can be resumed or discarded.
 */
sealed interface ExportState {
    data object Idle : ExportState

    data class Running(val progress: ExportProgress) : ExportState

    /** [progress] is null until YouTube first answers. */
    data class Uploading(val progress: UploadProgress?) : ExportState

    data class Finished(
        val message: String,
        val note: String? = null,
        val video: String? = null,
        val error: Boolean = false,
        val studioUrl: String? = null,
        val resumable: Boolean = false,
    ) : ExportState
}

/**
 * The export title, "Save locally" and, while it runs, its progress and Cancel. [blocked] says why export
 * can't start yet and disables the button. [placeholder] is the title used while none is typed.
 * With [onUpload], also the YouTube visibility choice, "Upload to YouTube" (off with [uploadBlocked] as the reason)
 * and the upload's progress, Pause, Resume, Discard and Studio link.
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
    visibility: Visibility = Visibility.PRIVATE,
    onVisibilityChange: (Visibility) -> Unit = {},
    onUpload: (() -> Unit)? = null,
    uploadBlocked: String? = null,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onDiscard: () -> Unit = {},
    onOpenStudio: (String) -> Unit = {},
) {
    val running = state is ExportState.Running || state is ExportState.Uploading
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
        if (onUpload != null) {
            Text(UploadMessages.VISIBILITY_LABEL, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                for (choice in Visibility.entries) {
                    Row(
                        modifier = Modifier
                            .selectable(choice == visibility, enabled = !running, role = Role.RadioButton) { onVisibilityChange(choice) }
                            .testTag("visibility-${choice.name.lowercase()}"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == visibility, onClick = null, enabled = !running)
                        Text(UploadMessages.visibility(choice), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(UploadMessages.PRIVATE_NOTE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("upload-note"))
        }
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
            is ExportState.Uploading -> {
                LinearProgressIndicator(
                    progress = { state.progress?.fraction?.toFloat() ?: 0f },
                    modifier = Modifier.fillMaxWidth().testTag("upload-progress"),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        state.progress?.let(UploadMessages::uploading) ?: UploadMessages.STARTING,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("upload-step"),
                    )
                    OutlinedButton(onClick = onPause, modifier = Modifier.testTag("upload-pause")) { Text(UploadMessages.PAUSE) }
                }
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onSaveLocally, enabled = blocked == null, modifier = Modifier.testTag("export-save")) {
                        Text(ExportMessages.SAVE_LOCALLY)
                    }
                    if (onUpload != null) {
                        Button(onClick = onUpload, enabled = blocked == null && uploadBlocked == null, modifier = Modifier.testTag("export-upload")) {
                            Text(UploadMessages.UPLOAD)
                        }
                    }
                }
                if (blocked != null) {
                    Text(blocked, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("export-blocked"))
                } else if (onUpload != null && uploadBlocked != null) {
                    Text(uploadBlocked, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("upload-blocked"))
                }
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
            if (state.resumable) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onResume, modifier = Modifier.testTag("upload-resume")) { Text(UploadMessages.RESUME) }
                    OutlinedButton(onClick = onDiscard, modifier = Modifier.testTag("upload-discard")) { Text(UploadMessages.DISCARD) }
                }
            }
            state.studioUrl?.let { url ->
                Button(onClick = { onOpenStudio(url) }, modifier = Modifier.testTag("upload-studio")) { Text(UploadMessages.OPEN_STUDIO) }
            }
            state.video?.let { video ->
                OutlinedButton(onClick = { onShowInFolder(video) }, modifier = Modifier.testTag("export-show")) { Text(ExportMessages.SHOW_IN_FOLDER) }
            }
        }
    }
}
