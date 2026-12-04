package de.fgchamburg.vodhelper.app

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.vods.VodRow
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProjectScreenTest {
    private val project = Project(name = "Weekly")

    @Test
    fun `shows the name, folder and saved status`() = runComposeUiTest {
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, {}) }

        onNodeWithTag("project-name").assertExists()
        onNodeWithText("Weekly").assertExists()
        onNodeWithText("/v/Weekly").assertExists()
        onNodeWithText("All changes saved").assertExists()
    }

    @Test
    fun `without vods it offers to pick them`() = runComposeUiTest {
        var picks = 0
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, {}, onPickVods = { picks++ }) }

        onNodeWithText("No VODs picked yet. Pick the past broadcasts that belong to this event.").assertExists()
        onNodeWithText("Pick VODs").performClick()
        assertEquals(1, picks)
    }

    @Test
    fun `shows picked vods numbered in the order given and offers to change them`() = runComposeUiTest {
        val rows = listOf(
            VodRow("9", "Weekly pt 1", "Sat 14 Nov 2026, 10:00", "1:00:00", "", "About 5 days left on Twitch", false),
            VodRow("3", "Weekly pt 2", "Sat 14 Nov 2026, 14:00", "2:05:03", "", "About 2 days left on Twitch", true),
        )
        var picks = 0
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, {}, vods = rows, onPickVods = { picks++ }) }

        onNodeWithTag("picked-9").assert(hasAnyDescendant(hasText("1."))).assert(hasAnyDescendant(hasText("Weekly pt 1")))
        onNodeWithTag("picked-3").assert(hasAnyDescendant(hasText("2."))).assert(hasAnyDescendant(hasText("About 2 days left on Twitch")))
        onAllNodesWithText("Pick VODs").assertCountEquals(0)
        onNodeWithText("Change VODs").performClick()
        assertEquals(1, picks)
    }

    @Test
    fun `typing renames`() = runComposeUiTest {
        val names = mutableListOf<String>()
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, { names += it }, {}) }

        onNodeWithTag("project-name").performTextReplacement("Weekly #13")
        assertEquals("Weekly #13", names.last())
    }

    @Test
    fun `shows a failed save`() = runComposeUiTest {
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Failed("disk full"), {}, {}) }

        onNodeWithText("Couldn't save: disk full. Your changes are kept and will be saved with your next change.")
            .assertExists()
    }

    @Test
    fun `shows the name error`() = runComposeUiTest {
        setContent { ProjectScreen(project.copy(name = ""), "/v/Weekly", SaveState.Saved, {}, {}, nameError = "Give the project a name.") }

        onNodeWithText("Give the project a name.").assertExists()
    }

    @Test
    fun `has no save button`() = runComposeUiTest {
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, {}) }

        onAllNodesWithText("Save").assertCountEquals(0)
    }

    @Test
    fun `shows the event section`() = runComposeUiTest {
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, {}, eventSection = { Text("event section") }) }

        onNodeWithText("event section").assertExists()
    }

    @Test
    fun `close calls back`() = runComposeUiTest {
        var calls = 0
        setContent { ProjectScreen(project, "/v/Weekly", SaveState.Saved, {}, { calls++ }) }

        onNodeWithText("Close project").performClick()
        assertEquals(1, calls)
    }
}
