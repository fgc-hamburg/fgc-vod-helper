package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.vods.VodExpiry
import de.fgchamburg.vodhelper.core.vods.VodMessages

/** Settings: how long Twitch keeps the channel's past broadcasts, for the "days left" estimate. */
@Composable
fun RetentionSection(days: Int, onChange: (Int) -> Unit) {
    Column(modifier = Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(VodMessages.RETENTION_HEADING, style = MaterialTheme.typography.titleMedium)
        Text(VodMessages.RETENTION_HINT, style = MaterialTheme.typography.bodySmall)
        for (choice in VodExpiry.RETENTION_CHOICES) {
            Row(
                modifier = Modifier.fillMaxWidth().selectable(choice == days, role = Role.RadioButton) { onChange(choice) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = choice == days, onClick = null)
                Text(VodMessages.retentionChoice(choice), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
