package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.MatchDetails
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MatchNameTest {
    private val full = MatchDetails("SF6", "Winners Final", "Alice", "Bob", "Ryu", "Ken")

    @Test
    fun `full details give round, players and characters`() {
        assertEquals("Winners Final – Alice (Ryu) vs Bob (Ken)", MatchName.of(full))
    }

    @Test
    fun `several characters are joined with a slash`() {
        assertEquals("Winners Final – Alice (Ryu/Ken) vs Bob (Ken)", MatchName.of(full.copy(characters1 = "Ryu, Ken")))
    }

    @Test
    fun `characters are split on slash or comma, trimmed and blanks dropped`() {
        assertEquals("Ryu/Ken", MatchName.characters(" Ryu / Ken /"))
        assertEquals("Ryu/Ken", MatchName.characters("Ryu, Ken"))
        assertEquals("Ryu/Ken", MatchName.characters("Ryu/Ken"))
        assertEquals("Ryu", MatchName.characters(" Ryu / "))
    }

    @Test
    fun `a blank round leaves out the round`() {
        assertEquals("Alice (Ryu) vs Bob (Ken)", MatchName.of(full.copy(round = "")))
    }

    @Test
    fun `a blank player shows a question mark`() {
        assertEquals("Winners Final – Alice (Ryu) vs ?", MatchName.of(full.copy(player2 = "", characters2 = "")))
    }

    @Test
    fun `no characters leaves out the brackets`() {
        assertEquals("Winners Final – Alice vs Bob", MatchName.of(full.copy(characters1 = "", characters2 = "")))
    }

    @Test
    fun `no round and no players is no name`() {
        assertNull(MatchName.of(full.copy(round = "", player1 = "", player2 = "")))
    }
}
