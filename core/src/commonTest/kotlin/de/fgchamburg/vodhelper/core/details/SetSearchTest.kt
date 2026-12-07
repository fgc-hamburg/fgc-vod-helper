package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SetSearchTest {
    private val winnersFinal = StartggSet("101", MatchDetails("SF6", "Winners Final", "Alice", "Bob"))
    private val losersFinal = StartggSet("102", MatchDetails("SF6", "Losers Final", "Carol", "Dave"))
    private val winnersRound1 = StartggSet("103", MatchDetails("SF6", "Winners Round 1", "Alice", "Erin"))
    private val sets = listOf(winnersFinal, losersFinal, winnersRound1)

    @Test
    fun `finds a player`() {
        assertEquals(listOf(winnersFinal, winnersRound1), SetSearch.filter(sets, "alice"))
    }

    @Test
    fun `every word has to be found, in any case`() {
        assertEquals(listOf(winnersFinal, winnersRound1), SetSearch.filter(sets, "WINNERS alice"))
        assertEquals(listOf(winnersFinal), SetSearch.filter(sets, "winners final"))
        assertEquals(emptyList(), SetSearch.filter(sets, "losers bob"))
    }

    @Test
    fun `an empty query keeps every set in order`() {
        assertEquals(sets, SetSearch.filter(sets, "  "))
        assertEquals(sets, SetSearch.filter(sets, ""))
    }

    @Test
    fun `usedBy names the first other match with the set`() {
        val a = Match(VodPosition("a", 0), VodPosition("a", 1_000), startggSetId = "101")
        val none = Match(VodPosition("a", 2_000), VodPosition("a", 3_000))
        val b = Match(VodPosition("a", 4_000), VodPosition("a", 5_000), startggSetId = "101")
        val matches = listOf(a, none, b)
        assertEquals(3, SetSearch.usedBy(matches, "101", 0))
        assertEquals(1, SetSearch.usedBy(matches, "101", 2))
        assertNull(SetSearch.usedBy(matches, "102", 1))
        assertNull(SetSearch.usedBy(listOf(a), "101", 0))
    }
}
