package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.app.player.VideoSurface
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline

/** The player for the project's VODs played back to back, with one time bar for all of them. */
@Composable
fun EditorScreen(
    projectName: String,
    timeline: Timeline,
    state: PlaybackState,
    frame: ImageBitmap?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onJump: (deltaMillis: Long) -> Unit,
    onPreviousFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onBack: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    // Buttons never take focus, so the keys always reach the editor.
    val noFocus = Modifier.focusProperties { canFocus = false }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).testTag("editor")
            .focusRequester(requester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> onTogglePlay()
                    Key.DirectionLeft -> onJump(if (event.isShiftPressed) -30_000 else -5_000)
                    Key.DirectionRight -> onJump(if (event.isShiftPressed) 30_000 else 5_000)
                    Key.Comma -> onPreviousFrame()
                    Key.Period -> onNextFrame()
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedButton(onClick = onBack, modifier = noFocus) { Text(PlayerMessages.BACK) }
            Text(projectName, style = MaterialTheme.typography.titleMedium)
        }
        VideoSurface(frame, Modifier.fillMaxWidth().weight(1f))
        TimeBar(timeline, state.positionMillis, onSeek, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val timeStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
            Text(PlayerMessages.overall(state.positionMillis, timeline.totalMillis), style = timeStyle, modifier = Modifier.testTag("overall-time"))
            Text(PlayerMessages.vodTime(timeline.pointAt(state.positionMillis)), style = timeStyle, modifier = Modifier.testTag("vod-time"))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { onJump(-30_000) }, modifier = noFocus) { Text(PlayerMessages.BACK_30) }
            OutlinedButton(onClick = { onJump(-5_000) }, modifier = noFocus) { Text(PlayerMessages.BACK_5) }
            OutlinedButton(onClick = onPreviousFrame, modifier = noFocus) { Text(PlayerMessages.PREVIOUS_FRAME) }
            Button(onClick = onTogglePlay, modifier = noFocus) { Text(if (state.playing) PlayerMessages.PAUSE else PlayerMessages.PLAY) }
            OutlinedButton(onClick = onNextFrame, modifier = noFocus) { Text(PlayerMessages.NEXT_FRAME) }
            OutlinedButton(onClick = { onJump(5_000) }, modifier = noFocus) { Text(PlayerMessages.FORWARD_5) }
            OutlinedButton(onClick = { onJump(30_000) }, modifier = noFocus) { Text(PlayerMessages.FORWARD_30) }
        }
        Text(PlayerMessages.KEYS, style = MaterialTheme.typography.bodySmall)
    }
}
