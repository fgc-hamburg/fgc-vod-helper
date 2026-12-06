package de.fgchamburg.vodhelper.core.startgg

import de.fgchamburg.vodhelper.core.project.MatchDetails
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StartggMessagesTest {
    private val full = MatchDetails("Street Fighter 6", "Winners Final", "Alice", "Bob", "Ryu, Ken", "Ken")

    @Test
    fun `match title shows round players and characters`() {
        assertEquals("Winners Final – Alice (Ryu/Ken) vs Bob (Ken)", StartggMessages.matchTitle(full))
    }

    @Test
    fun `match title leaves out missing characters`() {
        assertEquals(
            "Winners Final – Alice vs Bob",
            StartggMessages.matchTitle(full.copy(characters1 = "", characters2 = " ")),
        )
    }

    @Test
    fun `match title without a round starts with the players`() {
        assertEquals("Alice (Ryu/Ken) vs Bob (Ken)", StartggMessages.matchTitle(full.copy(round = "")))
    }

    @Test
    fun `match title shows a blank player as a question mark`() {
        assertEquals("Winners Final – Alice (Ryu/Ken) vs ?", StartggMessages.matchTitle(full.copy(player2 = "", characters2 = "")))
    }

    @Test
    fun `match title without round or players is question marks`() {
        assertEquals("? vs ?", StartggMessages.matchTitle(MatchDetails(game = "Street Fighter 6", characters1 = "Ryu")))
    }

    @Test
    fun `missing characters on both sides`() {
        assertEquals(
            "No characters reported",
            StartggMessages.missingCharacters(full.copy(characters1 = "", characters2 = "")),
        )
    }

    @Test
    fun `missing characters on one side names the player`() {
        assertEquals("No character reported for Alice", StartggMessages.missingCharacters(full.copy(characters1 = "")))
        assertEquals("No character reported for Bob", StartggMessages.missingCharacters(full.copy(characters2 = "")))
        assertEquals(
            "No character reported for ?",
            StartggMessages.missingCharacters(full.copy(player2 = "", characters2 = "")),
        )
    }

    @Test
    fun `no missing characters when both are reported`() {
        assertNull(StartggMessages.missingCharacters(full))
    }

    @Test
    fun `match count with and without a game`() {
        assertEquals("1 match · Street Fighter 6", StartggMessages.matchCount(1, "Street Fighter 6"))
        assertEquals("42 matches · Street Fighter 6", StartggMessages.matchCount(42, "Street Fighter 6"))
        assertEquals("1 match", StartggMessages.matchCount(1, ""))
        assertEquals("42 matches", StartggMessages.matchCount(42, " "))
    }
}
