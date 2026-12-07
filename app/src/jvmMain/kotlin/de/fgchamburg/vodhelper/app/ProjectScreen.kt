package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.download.DownloadAction
import de.fgchamburg.vodhelper.core.download.DownloadMessages
import de.fgchamburg.vodhelper.core.download.DownloadStatusView
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectMessages
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.vods.VodMessages
import de.fgchamburg.vodhelper.core.vods.VodRow

/** The open project. There is no save button: every change is saved straight away. [vods] are in broadcast order. */
@Composable
fun ProjectScreen(
    project: Project,
    folder: String,
    saveState: SaveState,
    onRename: (String) -> Unit,
    onClose: () -> Unit,
    nameError: String? = null,
    vods: List<VodRow> = emptyList(),
    thumbnails: ThumbnailLoader = ThumbnailLoader.None,
    onPickVods: () -> Unit = {},
    downloads: Map<String, DownloadStatusView> = emptyMap(),
    onDownloadAction: (vodId: String, DownloadAction) -> Unit = { _, _ -> },
    // Null hides "Download all".
    onDownloadAll: (() -> Unit)? = null,
    // E.g. a missing video tool; shown in the error colour.
    downloadNotice: String? = null,
    showCloseHint: Boolean = false,
    diskWarning: String? = null,
    onDiskWarningAnswer: (downloadAnyway: Boolean) -> Unit = {},
    // True once every picked VOD is downloaded.
    editorReady: Boolean = false,
    onOpenEditor: () -> Unit = {},
    // Why the editor didn't open (e.g. the video player is missing); shown in the error colour.
    editorNotice: String? = null,
    eventSection: @Composable () -> Unit = {},
    descriptionSection: @Composable () -> Unit = {},
    exportSection: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.align(Alignment.Start)) {
            OutlinedButton(onClick = onClose) { Text(ProjectMessages.CLOSE_PROJECT) }
        }
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                value = project.name,
                onValueChange = onRename,
                label = { Text(ProjectMessages.NAME_LABEL) },
                singleLine = true,
                isError = nameError != null,
                modifier = Modifier.fillMaxWidth().testTag("project-name"),
            )
            nameError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Text(folder, style = MaterialTheme.typography.bodyMedium)
            Text(ProjectMessages.saveStatus(saveState), style = MaterialTheme.typography.bodyMedium)
            VodsSection(vods, thumbnails, onPickVods, downloads, onDownloadAction, onDownloadAll, downloadNotice, showCloseHint)
            if (vods.isNotEmpty()) EditorEntry(editorReady, onOpenEditor, editorNotice)
            eventSection()
            descriptionSection()
            exportSection()
        }
    }
    diskWarning?.let {
        DiskSpaceWarning(it, onDownloadAnyway = { onDiskWarningAnswer(true) }, onCancel = { onDiskWarningAnswer(false) })
    }
}

@Composable
private fun VodsSection(
    vods: List<VodRow>,
    thumbnails: ThumbnailLoader,
    onPickVods: () -> Unit,
    downloads: Map<String, DownloadStatusView>,
    onDownloadAction: (String, DownloadAction) -> Unit,
    onDownloadAll: (() -> Unit)?,
    downloadNotice: String?,
    showCloseHint: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(VodMessages.SECTION, style = MaterialTheme.typography.titleMedium)
        if (vods.isEmpty()) {
            Text(VodMessages.NONE_PICKED, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onPickVods) { Text(VodMessages.PICK) }
        } else {
            vods.forEachIndexed { index, row ->
                Column(Modifier.fillMaxWidth().testTag("picked-${row.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VodRowView(row, thumbnails, Modifier.fillMaxWidth()) {
                        Box(Modifier.width(NUMBER_WIDTH)) { Text("${index + 1}.", style = MaterialTheme.typography.titleSmall) }
                    }
                    downloads[row.id]?.let { status ->
                        DownloadStatusRow(
                            status,
                            onAction = { onDownloadAction(row.id, it) },
                            // Lines up with the title: number, gap, thumbnail, gap.
                            modifier = Modifier.padding(start = NUMBER_WIDTH + 12.dp + 160.dp + 12.dp).fillMaxWidth().testTag("download-${row.id}"),
                        )
                    }
                }
            }
            onDownloadAll?.let { Button(onClick = it) { Text(DownloadMessages.DOWNLOAD_ALL) } }
            downloadNotice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            if (showCloseHint) Text(DownloadMessages.CLOSE_HINT, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onPickVods) { Text(VodMessages.CHANGE) }
        }
    }
}

@Composable
private fun EditorEntry(ready: Boolean, onOpenEditor: () -> Unit, notice: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onOpenEditor, enabled = ready, modifier = Modifier.testTag("open-editor")) { Text(PlayerMessages.OPEN_EDITOR) }
        if (!ready) Text(PlayerMessages.NOT_ALL_DOWNLOADED, style = MaterialTheme.typography.bodyMedium)
        notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}

private val NUMBER_WIDTH = 24.dp
