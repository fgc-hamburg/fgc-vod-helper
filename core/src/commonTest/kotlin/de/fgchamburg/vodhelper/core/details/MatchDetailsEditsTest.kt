package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.marking.CutPoints
import de.fgchamburg.vodhelper.core.marking.MarkState
import de.fgchamburg.vodhelper.core.marking.Marking
import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelineVod
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MatchDetailsEditsTest {
    private val full = MatchDetails("SF6", "Winners Final", "Alice", "Bob", "Ryu", "Ken")
    private val match = Match(VodPosition("a", 2_000), VodPosition("a", 4_000))

    @Test
    fun `typing a field marks it as typed by hand`() {
        val typed = MatchDetailsEdits.typed(match, MatchField.CHARACTERS1, "Ryu/Ken")
        assertEquals(MatchDetails(characters1 = "Ryu/Ken"), typed.details)
        assertEquals(listOf(MatchField.CHARACTERS1), typed.edited)
        assertEquals(match.start, typed.start)
        assertEquals(match.end, typed.end)
    }

    @Test
    fun `typed fields are kept in field order without duplicates`() {
        var typed = MatchDetailsEdits.typed(match, MatchField.PLAYER2, "Bob")
        typed = MatchDetailsEdits.typed(typed, MatchField.GAME, "SF6")
        typed = MatchDetailsEdits.typed(typed, MatchField.PLAYER2, "Bobby")
        assertEquals(listOf(MatchField.GAME, MatchField.PLAYER2), typed.edited)
        assertEquals(MatchDetails(game = "SF6", player2 = "Bobby"), typed.details)
    }

    @Test
    fun `picking fills every field and keeps the set id`() {
        val before = match.copy(details = MatchDetails(round = "Pools", player1 = "Zed"), edited = listOf(MatchField.ROUND))
        val picked = MatchDetailsEdits.picked(before, StartggSet("101", full))
        assertEquals(Match(match.start, match.end, full, "101", emptyList()), picked)
    }

    @Test
    fun `picking clears earlier hand changes`() {
        val before = match.copy(details = full, startggSetId = "101", edited = listOf(MatchField.PLAYER1, MatchField.CHARACTERS2))
        val picked = MatchDetailsEdits.picked(before, StartggSet("102", full.copy(round = "Losers Final")))
        assertEquals(emptyList(), picked.edited)
        assertEquals("102", picked.startggSetId)
        assertEquals("Losers Final", picked.details.round)
    }

    @Test
    fun `refresh fills only fields not typed by hand`() {
        val typed = match.copy(details = full.copy(characters1 = "Ryu/Ken"), startggSetId = "101", edited = listOf(MatchField.CHARACTERS1))
        val event = StartggEvent("u", "E", listOf(StartggSet("101", full.copy(round = "Grand Final", characters1 = "Ryu"))))
        val refreshed = MatchDetailsEdits.refreshed(listOf(typed), event)
        assertEquals(
            listOf(Match(match.start, match.end, full.copy(round = "Grand Final", characters1 = "Ryu/Ken"), "101", listOf(MatchField.CHARACTERS1))),
            refreshed,
        )
    }

    @Test
    fun `refresh leaves matches without a set or with an unknown set alone`() {
        val noSet = Match(VodPosition("a", 0), VodPosition("a", 1_000), MatchDetails(player1 = "Zed"))
        val withSet = match.copy(details = full, startggSetId = "101")
        val unknown = Match(VodPosition("b", 0), VodPosition("b", 3_000), full.copy(round = "Pools"), "999")
        val event = StartggEvent("u", "E", listOf(StartggSet("101", full.copy(round = "Grand Final"))))
        assertEquals(
            listOf(noSet, withSet.copy(details = full.copy(round = "Grand Final")), unknown),
            MatchDetailsEdits.refreshed(listOf(noSet, withSet, unknown), event),
        )
    }

    @Test
    fun `missing lists blank fields in field order`() {
        assertEquals(
            listOf(MatchField.ROUND, MatchField.CHARACTERS1, MatchField.PLAYER2, MatchField.CHARACTERS2),
            MatchDetailsEdits.missing(MatchDetails(game = "SF6", player1 = "Alice")),
        )
        assertEquals(emptyList(), MatchDetailsEdits.missing(full))
    }

    // Marking in the editor: VOD a, 10 s, keyframes every 2 s.
    private val marking = Marking(
        Timeline(listOf(TimelineVod("a", "vods/a.mp4", 10_000, FrameRate.DEFAULT))),
        listOf(CutPoints(10_000, listOf(0, 2_000_000, 4_000_000, 6_000_000, 8_000_000))),
    )

    private fun mark(state: MarkState, start: Long, end: Long) = marking.markEnd(marking.markStart(state, start), end)

    private val marked = mark(MarkState(emptyList()), 2_000, 4_000)

    @Test
    fun `typing a field in a row is one undo step`() {
        val steps = marked.undo.size
        val typed = marked.typed(0, MatchField.PLAYER1, "A").typed(0, MatchField.PLAYER1, "Al").typed(0, MatchField.PLAYER1, "Ali")
        assertEquals(steps + 1, typed.undo.size)
        assertEquals("Ali", typed.matches[0].details.player1)
        assertEquals(0 to MatchField.PLAYER1, typed.lastEdit)
        assertNull(typed.message)

        val other = typed.typed(0, MatchField.PLAYER2, "B")
        assertEquals(steps + 2, other.undo.size)

        val undone = marking.undo(other)
        assertEquals("", undone.matches[0].details.player2)
        assertEquals("Ali", undone.matches[0].details.player1)
        assertEquals(listOf(MatchField.PLAYER1), undone.matches[0].edited)
        assertNull(undone.lastEdit)
    }

    @Test
    fun `a marking change ends the typing run`() {
        val typed = marked.typed(0, MatchField.PLAYER1, "Al")
        val changed = mark(typed, 6_000, 8_000)
        assertNull(changed.lastEdit)
        assertEquals(typed.undo.size + 1, changed.undo.size)
        val again = changed.typed(0, MatchField.PLAYER1, "Ali")
        assertEquals(changed.undo.size + 1, again.undo.size)
    }

    @Test
    fun `typing the current value or out of range changes nothing`() {
        val typed = marked.typed(0, MatchField.PLAYER1, "Al")
        assertEquals(typed, typed.typed(0, MatchField.PLAYER1, "Al"))
        assertEquals(marked, marked.typed(0, MatchField.GAME, ""))
        assertEquals(marked, marked.typed(1, MatchField.PLAYER1, "Al"))
        assertEquals(marked, marked.typed(-1, MatchField.PLAYER1, "Al"))
    }

    @Test
    fun `picking is one undo step and ends the typing run`() {
        val typed = marked.typed(0, MatchField.PLAYER1, "Al")
        val picked = typed.picked(0, StartggSet("101", full))
        assertEquals(typed.undo.size + 1, picked.undo.size)
        assertNull(picked.lastEdit)
        assertEquals(full, picked.matches[0].details)
        assertEquals("101", picked.matches[0].startggSetId)
        assertEquals(typed.matches, marking.undo(picked).matches)

        assertEquals(picked, picked.picked(0, StartggSet("101", full)))
        assertEquals(marked, marked.picked(1, StartggSet("101", full)))
    }
}
