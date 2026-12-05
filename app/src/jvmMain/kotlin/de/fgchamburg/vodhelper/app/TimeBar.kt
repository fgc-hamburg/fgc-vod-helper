package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.marking.Edge
import de.fgchamburg.vodhelper.core.marking.MatchBlock
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline
import java.awt.Cursor
import kotlin.math.abs

/** How close (on screen) a press has to be to a match's edge to grab it. */
private val EDGE_REACH = 8.dp
private val RESIZE = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))

/**
 * One bar for all VODs back to back: each VOD's segment and label, the boundaries between them, the marked
 * matches as blocks, a start set without its end yet ([pendingStart]), and the playhead.
 * Pressing and dragging seeks; pressing on a block's edge and dragging moves that edge instead
 * ([onEdgeDrag] while moving, [onEdgeDragEnd] on release). [edgeNear] finds the edge within reach of a time.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TimeBar(
    timeline: Timeline,
    positionMillis: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    blocks: List<MatchBlock> = emptyList(),
    pendingStart: Long? = null,
    edgeNear: (globalMillis: Long, toleranceMillis: Long) -> Pair<Int, Edge>? = { _, _ -> null },
    onEdgeDrag: (index: Int, edge: Edge, globalMillis: Long) -> Unit = { _, _, _ -> },
    onEdgeDragEnd: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val segment = colors.surfaceVariant
    // Neighbouring VODs alternate between these two, so each segment stands out.
    val segmentDark = lerp(colors.surfaceVariant, colors.onSurface, 0.15f)
    val played = colors.primary.copy(alpha = 0.35f)
    val boundary = colors.onSurface
    val playhead = colors.primary
    val block = colors.tertiary
    val pending = colors.secondary
    val total = timeline.totalMillis.toFloat()
    // The gesture handlers live as long as the timeline; they always call the newest callbacks.
    val seek by rememberUpdatedState(onSeek)
    val findEdge by rememberUpdatedState(edgeNear)
    val drag by rememberUpdatedState(onEdgeDrag)
    val dragEnd by rememberUpdatedState(onEdgeDragEnd)
    var overEdge by remember { mutableStateOf(false) }

    fun globalAt(x: Float, width: Int): Long =
        timeline.clamp((x / width * timeline.totalMillis).toLong())

    // EDGE_REACH in milliseconds on a bar [width] pixels wide.
    fun Density.reach(width: Int): Long = (EDGE_REACH.toPx() / width * timeline.totalMillis).toLong()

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
            Modifier.fillMaxWidth().height(32.dp).testTag("time-bar")
                .onPointerEvent(PointerEventType.Move) { event ->
                    val x = event.changes.first().position.x
                    overEdge = findEdge(globalAt(x, size.width), reach(size.width)) != null
                }
                .onPointerEvent(PointerEventType.Exit) { overEdge = false }
                .pointerHoverIcon(if (overEdge) RESIZE else PointerIcon.Default)
                .pointerInput(timeline) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val width = size.width
                        val edge = findEdge(globalAt(down.position.x, width), reach(width))
                        // Outside an edge, the playhead follows the press right away.
                        if (edge == null) seek(globalAt(down.position.x, width))
                        var dragging = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (!change.positionChanged()) continue
                            change.consume()
                            val global = globalAt(change.position.x, width)
                            when {
                                edge == null -> seek(global)
                                dragging -> drag(edge.first, edge.second, global)
                                // An edge only moves once the pointer really moved, so a click on it doesn't nudge it.
                                abs(change.position.x - down.position.x) > viewConfiguration.touchSlop -> {
                                    // The matches may have changed since the press (a key); then the grab is off.
                                    if (findEdge(globalAt(down.position.x, width), reach(width)) != edge) break
                                    dragging = true
                                    drag(edge.first, edge.second, global)
                                }
                            }
                        }
                        if (edge != null) {
                            if (dragging) dragEnd() else seek(globalAt(down.position.x, width))
                        }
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
            val thin = 2.dp.toPx()
            // A solid band in the lower part, so blocks stand apart from the played part; the full-height edges
            // are exactly where the video will be cut.
            val band = size.height * 0.4f
            blocks.forEach {
                val start = xOf(it.startMillis)
                val end = xOf(it.endMillis)
                drawRect(block, Offset(start, band), Size(end - start, size.height - band))
                drawLine(block, Offset(start, 0f), Offset(start, size.height), thin)
                drawLine(block, Offset(end, 0f), Offset(end, size.height), thin)
            }
            timeline.boundaries.forEach { drawLine(boundary, Offset(xOf(it), 0f), Offset(xOf(it), size.height), line) }
            pendingStart?.let {
                val x = xOf(it)
                drawLine(pending, Offset(x, 0f), Offset(x, size.height), line)
                val flag = 12.dp.toPx()
                drawPath(Path().apply { moveTo(x, 0f); lineTo(x + flag, flag / 2); lineTo(x, flag); close() }, pending)
            }
            // Kept fully on the bar at the very start and end.
            val head = position.coerceIn(line / 2, size.width - line / 2)
            drawLine(playhead, Offset(head, 0f), Offset(head, size.height), line)
        }
    }
}
