package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {
    private val info = AppInfo.from(version = "1.2.3")
    private val statuses = AccountKind.entries.associateWith<AccountKind, AccountStatus> { AccountStatus.NotConnected }

    private fun readyStatuses(): Map<VideoTool, ToolStatus> = mapOf(
        VideoTool.FFMPEG to ToolStatus.Ready("8.1.2"),
        VideoTool.FFPROBE to ToolStatus.Ready("8.1.2"),
        VideoTool.YT_DLP to ToolStatus.Ready("2026.10.26"),
        VideoTool.VLC to ToolStatus.Ready("3.0.24"),
    )

    @Test
    fun `shows accounts and video tools`() = runComposeUiTest {
        setContent { SettingsScreen(info, statuses, VideoToolsReport(readyStatuses()), { _, _ -> }, {}) }

        onNodeWithText("Settings").assertExists()
        onNodeWithText("Accounts").assertExists()
        onNodeWithText("Twitch").assertExists()
        onNodeWithText("Video tools").assertExists()
        onNodeWithText("Version 1.2.3").assertExists()
    }

    @Test
    fun `back calls back`() = runComposeUiTest {
        var calls = 0
        setContent { SettingsScreen(info, statuses, null, { _, _ -> }, { calls++ }) }

        onNodeWithText("Back").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun `shows the twitch retention and choosing one calls back`() = runComposeUiTest {
        val chosen = mutableListOf<Int>()
        setContent { SettingsScreen(info, statuses, null, { _, _ -> }, {}, retentionDays = 14, onRetentionChange = { chosen += it }) }

        onNodeWithText("How long Twitch keeps past broadcasts").assertExists()
        onNode(isSelectable() and hasText("14 days (Twitch Affiliates)")).assertIsSelected()
        onNode(isSelectable() and hasText("7 days (most channels)")).assertIsNotSelected()
        onNodeWithText("60 days (Twitch Partners, or with Turbo or Prime)").performClick()
        assertEquals(listOf(60), chosen)
    }

    @Test
    fun `shows checking while tools are checked`() = runComposeUiTest {
        setContent { SettingsScreen(info, statuses, null, { _, _ -> }, {}) }

        onNodeWithText("Checking video tools…").assertExists()
    }

    @Test
    fun `shows video tool versions`() = runComposeUiTest {
        setContent { SettingsScreen(info, statuses, VideoToolsReport(readyStatuses()), { _, _ -> }, {}) }

        onNodeWithText("Video tools").assertExists()
        onNodeWithText("ffmpeg").assertExists()
        onNodeWithText("yt-dlp").assertExists()
        onNodeWithText("VLC engine").assertExists()
        onNodeWithText("2026.10.26").assertExists()
        onNodeWithText("3.0.24").assertExists()
    }

    @Test
    fun `shows a missing tool`() = runComposeUiTest {
        val report = VideoToolsReport(readyStatuses() + (VideoTool.FFMPEG to ToolStatus.Missing("/x/ffmpeg")))
        setContent { SettingsScreen(info, statuses, report, { _, _ -> }, {}) }

        onNodeWithText("Missing. Reinstall the app to fix this.").assertExists()
    }

    @Test
    fun `shows the check for update button`() = runComposeUiTest {
        var calls = 0
        setContent {
            SettingsScreen(info, statuses, VideoToolsReport(readyStatuses()), { _, _ -> }, {}, onCheckForUpdate = { calls++ })
        }

        onNodeWithText("2026.10.26").assertExists()
        onNodeWithText("Check for update").assertIsEnabled().performClick()
        assertEquals(1, calls)
    }

    @Test
    fun `no update button where updating isn't possible`() = runComposeUiTest {
        setContent { SettingsScreen(info, statuses, VideoToolsReport(readyStatuses()), { _, _ -> }, {}) }

        onAllNodesWithText("Check for update").assertCountEquals(0)
    }

    @Test
    fun `shows update progress and result`() = runComposeUiTest {
        var state: YtDlpUpdateState by mutableStateOf(YtDlpUpdateState.Working)
        setContent {
            SettingsScreen(info, statuses, VideoToolsReport(readyStatuses()), { _, _ -> }, {}, state, onCheckForUpdate = {})
        }

        onNodeWithText("Looking for a newer yt-dlp…").assertExists()
        onNodeWithText("Check for update").assertIsNotEnabled()

        state = YtDlpUpdateState.Done(YtDlpUpdateResult.Failed("couldn't reach GitHub: timed out"))
        onNodeWithText("Couldn't update yt-dlp (couldn't reach GitHub: timed out). The current version still works.").assertExists()
        onNodeWithText("Check for update").assertIsEnabled()

        state = YtDlpUpdateState.Done(YtDlpUpdateResult.Updated("2026.11.23"))
        onNodeWithText("Updated yt-dlp to 2026.11.23. Downloads use the new version now.").assertExists()
    }
}
