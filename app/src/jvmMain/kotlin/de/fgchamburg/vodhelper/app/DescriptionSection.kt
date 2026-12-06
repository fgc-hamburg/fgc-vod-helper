package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.description.Description
import de.fgchamburg.vodhelper.core.description.DescriptionMessages

/** The YouTube description: the header the user types, why YouTube wouldn't show chapters, and the whole text to copy. */
@Composable
fun DescriptionSection(header: String, description: Description, onHeaderChange: (String) -> Unit, onCopy: () -> Unit) {
    // "Copied" until the text changes.
    var copied by remember(description.text) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(DescriptionMessages.SECTION, style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = header,
            onValueChange = onHeaderChange,
            label = { Text(DescriptionMessages.HEADER_LABEL) },
            placeholder = { Text(DescriptionMessages.HEADER_HINT) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth().testTag("description-header"),
        )
        Text(DescriptionMessages.CHAPTERS_HINT, style = MaterialTheme.typography.bodyMedium)
        description.warnings.forEachIndexed { i, warning ->
            Text(
                warning,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("description-warning-$i"),
            )
        }
        Text(DescriptionMessages.PREVIEW_LABEL, style = MaterialTheme.typography.titleSmall)
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
            SelectionContainer {
                Text(
                    description.text.removeSuffix("\n"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(12.dp).testTag("description-preview"),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    onCopy()
                    copied = true
                },
                modifier = Modifier.testTag("description-copy"),
            ) { Text(DescriptionMessages.COPY) }
            if (copied) Text(DescriptionMessages.COPIED, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
