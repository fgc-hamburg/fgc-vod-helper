package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline

/** One bar for all VODs back to back: each VOD's segment and label, the boundaries between them, and the playhead. */
@Composable
fun TimeBar(timeline: Timeline, positionMillis: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val segment = colors.surfaceVariant
    // Neighbouring VODs alternate between these two, so each segment stands out.
    val segmentDark = lerp(colors.surfaceVariant, colors.onSurface, 0.15f)
    val played = colors.primary.copy(alpha = 0.35f)
    val boundary = colors.onSurface
    val playhead = colors.primary
    val total = timeline.totalMillis.toFloat()
    // The gesture handlers live as long as the timeline; they always call the newest [onSeek].
    val seek by rememberUpdatedState(onSeek)

    fun globalAt(x: Float, width: Int): Long =
        timeline.clamp((x / width * timeline.totalMillis).toLong())

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Each label sits at its VOD's start; a label that would run off the end is pulled back in.
        Layout(
            content = {
                timeline.vods.indices.forEach { Text(PlayerMessages.vodLabel(it), style = MaterialTheme.typography.labelSmall) }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            layout(width, placeables.maxOf { it.height }) {
                placeables.forEachIndexed { i, label ->
                    val x = (timeline.starts[i] / total * width).toInt()
                    label.place(x.coerceAtMost(width - label.width).coerceAtLeast(0), 0)
                }
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(28.dp).testTag("time-bar")
                .pointerInput(timeline) { detectTapGestures { seek(globalAt(it.x, size.width)) } }
                .pointerInput(timeline) {
                    detectHorizontalDragGestures(onDragStart = { seek(globalAt(it.x, size.width)) }) { change, _ ->
                        seek(globalAt(change.position.x, size.width))
                    }
                },
        ) {
            fun xOf(global: Long) = global / total * size.width
            timeline.vods.indices.forEach { i ->
                val start = xOf(timeline.starts[i])
                val end = xOf(timeline.starts[i] + timeline.vods[i].durationMillis)
                drawRect(if (i % 2 == 0) segment else segmentDark, Offset(start, 0f), Size(end - start, size.height))
            }
            val position = xOf(timeline.clamp(positionMillis))
            drawRect(played, Offset.Zero, Size(position, size.height))
            val line = 3.dp.toPx()
            timeline.boundaries.forEach { drawLine(boundary, Offset(xOf(it), 0f), Offset(xOf(it), size.height), line) }
            // Kept fully on the bar at the very start and end.
            val head = position.coerceIn(line / 2, size.width - line / 2)
            drawLine(playhead, Offset(head, 0f), Offset(head, size.height), line)
        }
    }
}
