package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportProgress
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.youtube.UploadMessages
import de.fgchamburg.vodhelper.core.youtube.UploadProgress
import de.fgchamburg.vodhelper.core.youtube.UploadProtocol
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

    @Test
    fun `without upload nothing about youtube shows`() = runComposeUiTest {
        setContent { ExportSection("t", "Weekly", {}, ExportState.Idle, null, {}, {}, {}) }

        for (tag in listOf("export-upload", "visibility-private", "upload-note", "upload-blocked")) onAllNodesWithTag(tag).assertCountEquals(0)
    }

    @Test
    fun `upload sits next to save locally and calls back`() = runComposeUiTest {
        var uploads = 0
        setContent { ExportSection("t", "Weekly", {}, ExportState.Idle, null, {}, {}, {}, onUpload = { uploads++ }) }

        onNodeWithTag("export-save").assertIsEnabled()
        onNodeWithTag("export-upload").assertIsEnabled().assertTextEquals(UploadMessages.UPLOAD).performClick()
        onNodeWithTag("upload-note").assertTextEquals(UploadMessages.PRIVATE_NOTE)

        assertEquals(1, uploads)
    }

    @Test
    fun `private is picked by default and the choice calls back`() = runComposeUiTest {
        var picked: Visibility? = null
        setContent { ExportSection("t", "Weekly", {}, ExportState.Idle, null, {}, {}, {}, onVisibilityChange = { picked = it }, onUpload = {}) }

        onNodeWithTag("visibility-private").assertIsSelected()
        onNodeWithTag("visibility-unlisted").assertIsNotSelected()
        onNodeWithTag("visibility-public").assertIsNotSelected()
        onNodeWithTag("visibility-unlisted").performClick()

        assertEquals(Visibility.UNLISTED, picked)
    }

    @Test
    fun `upload is off with the reason`() = runComposeUiTest {
        setContent { ExportSection("t", "Weekly", {}, ExportState.Idle, null, {}, {}, {}, onUpload = {}, uploadBlocked = UploadMessages.NOT_AVAILABLE) }

        onNodeWithTag("export-upload").assertIsNotEnabled()
        onNodeWithTag("export-save").assertIsEnabled()
        onNodeWithTag("upload-blocked").assertTextEquals(UploadMessages.NOT_AVAILABLE)
    }

    @Test
    fun `an upload in progress shows its progress and can be paused`() = runComposeUiTest {
        var paused = 0
        val progress = UploadProgress(3_435_973_837, 10_522_669_876)
        setContent { ExportSection("t", "Weekly", {}, ExportState.Uploading(progress), null, {}, {}, {}, onUpload = {}, onPause = { paused++ }) }

        onNodeWithTag("upload-step").assertTextEquals(UploadMessages.uploading(progress))
        onNodeWithTag("upload-progress").assertExists()
        onAllNodesWithTag("export-save").assertCountEquals(0)
        onAllNodesWithTag("export-upload").assertCountEquals(0)
        onNodeWithTag("visibility-public").assertIsNotEnabled()
        onNodeWithTag("export-title").assertIsNotEnabled()
        onNodeWithTag("upload-pause").performClick()

        assertEquals(1, paused)
    }

    @Test
    fun `an upload before youtube answers says it is starting`() = runComposeUiTest {
        setContent { ExportSection("t", "Weekly", {}, ExportState.Uploading(null), null, {}, {}, {}, onUpload = {}) }

        onNodeWithTag("upload-step").assertTextEquals(UploadMessages.STARTING)
    }

    @Test
    fun `a stopped upload offers resume and discard`() = runComposeUiTest {
        var resumed = 0
        var discarded = 0
        val stopped = ExportState.Finished(UploadMessages.QUOTA_EXCEEDED, error = true, resumable = true, video = "/v/Weekly.mp4")
        setContent {
            ExportSection("t", "Weekly", {}, stopped, null, {}, {}, {}, onUpload = {}, onResume = { resumed++ }, onDiscard = { discarded++ })
        }

        onNodeWithTag("export-message").assertTextEquals(UploadMessages.QUOTA_EXCEEDED)
        onAllNodesWithTag("upload-studio").assertCountEquals(0)
        onNodeWithTag("export-show").assertExists()
        onNodeWithTag("upload-resume").performClick()
        onNodeWithTag("upload-discard").performClick()

        assertEquals(1, resumed)
        assertEquals(1, discarded)
    }

    @Test
    fun `a finished upload links to studio`() = runComposeUiTest {
        var studio: String? = null
        val done = ExportState.Finished(
            UploadMessages.done("Weekly", Visibility.PRIVATE), studioUrl = UploadProtocol.studioUrl("vid1"), video = "/v/Weekly.mp4",
        )
        setContent { ExportSection("t", "Weekly", {}, done, null, {}, {}, {}, onUpload = {}, onOpenStudio = { studio = it }) }

        onAllNodesWithTag("upload-resume").assertCountEquals(0)
        onNodeWithTag("export-show").assertExists()
        onNodeWithTag("upload-studio").assertTextEquals(UploadMessages.OPEN_STUDIO).performClick()

        assertEquals("https://studio.youtube.com/video/vid1/edit", studio)
    }
}
