package de.fgchamburg.vodhelper.core.marking

import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelinePoint
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.math.abs

/** A marked match on the time bar, in global milliseconds. [index] is its place in `Project.matches`. */
data class MatchBlock(val index: Int, val vodIndex: Int, val startMillis: Long, val endMillis: Long) {
    val number: Int get() = index + 1
    val lengthMillis: Long get() = endMillis - startMillis
}

enum class Edge { START, END }

/**
 * The editor's marks. [pendingStart] is a start set without its end yet (global, already snapped).
 * [undo] holds earlier match lists, newest last; it lives in memory only. [message] says why the last action
 * was refused or where a dragged edge had to stop. [lastEdit] is the match index and field of the last typed
 * detail, so typing on in the same field stays one undo step; any other change clears it.
 */
data class MarkState(
    val matches: List<Match>,
    val pendingStart: Long? = null,
    val undo: List<List<Match>> = emptyList(),
    val message: String? = null,
    val lastEdit: Pair<Int, MatchField>? = null,
) {
    val canUndo: Boolean get() = undo.isNotEmpty()
}

/**
 * The marking rules on one timeline; [cuts] has one entry per timeline VOD. Starts snap back and ends snap forward
 * to a cut point, so a match only ever gets wider. Matches never overlap and never run across two VODs, and
 * `matches` stays in time bar order. Every change that alters the matches adds one undo step.
 */
class Marking(val timeline: Timeline, private val cuts: List<CutPoints>) {
    init {
        require(cuts.size == timeline.vods.size) { "One list of cut points per VOD" }
    }

    /** The matches on this timeline, in list order; a match whose VOD isn't on it is left out. */
    fun blocks(matches: List<Match>): List<MatchBlock> = matches.mapIndexedNotNull { i, match ->
        val v = vodIndex(match.start.vodId) ?: return@mapIndexedNotNull null
        if (match.end.vodId != match.start.vodId) return@mapIndexedNotNull null
        MatchBlock(i, v, timeline.globalOf(TimelinePoint(v, match.start.millis)), timeline.globalOf(TimelinePoint(v, match.end.millis)))
    }

    fun markStart(state: MarkState, global: Long): MarkState {
        val g = timeline.clamp(global)
        blocks(state.matches).firstOrNull { g >= it.startMillis && g < it.endMillis }?.let {
            return state.copy(message = MarkMessages.insideMatch(it.number))
        }
        val point = timeline.pointAt(g)
        // Only the very end of the time bar: nothing comes after it.
        if (point.offsetMillis >= timeline.vods[point.vodIndex].durationMillis) return state.copy(message = MarkMessages.START_AT_END)
        val start = timeline.starts[point.vodIndex] + cuts[point.vodIndex].atOrBefore(point.offsetMillis)
        return state.copy(pendingStart = start, message = null)
    }

    fun markEnd(state: MarkState, global: Long): MarkState {
        val start = state.pendingStart ?: return state.copy(message = MarkMessages.NO_START)
        val g = timeline.clamp(global)
        if (g <= start) return state.copy(message = MarkMessages.END_BEFORE_START)
        val from = timeline.pointAt(start)
        val to = endPointAt(g)
        if (to.vodIndex != from.vodIndex) return state.copy(message = MarkMessages.ACROSS_VODS)
        val v = from.vodIndex
        val endOffset = cuts[v].atOrAfter(to.offsetMillis)
        val end = timeline.starts[v] + endOffset
        blocks(state.matches).firstOrNull { it.startMillis < end && start < it.endMillis }?.let {
            return state.copy(message = MarkMessages.overlaps(it.number))
        }
        val vodId = timeline.vods[v].vodId
        val match = Match(VodPosition(vodId, from.offsetMillis), VodPosition(vodId, endOffset))
        return changed(state, state.matches + match).copy(pendingStart = null)
    }

