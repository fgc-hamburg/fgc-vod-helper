package de.fgchamburg.vodhelper.core.details

/** Autocomplete for a characters field: the word being typed is the text after the last "/" or ",". */
object CharacterSuggestions {
    /**
     * Up to [limit] of [characters] for the word being typed: names starting with it, then names containing it,
     * ignoring case, each group in [characters]' order. No word, or a name exactly equal to it, gives none of it.
     */
    fun suggest(text: String, characters: List<String>, limit: Int = 5): List<String> {
        val word = text.substring(wordStart(text)).trim().lowercase()
        if (word.isEmpty()) return emptyList()
        val candidates = characters.filter { it.lowercase() != word }
        val starting = candidates.filter { it.lowercase().startsWith(word) }
        val containing = candidates.filter { it.lowercase().contains(word) && it !in starting }
        return (starting + containing).take(limit)
    }

    /** Replaces the word being typed with [choice] and joins all names with "/": "Ryu, Ke" + "Ken" → "Ryu/Ken". */
    fun complete(text: String, choice: String): String = MatchName.characters(text.substring(0, wordStart(text)) + "/" + choice)

    private fun wordStart(text: String): Int = text.indexOfLast { it == '/' || it == ',' } + 1
}
