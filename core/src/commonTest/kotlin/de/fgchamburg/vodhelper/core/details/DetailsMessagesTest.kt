package de.fgchamburg.vodhelper.core.details

import de.fgchamburg.vodhelper.core.project.MatchField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DetailsMessagesTest {
    @Test
    fun `missing names the blank fields`() {
        assertEquals(
            "Missing: round, player 2's characters",
            DetailsMessages.missing(listOf(MatchField.ROUND, MatchField.CHARACTERS2)),
        )
        assertEquals(
            "Missing: game, player 1, player 1's characters, player 2",
            DetailsMessages.missing(listOf(MatchField.GAME, MatchField.PLAYER1, MatchField.CHARACTERS1, MatchField.PLAYER2)),
        )
    }

    @Test
    fun `missing nothing is no message`() {
        assertNull(DetailsMessages.missing(emptyList()))
    }

    @Test
    fun `every field has a label`() {
        assertEquals("Game", DetailsMessages.label(MatchField.GAME))
        assertEquals("Round", DetailsMessages.label(MatchField.ROUND))
        assertEquals("Player 1", DetailsMessages.label(MatchField.PLAYER1))
        assertEquals("Player 1's characters", DetailsMessages.label(MatchField.CHARACTERS1))
        assertEquals("Player 2", DetailsMessages.label(MatchField.PLAYER2))
        assertEquals("Player 2's characters", DetailsMessages.label(MatchField.CHARACTERS2))
    }

    @Test
    fun `numbered texts`() {
        assertEquals("Match 3", DetailsMessages.heading(3))
        assertEquals("Used for match 2", DetailsMessages.usedFor(2))
    }
}
