package de.fgchamburg.vodhelper.core.startgg

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StartggEventLinkTest {
    @Test
    fun `accepted link forms give the event slug`() {
        assertEquals(
            "tournament/fgc-hamburg-weekly-13/event/street-fighter-6",
            StartggEventLink.slug("https://www.start.gg/tournament/fgc-hamburg-weekly-13/event/street-fighter-6/overview"),
        )
        val slug = "tournament/t/event/e"
        assertEquals(slug, StartggEventLink.slug("start.gg/tournament/t/event/e"))
        assertEquals(slug, StartggEventLink.slug("  https://start.gg/tournament/t/event/e?tab=1#x  "))
        assertEquals(slug, StartggEventLink.slug("https://smash.gg/tournament/t/event/e"))
        assertEquals(slug, StartggEventLink.slug("tournament/t/event/e"))
        assertEquals(slug, StartggEventLink.slug("/tournament/t/event/e"))
        assertEquals(slug, StartggEventLink.slug("https://www.start.gg/tournament/t/event/e/brackets/1/2"))
        assertEquals(slug, StartggEventLink.slug("https://www.start.gg/Tournament/T/Event/E"))
    }

    @Test
    fun `other links are refused`() {
        assertNull(StartggEventLink.slug(""))
        assertNull(StartggEventLink.slug("https://www.start.gg/tournament/t/details"))
        assertNull(StartggEventLink.slug("https://example.com/tournament/t/event/e"))
        assertNull(StartggEventLink.slug("https://www.start.gg/tournament//event/e"))
        assertNull(StartggEventLink.slug("https://notstart.gg/tournament/t/event/e"))
    }

    @Test
    fun `url is the start gg page of the slug`() {
        assertEquals("https://www.start.gg/tournament/t/event/e", StartggEventLink.url("tournament/t/event/e"))
    }
}
