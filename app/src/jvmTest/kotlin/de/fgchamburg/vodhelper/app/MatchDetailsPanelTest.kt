package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.details.DetailsMessages
import de.fgchamburg.vodhelper.core.details.MatchDetailsEdits
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MatchDetailsPanelTest {
    private val sf6 = MatchDetails(game = "Street Fighter 6")
    private val event = StartggEvent(
        url = "https://www.start.gg/tournament/weekly-13/event/street-fighter-6",
        name = "Weekly #13 – Street Fighter 6",
        sets = listOf(
            StartggSet("101", sf6.copy(round = "Winners Final", player1 = "Alice", player2 = "Bob", characters1 = "Ryu", characters2 = "Ken")),
            StartggSet("102", sf6.copy(round = "Losers Final", player1 = "Carol", player2 = "Dave")),
            StartggSet("103", sf6.copy(round = "Winners Round 1", player1 = "Alice", player2 = "Erin")),
        ),
        characters = listOf("Chun-Li", "Ken", "Kimberly", "Ryu"),
    )
    private fun match(n: Int) = Match(VodPosition("1", n * 100_000L), VodPosition("1", n * 100_000L + 60_000))
    private val matches = listOf(
        MatchDetailsEdits.picked(match(0), event.sets[0]),
        match(1),
        MatchDetailsEdits.picked(match(2), event.sets[2]),
    )

    private val calls = mutableListOf<String>()

    private fun ComposeUiTest.show(
        index: Int = 1,
        match: Match = matches[index],
        event: StartggEvent? = this@MatchDetailsPanelTest.event,
        query: String = "",
    ) {
        var current by mutableStateOf(query)
        setContent {
            AppTheme {
                MatchDetailsPanel(
                    number = index + 1,
                    index = index,
                    match = match,
                    matches = matches,
                    event = event,
                    query = current,
                    onQueryChange = { current = it },
                    onPick = { calls += "pick ${it.id}" },
                    onType = { field, value -> calls += "type $field $value" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun `search narrows the start gg list`() = runComposeUiTest {
        show()
        listOf("101", "102", "103").forEach { onNodeWithTag("pick-$it").assertExists() }

        onNodeWithTag("set-search").performTextInput("alice")
        onNodeWithTag("pick-101").assertExists()
        onNodeWithTag("pick-103").assertExists()
        onNodeWithTag("pick-102").assertDoesNotExist()
        onNodeWithText(DetailsMessages.NO_RESULTS).assertDoesNotExist()

        onNodeWithTag("set-search").performTextInput(" nobody")
        onNodeWithText(DetailsMessages.NO_RESULTS).assertExists()
    }

    @Test
    fun `a set used by another match says which`() = runComposeUiTest {
        show()

        onNodeWithText("Winners Final – Alice (Ryu) vs Bob (Ken)").assertExists()
        onNodeWithTag("used-101", useUnmergedTree = true).assertTextEquals("Used for match 1")
        onNodeWithTag("used-103", useUnmergedTree = true).assertTextEquals("Used for match 3")
        onNodeWithTag("used-102", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the match's own set says it is picked here`() = runComposeUiTest {
        show(index = 0)

        onNodeWithTag("used-101", useUnmergedTree = true).assertTextEquals(DetailsMessages.PICKED_HERE)
        onNodeWithTag("used-103", useUnmergedTree = true).assertTextEquals("Used for match 3")
    }

    @Test
    fun `picking a start gg match calls back`() = runComposeUiTest {
        show()

        onNodeWithTag("pick-102").performClick()

        assertEquals(listOf("pick 102"), calls)
    }

    @Test
    fun `typing a field calls back`() = runComposeUiTest {
        show()
        MatchField.entries.forEach { onNodeWithText(DetailsMessages.label(it)).assertExists() }

        onNodeWithTag("field-round").performTextInput("Grand Final")

        assertEquals(listOf("type ROUND Grand Final"), calls)
    }

    @Test
    fun `fields show the match's details`() = runComposeUiTest {
        show(index = 0)

        onNodeWithTag("field-player2").assertTextEquals(DetailsMessages.label(MatchField.PLAYER2), "Bob")
    }

    @Test
    fun `character suggestions complete the field`() = runComposeUiTest {
        show(match = matches[1].copy(details = MatchDetails(characters1 = "Ryu/K")))

        onNodeWithTag("suggestion-characters1-Ken").assertExists()
        onNodeWithTag("suggestion-characters1-Kimberly").assertExists()
        onNodeWithTag("suggestion-characters1-Chun-Li").assertDoesNotExist()
        onNodeWithTag("suggestion-characters2-Ken").assertDoesNotExist()

        onNodeWithTag("suggestion-characters1-Ken").performClick()

        assertEquals(listOf("type CHARACTERS1 Ryu/Ken"), calls)
    }

    @Test
    fun `typing on after a suggestion adds to the end`() = runComposeUiTest {
        var match by mutableStateOf(matches[1])
        setContent {
            AppTheme {
                MatchDetailsPanel(2, 1, match, matches, event, "", {}, {}, { field, value -> match = MatchDetailsEdits.typed(match, field, value) }, {})
            }
        }

        onNodeWithTag("field-characters1").performTextInput("Ryu/K")
        onNodeWithTag("suggestion-characters1-Ken").performClick()
        onNodeWithTag("field-characters1").performTextInput("/Ch")

        assertEquals("Ryu/Ken/Ch", match.details.characters1)
    }

    @Test
    fun `typed fields say they're kept on refresh`() = runComposeUiTest {
        show(match = matches[0].copy(edited = listOf(MatchField.ROUND)))

        onAllNodesWithText(DetailsMessages.TYPED_HINT).assertCountEquals(1)
    }

    @Test
    fun `without an event it says to link one`() = runComposeUiTest {
        show(event = null)

        onNodeWithText(DetailsMessages.NO_EVENT).assertExists()
        onNodeWithTag("set-search").assertDoesNotExist()
    }

    @Test
    fun `done calls back`() = runComposeUiTest {
        show()
        onNodeWithText(DetailsMessages.heading(2)).assertExists()

        onNodeWithTag("details-done").performClick()

        assertEquals(listOf("done"), calls)
    }
}
