package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportProgress
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ExportSectionTest {
    @Test
    fun `typing the title calls back, and the project name shows while it is empty`() = runComposeUiTest {
        var typed: String? = null
        setContent { ExportSection("", "Weekly", { typed = it }, ExportState.Idle, null, {}, {}, {}) }

        onNodeWithTag("export-title-hint", useUnmergedTree = true).assertTextEquals(ExportMessages.titleHint("Weekly"))
        onNodeWithTag("export-title").performTextInput("Weekly 13")

        assertEquals("Weekly 13", typed)
    }

    @Test
    fun `save locally is off with the reason until export can start`() = runComposeUiTest {
        setContent { ExportSection("", "Weekly", {}, ExportState.Idle, ExportMessages.NOT_DOWNLOADED, {}, {}, {}) }

        onNodeWithTag("export-save").assertIsNotEnabled()
        onNodeWithTag("export-blocked").assertTextEquals(ExportMessages.NOT_DOWNLOADED)
    }

    @Test
    fun `a running export shows its step and can be cancelled`() = runComposeUiTest {
        var cancelled = 0
        setContent { ExportSection("t", "Weekly", {}, ExportState.Running(ExportProgress.Cutting(2, 5, 0.3)), null, {}, { cancelled++ }, {}) }

        onNodeWithTag("export-step").assertTextEquals(ExportMessages.cutting(2, 5))
        onNodeWithTag("export-progress").assertExists()
        onAllNodesWithTag("export-save").assertCountEquals(0)
        onNodeWithTag("export-cancel").performClick()

        assertEquals(1, cancelled)
    }

    @Test
    fun `a finished export offers to show the video`() = runComposeUiTest {
        var shown: String? = null
        var saved = 0
        val done = ExportState.Finished(ExportMessages.done("Weekly.mp4", 60_000, 3), note = ExportMessages.reencoded(listOf(1)), video = "/v/Weekly.mp4")
        setContent { ExportSection("t", "Weekly", {}, done, null, { saved++ }, {}, { shown = it }) }

        onNodeWithTag("export-message").assertTextEquals("Saved Weekly.mp4. It is 1:00 long, the same as its 3 matches.")
        onNodeWithTag("export-note").assertTextEquals(ExportMessages.reencoded(listOf(1))!!)
        onNodeWithTag("export-show").performClick()
        onNodeWithTag("export-save").assertIsEnabled().performClick()

        assertEquals("/v/Weekly.mp4", shown)
        assertEquals(1, saved)
    }

    @Test
    fun `a failed export has no show in folder`() = runComposeUiTest {
        setContent { ExportSection("t", "Weekly", {}, ExportState.Finished(ExportMessages.CANCELLED), null, {}, {}, {}) }

        onNodeWithTag("export-message").assertTextEquals(ExportMessages.CANCELLED)
        onAllNodesWithTag("export-show").assertCountEquals(0)
    }
}
