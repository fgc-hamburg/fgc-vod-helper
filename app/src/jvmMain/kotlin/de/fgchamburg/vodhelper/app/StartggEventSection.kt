package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.startgg.StartggEventLink
import de.fgchamburg.vodhelper.core.startgg.StartggMessages

/** The project's start.gg event: the link, Load matches / Refresh, and the loaded matches. Loading lives in AppRoot. */
@Composable
fun StartggEventSection(
    event: StartggEvent?,
    link: String,
    onLinkChange: (String) -> Unit,
    loading: Boolean,
    error: String?,
    onLoad: () -> Unit,
) {
    val linkedEvent = event != null && StartggEventLink.slug(link)?.let(StartggEventLink::url) == event.url
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(StartggMessages.EVENT_SECTION, style = MaterialTheme.typography.titleMedium)
        if (event == null) Text(StartggMessages.EVENT_INTRO, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = link,
                onValueChange = onLinkChange,
                label = { Text(StartggMessages.EVENT_LINK_LABEL) },
                placeholder = { Text(StartggMessages.EVENT_LINK_EXAMPLE) },
                singleLine = true,
                isError = error != null,
                modifier = Modifier.weight(1f).testTag("startgg-event-link"),
            )
            Button(
                onClick = onLoad,
                enabled = link.isNotBlank() && !loading,
                modifier = Modifier.testTag("startgg-load"),
            ) { Text(if (linkedEvent) StartggMessages.REFRESH else StartggMessages.LOAD_MATCHES) }
        }
        if (loading) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(StartggMessages.LOADING_MATCHES, style = MaterialTheme.typography.bodySmall)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (event != null) {
            Text(event.name, style = MaterialTheme.typography.titleSmall)
            Text(
                StartggMessages.matchCount(event.sets.size, event.sets.firstOrNull()?.details?.game ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(StartggMessages.REFRESH_HINT, style = MaterialTheme.typography.bodySmall)
            if (event.sets.isEmpty()) Text(StartggMessages.NO_MATCHES, style = MaterialTheme.typography.bodyMedium)
            for (set in event.sets) {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("startgg-set-${set.id}"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(StartggMessages.matchTitle(set.details), style = MaterialTheme.typography.bodyMedium)
                    StartggMessages.missingCharacters(set.details)?.let { missing ->
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                missing,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    .testTag("missing-characters-${set.id}"),
                            )
                        }
                    }
                }
            }
        }
    }
}