    /**
     * Moves one edge of match [index] towards [global], snapped like a new mark. [from] is the state when the
     * drag began, so a whole drag adds one undo step. The edge stops at its VOD's ends, at the next match in
     * the way and before its own other edge; then [MarkState.message] says why.
     */
    fun moveEdge(from: MarkState, index: Int, edge: Edge, global: Long): MarkState {
        val blocks = blocks(from.matches)
        val block = blocks.firstOrNull { it.index == index } ?: return from
        val v = block.vodIndex
        val vodStart = timeline.starts[v]
        val vodEnd = vodStart + timeline.vods[v].durationMillis
        val others = blocks.filter { it.vodIndex == v && it.index != index }
        val match = from.matches[index]
        val moved: Match
        val message: String?
        when (edge) {
            Edge.START -> {
                val previous = others.filter { it.endMillis <= block.startMillis }.maxByOrNull { it.endMillis }
                val lo = previous?.endMillis ?: vodStart
                val hi = block.endMillis - 1
                if (lo > hi) return from
                message = when {
                    global < lo -> previous?.let { MarkMessages.edgeAtMatch(it.number) } ?: MarkMessages.EDGE_AT_VOD
                    global > hi -> MarkMessages.EDGE_AT_OTHER_EDGE
                    else -> null
                }
                moved = match.copy(start = match.start.copy(millis = cuts[v].atOrBefore(global.coerceIn(lo, hi) - vodStart)))
            }
            Edge.END -> {
                val next = others.filter { it.startMillis >= block.endMillis }.minByOrNull { it.startMillis }
                val lo = block.startMillis + 1
                val hi = next?.startMillis ?: vodEnd
                if (lo > hi) return from
                message = when {
                    global > hi -> next?.let { MarkMessages.edgeAtMatch(it.number) } ?: MarkMessages.EDGE_AT_VOD
                    global < lo -> MarkMessages.EDGE_AT_OTHER_EDGE
                    else -> null
                }
                moved = match.copy(end = match.end.copy(millis = cuts[v].atOrAfter(global.coerceIn(lo, hi) - vodStart)))
            }
        }
        return changed(from, from.matches.toMutableList().also { it[index] = moved }).copy(message = message)
    }

    fun delete(state: MarkState, index: Int): MarkState =
        if (index in state.matches.indices) changed(state, state.matches.filterIndexed { i, _ -> i != index }) else state

    fun undo(state: MarkState): MarkState {
        val previous = state.undo.lastOrNull() ?: return state
        return state.copy(matches = previous, undo = state.undo.dropLast(1), message = null, lastEdit = null)
    }

    /**
     * The block edge nearest [global], if one is within [toleranceMillis]. Where two blocks touch, the edge of the
     * block [global] is in wins, and exactly on the shared point the earlier match's end.
     */
    fun edgeNear(blocks: List<MatchBlock>, global: Long, toleranceMillis: Long): Pair<Int, Edge>? =
        blocks
            .flatMap { listOf(Triple(it, Edge.START, it.startMillis), Triple(it, Edge.END, it.endMillis)) }
            .filter { (_, _, at) -> abs(at - global) <= toleranceMillis }
            .minWithOrNull(
                compareBy(
                    { (_, _, at) -> abs(at - global) },
                    { (block, _, _) -> if (global in block.startMillis..block.endMillis) 0 else 1 },
                    { (_, edge, _) -> if (edge == Edge.END) 0 else 1 },
                ),
            )
            ?.let { (block, edge, _) -> block.index to edge }

    // A playhead exactly on a boundary is the start of the next VOD; as an end it's the end of the one before.
    private fun endPointAt(global: Long): TimelinePoint {
        val point = timeline.pointAt(global)
        if (point.offsetMillis != 0L || point.vodIndex == 0) return point
        return TimelinePoint(point.vodIndex - 1, timeline.vods[point.vodIndex - 1].durationMillis)
    }

    private fun vodIndex(vodId: String): Int? = timeline.vods.indexOfFirst { it.vodId == vodId }.takeIf { it >= 0 }

    // Kept in time bar order; a match whose VOD isn't on the timeline stays, at the end.
    private fun changed(state: MarkState, matches: List<Match>): MarkState {
        val sorted = matches.sortedBy { m -> vodIndex(m.start.vodId)?.let { timeline.starts[it] + m.start.millis } ?: Long.MAX_VALUE }
        if (sorted == state.matches) return state.copy(message = null, lastEdit = null)
        return state.copy(matches = sorted, undo = state.undo + listOf(state.matches), message = null, lastEdit = null)
    }
}
