package de.fgchamburg.vodhelper.core.startgg

/** Reads the event slug (`tournament/<t>/event/<e>`) out of a start.gg link the user pasted. */
object StartggEventLink {
    private val hosts = setOf("start.gg", "smash.gg")

    /** The lowercased slug, or null when [link] isn't a start.gg event link. */
    fun slug(link: String): String? {
        val path = link.trim().lowercase()
            .substringBefore('#').substringBefore('?')
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("/")
        val segments = path.split('/').let { if (it.first() in hosts) it.drop(1) else it }
        if (segments.size < 4 || segments[0] != "tournament" || segments[2] != "event") return null
        val (tournament, event) = segments[1] to segments[3]
        if (tournament.isEmpty() || event.isEmpty()) return null
        return "tournament/$tournament/event/$event"
    }

    /** The event's page on start.gg; this is the URL saved in the project. */
    fun url(slug: String): String = "https://www.start.gg/$slug"
}
