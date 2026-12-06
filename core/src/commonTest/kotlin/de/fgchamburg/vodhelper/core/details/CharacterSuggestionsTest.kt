package de.fgchamburg.vodhelper.core.details

import kotlin.test.Test
import kotlin.test.assertEquals

class CharacterSuggestionsTest {
    private val characters = listOf("Akuma", "Chun-Li", "Ken", "Kimberly", "Ryu")

    @Test
    fun `names starting with the word come before names containing it`() {
        assertEquals(listOf("Ken", "Kimberly", "Akuma"), CharacterSuggestions.suggest("K", characters))
    }

    @Test
    fun `only the word after the last slash or comma counts`() {
        assertEquals(listOf("Akuma", "Chun-Li", "Ryu"), CharacterSuggestions.suggest("Ryu/u", characters))
        assertEquals(listOf("Chun-Li"), CharacterSuggestions.suggest("Ryu, li", characters))
    }

    @Test
    fun `no word gives no suggestions`() {
        assertEquals(emptyList(), CharacterSuggestions.suggest("", characters))
        assertEquals(emptyList(), CharacterSuggestions.suggest("Ryu/", characters))
    }

    @Test
    fun `an exact match is left out`() {
        assertEquals(emptyList(), CharacterSuggestions.suggest("ken", characters))
    }

    @Test
    fun `at most limit suggestions`() {
        assertEquals(listOf("Ken"), CharacterSuggestions.suggest("K", characters, limit = 1))
    }

    @Test
    fun `complete replaces the word and joins with a slash`() {
        assertEquals("Ryu/Ken", CharacterSuggestions.complete("Ryu, Ke", "Ken"))
        assertEquals("Ken", CharacterSuggestions.complete("k", "Ken"))
        assertEquals("Ken", CharacterSuggestions.complete("", "Ken"))
    }
}
