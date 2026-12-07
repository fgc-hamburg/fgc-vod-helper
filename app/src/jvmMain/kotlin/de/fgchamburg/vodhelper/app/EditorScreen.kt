package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.app.player.VideoSurface
import de.fgchamburg.vodhelper.core.details.DetailsMessages
import de.fgchamburg.vodhelper.core.details.MatchDetailsEdits
import de.fgchamburg.vodhelper.core.details.MatchName
import de.fgchamburg.vodhelper.core.marking.Edge
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.core.marking.MatchBlock
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.project.Match

/**
 * The player for the project's VODs played back to back, with one time bar for all of them, and the marked
 * matches: as blocks on the time bar and as a list beside the player.
 */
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
    blocks: List<MatchBlock> = emptyList(),
    pendingStart: Long? = null,
    markMessage: String? = null,
    canUndo: Boolean = false,
    onMarkStart: () -> Unit = {},
    onMarkEnd: () -> Unit = {},
    onUndo: () -> Unit = {},
    onDelete: (index: Int) -> Unit = {},
    edgeNear: (globalMillis: Long, toleranceMillis: Long) -> Pair<Int, Edge>? = { _, _ -> null },
    onEdgeDrag: (index: Int, edge: Edge, globalMillis: Long) -> Unit = { _, _, _ -> },
    onEdgeDragEnd: () -> Unit = {},
    matches: List<Match> = emptyList(),
    onDetails: (index: Int) -> Unit = {},
    detailsPanel: (@Composable (Modifier) -> Unit)? = null,
) {
    val requester = remember { FocusRequester() }
    // Also when the details close: their text fields took the focus, and the keys only reach a focused editor.
    val detailsOpen = detailsPanel != null
    LaunchedEffect(detailsOpen) { if (!detailsOpen) requester.requestFocus() }
    // Buttons never take focus, so the keys always reach the editor.
    val noFocus = Modifier.focusProperties { canFocus = false }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).testTag("editor")
            .focusRequester(requester)
            .focusable()
            .onPreviewKeyEvent { event ->
                // Keys go to the details fields while they're open.
                if (detailsPanel != null || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val command = event.isCtrlPressed || event.isMetaPressed
                when {
                    event.key == Key.Spacebar -> onTogglePlay()
                    event.key == Key.DirectionLeft -> onJump(if (event.isShiftPressed) -30_000 else -5_000)
                    event.key == Key.DirectionRight -> onJump(if (event.isShiftPressed) 30_000 else 5_000)
                    event.key == Key.Comma -> onPreviousFrame()
                    event.key == Key.Period -> onNextFrame()
                    event.key == Key.I && !command -> onMarkStart()
                    event.key == Key.O && !command -> onMarkEnd()
                    event.key == Key.Z && command && !event.isShiftPressed -> onUndo()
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
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            VideoSurface(frame, Modifier.weight(1f).fillMaxHeight())
            if (detailsPanel != null) {
                detailsPanel(Modifier.width(DETAILS_WIDTH).fillMaxHeight())
            } else {
                MatchPanel(
                    blocks, matches, state.positionMillis, pendingStart, markMessage, canUndo,
                    onMarkStart, onMarkEnd, onUndo, onDelete, onDetails, onSeek, noFocus,
                    Modifier.width(PANEL_WIDTH).fillMaxHeight(),
                )
            }
        }
        TimeBar(
            timeline, state.positionMillis, onSeek, Modifier.fillMaxWidth(),
            blocks = blocks, pendingStart = pendingStart, edgeNear = edgeNear, onEdgeDrag = onEdgeDrag, onEdgeDragEnd = onEdgeDragEnd,
        )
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

private val PANEL_WIDTH = 320.dp
private val DETAILS_WIDTH = 640.dp

/**
 * The mark buttons, what the last mark said, and the list of matches with their names and what details they miss.
 * A row holding the playhead is highlighted.
 */
@Composable
private fun MatchPanel(
    blocks: List<MatchBlock>,
    matches: List<Match>,
    positionMillis: Long,
    pendingStart: Long?,
    message: String?,
    canUndo: Boolean,
    onMarkStart: () -> Unit,
    onMarkEnd: () -> Unit,
    onUndo: () -> Unit,
    onDelete: (Int) -> Unit,
    onDetails: (Int) -> Unit,
    onSeek: (Long) -> Unit,
    noFocus: Modifier,
    modifier: Modifier,
) {
    Column(modifier.testTag("match-panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(MarkMessages.MATCHES, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onUndo, enabled = canUndo, modifier = noFocus) { Text(MarkMessages.UNDO) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onMarkStart, modifier = noFocus.weight(1f)) { Text(MarkMessages.MATCH_START) }
            Button(onClick = onMarkEnd, modifier = noFocus.weight(1f)) { Text(MarkMessages.MATCH_END) }
        }
        Text(MarkMessages.KEYS, style = MaterialTheme.typography.bodySmall)
        pendingStart?.let {
            Text(MarkMessages.pendingStart(it), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("pending-start"))
        }
        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("mark-message"))
        }
        if (blocks.isEmpty()) {
            Text(MarkMessages.EMPTY_LIST, style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(blocks, key = { it.index }) { block ->
                val current = positionMillis >= block.startMillis && positionMillis < block.endMillis
                Surface(
                    color = if (current) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = noFocus.fillMaxWidth().testTag("match-${block.number}").clickable { onSeek(block.startMillis) },
                ) {
                    // The buttons get their own line, so the times keep the whole width of the narrow panel.
                    Column(Modifier.padding(start = 12.dp, top = 6.dp, end = 4.dp)) {
                        val details = matches.getOrNull(block.index)?.details
                        Column(Modifier.padding(end = 8.dp)) {
                            val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                            details?.let(MatchName::of)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("match-name-${block.number}"))
                            }
                            Text(MarkMessages.title(block), style = MaterialTheme.typography.labelLarge)
                            Text(MarkMessages.span(block), style = mono)
                            Text(MarkMessages.length(block), style = mono)
                            details?.let { DetailsMessages.missing(MatchDetailsEdits.missing(it)) }?.let {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.extraSmall,
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).testTag("missing-details-${block.number}"),
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onDetails(block.index) }, modifier = noFocus.testTag("details-${block.number}")) {
                                Text(DetailsMessages.DETAILS)
                            }
                            TextButton(onClick = { onDelete(block.index) }, modifier = noFocus) { Text(MarkMessages.DELETE) }
                        }
                    }
                }
            }
        }
    }
}
