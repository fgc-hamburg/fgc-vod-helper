package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountMessages
import de.fgchamburg.vodhelper.core.youtube.YoutubeMessages
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignInState

/** Renders the current YouTube sign-in state; all logic lives in core. */
@Composable
fun YoutubeConnectDialog(
    state: YoutubeSignInState,
    onOpenBrowser: (String) -> Unit,
    onTryAgain: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(AccountMessages.connectTitle(AccountKind.YOUTUBE)) },
        text = {
            Column(modifier = Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    YoutubeSignInState.Starting -> Text(YoutubeMessages.STARTING)
                    is YoutubeSignInState.WaitingForBrowser -> {
                        Text(YoutubeMessages.INSTRUCTIONS)
                        OutlinedButton(onClick = { onOpenBrowser(state.consentUrl) }) {
                            Text(YoutubeMessages.OPEN_BROWSER)
                        }
                        Text(YoutubeMessages.WAITING, style = MaterialTheme.typography.bodySmall)
                    }
                    is YoutubeSignInState.Connected -> Text(YoutubeMessages.connected(state.accountName))
                    is YoutubeSignInState.Failed -> Text(state.message)
                }
            }
        },
        confirmButton = {
            when (state) {
                is YoutubeSignInState.Connected -> TextButton(onClick = onClose) { Text(YoutubeMessages.DONE) }
                is YoutubeSignInState.Failed -> TextButton(onClick = onTryAgain) { Text(YoutubeMessages.TRY_AGAIN) }
                else -> TextButton(onClick = onClose) { Text(YoutubeMessages.CANCEL) }
            }
        },
        dismissButton = {
            if (state is YoutubeSignInState.Failed) TextButton(onClick = onClose) { Text(YoutubeMessages.CANCEL) }
        },
    )
}
