package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StartggEventSectionTest {
    private val url = "https://www.start.gg/tournament/weekly-13/event/street-fighter-6"
    private val sf6 = MatchDetails(game = "Street Fighter 6")
    private val event = StartggEvent(
        url = url,
        name = "Weekly #13 – Street Fighter 6",
        sets = listOf(
            StartggSet("1", sf6.copy(round = "Winners Final", player1 = "Alice", player2 = "Bob", characters1 = "Ryu", characters2 = "Ken")),
            StartggSet("2", sf6.copy(round = "Losers Final", player1 = "Carol", player2 = "Dave")),
            StartggSet("3", sf6.copy(round = "Grand Final", player1 = "Alice", player2 = "Bob", characters1 = "Ryu")),
        ),
    )

    @Test
    fun `load is disabled until a link is pasted`() = runComposeUiTest {
        var link by mutableStateOf("")
        setContent { StartggEventSection(null, link, { link = it }, loading = false, error = null, onLoad = {}) }

        onNodeWithText(StartggMessages.EVENT_INTRO).assertExists()
        onNodeWithTag("startgg-load").assertIsNotEnabled()
        onNodeWithTag("startgg-event-link").performTextReplacement("  ")
        onNodeWithTag("startgg-load").assertIsNotEnabled()

        onNodeWithTag("startgg-event-link").performTextReplacement(url)
        assertEquals(url, link)
        onNodeWithTag("startgg-load").assertIsEnabled()
    }

    @Test
    fun `shows refresh for the linked event`() = runComposeUiTest {
        setContent { StartggEventSection(event, "$url/overview", {}, loading = false, error = null, onLoad = {}) }

        onNodeWithText(StartggMessages.REFRESH).assertExists()
        onNodeWithText(StartggMessages.REFRESH_HINT).assertExists()
        onNodeWithText(event.name).assertExists()
        onNodeWithText("3 matches · Street Fighter 6").assertExists()
    }

    @Test
    fun `shows load matches for another link`() = runComposeUiTest {
        setContent {
            StartggEventSection(event, "https://www.start.gg/tournament/weekly-14/event/street-fighter-6", {}, false, null, {})
        }

        onNodeWithText(StartggMessages.LOAD_MATCHES).assertExists()
    }

    @Test
    fun `marks matches without characters`() = runComposeUiTest {
        setContent { StartggEventSection(event, url, {}, loading = false, error = null, onLoad = {}) }

        onNodeWithText("Winners Final – Alice (Ryu) vs Bob (Ken)").assertExists()
        onNodeWithTag("missing-characters-1").assertDoesNotExist()
        onNodeWithTag("missing-characters-2").assertTextEquals("No characters reported")
        onNodeWithTag("missing-characters-3").assertTextEquals("No character reported for Bob")
    }

    @Test
    fun `shows no matches`() = runComposeUiTest {
        setContent { StartggEventSection(event.copy(sets = emptyList()), url, {}, loading = false, error = null, onLoad = {}) }

        onNodeWithText(StartggMessages.NO_MATCHES).assertExists()
    }

    @Test
    fun `shows loading`() = runComposeUiTest {
        setContent { StartggEventSection(null, url, {}, loading = true, error = null, onLoad = {}) }

        onNodeWithTag("startgg-load").assertIsNotEnabled()
        onNodeWithText(StartggMessages.LOADING_MATCHES).assertExists()
    }

    @Test
    fun `shows the error`() = runComposeUiTest {
        setContent { StartggEventSection(null, "nope", {}, loading = false, error = StartggMessages.NOT_AN_EVENT_LINK, onLoad = {}) }

        onNodeWithText(StartggMessages.NOT_AN_EVENT_LINK).assertExists()
    }

    @Test
    fun `load calls back`() = runComposeUiTest {
        var loads = 0
        setContent { StartggEventSection(null, url, {}, loading = false, error = null, onLoad = { loads++ }) }

        onNodeWithTag("startgg-load").performClick()
        assertEquals(1, loads)
    }
}
