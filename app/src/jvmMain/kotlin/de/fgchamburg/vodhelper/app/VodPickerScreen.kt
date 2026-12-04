package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.vods.VodMarks
import de.fgchamburg.vodhelper.core.vods.VodMessages
import de.fgchamburg.vodhelper.core.vods.VodRow

/** What the picker shows: the channel's past broadcasts, still loading, or why they couldn't be loaded. */
sealed interface VodPickerContent {
    data object Loading : VodPickerContent
    data class Failed(val message: String) : VodPickerContent
    data class Ready(val rows: List<VodRow>) : VodPickerContent
}

/** Ticking the VODs of one event. [removals] non-null shows the "has match marks" warning. */
@Composable
fun VodPickerScreen(
    content: VodPickerContent,
    picked: Set<String>,
    thumbnails: ThumbnailLoader,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    removals: List<VodMarks>? = null,
    onConfirmRemoval: () -> Unit = {},
    onKeep: () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(onClick = onCancel) { Text(VodMessages.CANCEL) }
            Button(onClick = onSave, enabled = content is VodPickerContent.Ready) { Text(VodMessages.save(picked.size)) }
        }
        Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(VodMessages.PICKER_TITLE, style = MaterialTheme.typography.headlineSmall)
            Text(VodMessages.PICKER_HINT, style = MaterialTheme.typography.bodyMedium)
        }
        Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().weight(1f)) {
            when (content) {
                VodPickerContent.Loading -> Text(VodMessages.LOADING, style = MaterialTheme.typography.bodyLarge)
                is VodPickerContent.Failed -> Problem(content.message, onRetry)
                is VodPickerContent.Ready ->
                    if (content.rows.isEmpty()) {
                        Problem(VodMessages.EMPTY, onRetry)
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(content.rows, key = { it.id }) { row ->
                                val ticked = row.id in picked
                                VodRowView(
                                    row,
                                    thumbnails,
                                    modifier = Modifier.fillMaxWidth()
                                        .toggleable(ticked, role = Role.Checkbox) { onToggle(row.id) }
                                        .padding(4.dp)
                                        .testTag("vod-${row.id}"),
                                ) { Checkbox(checked = ticked, onCheckedChange = null) }
                            }
                        }
                    }
            }
        }
    }
    removals?.let { RemovalWarning(it, onConfirmRemoval, onKeep) }
}

@Composable
private fun Problem(message: String, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = onRetry) { Text(VodMessages.TRY_AGAIN) }
    }
}

@Composable
private fun RemovalWarning(removals: List<VodMarks>, onConfirm: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(VodMessages.REMOVE_TITLE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                removals.forEach { Text(VodMessages.removeLine(it)) }
                Text(VodMessages.REMOVE_EXPLAIN)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(VodMessages.REMOVE_CONFIRM) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(VodMessages.REMOVE_KEEP) } },
    )
}
