package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountMessages
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.startgg.StartggConnectState
import de.fgchamburg.vodhelper.core.startgg.StartggMessages

/** Renders the start.gg connect step; checking and saving the token live in core. */
@Composable
fun StartggConnectDialog(
    state: StartggConnectState,
    token: String,
    onTokenChange: (String) -> Unit,
    onOpenTokenPage: (String) -> Unit,
    onConnect: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(AccountMessages.connectTitle(AccountKind.STARTGG)) },
        text = {
            Column(modifier = Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state is StartggConnectState.Connected) {
                    Text(StartggMessages.connected(state.accountName))
                } else {
                    Text(StartggMessages.INTRO)
                    Text(StartggMessages.STEPS)
                    OutlinedButton(onClick = { onOpenTokenPage(StartggApi.TOKEN_PAGE_URL) }) {
                        Text(StartggMessages.OPEN_TOKEN_PAGE)
                    }
                    // Hidden while typing: the screen may be streamed.
                    OutlinedTextField(
                        value = token,
                        onValueChange = onTokenChange,
                        label = { Text(StartggMessages.TOKEN_LABEL) },
                        singleLine = true,
                        enabled = state !is StartggConnectState.Checking,
                        visualTransformation = PasswordVisualTransformation(),
                        isError = state is StartggConnectState.Entering && state.error != null,
                        modifier = Modifier.fillMaxWidth().testTag("startgg-token"),
                    )
                    when (state) {
                        StartggConnectState.Checking ->
                            Text(StartggMessages.CHECKING, style = MaterialTheme.typography.bodySmall)
                        is StartggConnectState.Entering -> state.error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        is StartggConnectState.Connected -> Unit
                    }
                }
            }
        },
        confirmButton = {
            if (state is StartggConnectState.Connected) {
                TextButton(onClick = onClose) { Text(StartggMessages.DONE) }
            } else {
                TextButton(
                    onClick = onConnect,
                    enabled = state is StartggConnectState.Entering && token.isNotBlank(),
                ) { Text(StartggMessages.CONNECT) }
            }
        },
        dismissButton = {
            if (state !is StartggConnectState.Connected) TextButton(onClick = onClose) { Text(StartggMessages.CANCEL) }
        },
    )
}
