package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.accounts.AccountAction
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.project.LoadResult
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectMessages
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.startgg.StartggConnectState
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsChecker
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.twitch.TwitchMessages
import de.fgchamburg.vodhelper.core.twitch.TwitchSignInState
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateState
import de.fgchamburg.vodhelper.core.youtube.YoutubeMessages
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignInState
import java.io.File
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test

/** Renders the screens to PNGs for PR descriptions. Only runs when `ui.snapshots.dir` is set (make ui-snapshots). */
@OptIn(ExperimentalTestApi::class)
class UiSnapshots {
    private val info = AppInfo.from(version = "1.0.0")

    private val pinned = mapOf(
        VideoTool.FFMPEG to ToolStatus.Ready("8.1.2"),
        VideoTool.FFPROBE to ToolStatus.Ready("8.1.2"),
        VideoTool.YT_DLP to ToolStatus.Ready("2026.10.26"),
        VideoTool.VLC to ToolStatus.Ready("3.0.24"),
    )

    private fun realOrFakeReport(): VideoToolsReport {
        val dir = System.getProperty("videotools.dir") ?: return VideoToolsReport(pinned)
        return VideoToolsChecker(VideoToolsLayout(Path.of(dir), HostOs.current()!!)).check()
    }

    private val none = AccountKind.entries.associateWith<AccountKind, AccountStatus> { AccountStatus.NotConnected }
    private val ready = none + mapOf(
        AccountKind.TWITCH to AccountStatus.Connected("fgchamburg"),
        AccountKind.STARTGG to AccountStatus.Connected("FGC Hamburg"),
    )
    private val all = ready + (AccountKind.YOUTUBE to AccountStatus.Connected("FGC Hamburg"))
    private val missingStartgg = ready + (AccountKind.STARTGG to AccountStatus.NotConnected)

    private fun snapshot(outDir: File, name: String, content: @Composable () -> Unit) = runComposeUiTest {
        setContent {
            Box(Modifier.size(1100.dp, 720.dp)) { AppTheme(content) }
        }
        val image = onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage()
        ImageIO.write(image, "png", File(outDir, name))
    }

    @Test
    fun `render setup and settings screens`() {
        val outDir = System.getProperty("ui.snapshots.dir")?.let(::File) ?: return
        outDir.mkdirs()
        val noAction: (AccountKind, AccountAction) -> Unit = { _, _ -> }

        val none2: () -> Unit = {}
        val recent = listOf(
            RecentProject("/Users/fgc/Videos/FGC/Hamburg Weekly #12", "Hamburg Weekly #12"),
            RecentProject("/Users/fgc/Videos/FGC/Hamburg Weekly #11", "Hamburg Weekly #11"),
        )
        val project = Project(name = "Hamburg Weekly #13")
        val projectFolder = "/Users/fgc/Videos/FGC/Hamburg Weekly #13"

        snapshot(outDir, "01-home-recent-projects.png") {
            HomeScreen(info, ready, recent, none2, {}, {}, none2, notice = null)
        }
        snapshot(outDir, "02-new-project.png") {
            NewProjectScreen("Hamburg Weekly #13", "/Users/fgc/Videos/FGC", null, {}, none2, none2, none2)
        }
        snapshot(outDir, "03-project.png") { ProjectScreen(project, projectFolder, SaveState.Saved, {}, none2) }
        snapshot(outDir, "04-project-save-failed.png") {
            ProjectScreen(project, projectFolder, SaveState.Failed("The disk is full"), {}, none2)
        }
        snapshot(outDir, "05-home-cannot-open.png") {
            HomeScreen(
                info, ready, recent, none2, {}, {}, none2,
                notice = ProjectMessages.cannotOpen("Hamburg Weekly #12", LoadResult.Missing),
            )
        }
        snapshot(outDir, "06-setup-first-launch.png") { SetupScreen(none, noAction, {}) }
        snapshot(outDir, "07-setup-ready.png") { SetupScreen(ready, noAction, {}) }
        val twitchUri = "https://www.twitch.tv/activate?device-code=ABCDEFGH"
        snapshot(outDir, "12-twitch-code.png") {
            SetupScreen(none, noAction, {})
            TwitchConnectDialog(TwitchSignInState.WaitingForApproval("ABCDEFGH", twitchUri), {}, {}, {})
        }
        snapshot(outDir, "13-twitch-connected.png") {
            SetupScreen(none, noAction, {})
            TwitchConnectDialog(TwitchSignInState.Connected("FGCHamburg"), {}, {}, {})
        }
        snapshot(outDir, "14-setup-twitch-reconnect.png") {
            SetupScreen(
                none + mapOf(
                    AccountKind.TWITCH to AccountStatus.NeedsReconnect("FGCHamburg"),
                    AccountKind.STARTGG to AccountStatus.Connected("FGC Hamburg"),
                ),
                noAction,
                {},
            )
        }
        snapshot(outDir, "15-twitch-code-expired.png") {
            SetupScreen(none, noAction, {})
            TwitchConnectDialog(TwitchSignInState.Failed(TwitchMessages.CODE_EXPIRED), {}, {}, {})
        }
        snapshot(outDir, "16-startgg-token.png") {
            SetupScreen(none, noAction, {})
            StartggConnectDialog(StartggConnectState.Entering(), "", {}, {}, {}, {})
        }
        snapshot(outDir, "17-startgg-rejected.png") {
            SetupScreen(none, noAction, {})
            StartggConnectDialog(StartggConnectState.Entering(StartggMessages.REJECTED), "0123456789abcdef", {}, {}, {}, {})
        }
        snapshot(outDir, "18-startgg-connected.png") {
            SetupScreen(none, noAction, {})
            StartggConnectDialog(StartggConnectState.Connected("FGC Hamburg"), "0123456789abcdef", {}, {}, {}, {})
        }
        snapshot(outDir, "19-setup-startgg-reconnect.png") {
            SetupScreen(
                none + mapOf(
                    AccountKind.TWITCH to AccountStatus.Connected("fgchamburg"),
                    AccountKind.STARTGG to AccountStatus.NeedsReconnect("FGC Hamburg"),
                ),
                noAction,
                {},
            )
        }
        snapshot(outDir, "40-youtube-waiting.png") {
            SetupScreen(none, noAction, {})
            YoutubeConnectDialog(YoutubeSignInState.WaitingForBrowser("https://accounts.google.com/"), {}, {}, {})
        }
        snapshot(outDir, "41-youtube-connected.png") {
            SetupScreen(none, noAction, {})
            YoutubeConnectDialog(YoutubeSignInState.Connected("FGC Hamburg"), {}, {}, {})
        }
        snapshot(outDir, "42-setup-youtube-reconnect.png") {
            SetupScreen(ready + (AccountKind.YOUTUBE to AccountStatus.NeedsReconnect("FGC Hamburg")), noAction, {})
        }
        snapshot(outDir, "43-youtube-no-channel.png") {
            SetupScreen(none, noAction, {})
            YoutubeConnectDialog(
                YoutubeSignInState.Failed(YoutubeMessages.failed(YoutubeMessages.NO_CHANNEL)), {}, {}, {},
            )
        }
        snapshot(outDir, "44-setup-youtube-connected.png") { SetupScreen(all, noAction, {}) }
        snapshot(outDir, "09-home-missing-account.png") {
            HomeScreen(info, missingStartgg, emptyList(), none2, {}, {}, none2, notice = null)
        }
        snapshot(outDir, "10-settings.png") { SettingsScreen(info, all, realOrFakeReport(), noAction, {}, onCheckForUpdate = none2) }
        snapshot(outDir, "11-home-no-projects.png") {
            HomeScreen(info, ready, emptyList(), none2, {}, {}, none2, notice = null)
        }
        snapshot(outDir, "20-settings-checking-update.png") {
            SettingsScreen(info, all, VideoToolsReport(pinned), noAction, {}, YtDlpUpdateState.Working, none2)
        }
        snapshot(outDir, "21-settings-updated.png") {
            val updated = VideoToolsReport(pinned + (VideoTool.YT_DLP to ToolStatus.Ready("2026.11.23")))
            SettingsScreen(info, all, updated, noAction, {}, YtDlpUpdateState.Done(YtDlpUpdateResult.Updated("2026.11.23")), none2)
        }
        snapshot(outDir, "22-settings-update-failed.png") {
            val failed = YtDlpUpdateResult.Failed("couldn't reach GitHub: connection timed out")
            SettingsScreen(info, all, VideoToolsReport(pinned), noAction, {}, YtDlpUpdateState.Done(failed), none2)
        }

        val eventUrl = "https://www.start.gg/tournament/hamburg-weekly-13/event/street-fighter-6"
        val sf6 = MatchDetails(game = "Street Fighter 6")
        val event = StartggEvent(
            url = eventUrl,
            name = "Hamburg Weekly #13 – Street Fighter 6",
            sets = listOf(
                StartggSet("1", sf6.copy(round = "Winners Semi-Final", player1 = "Kestrel", player2 = "Mochi", characters1 = "Ryu", characters2 = "JP, Juri")),
                StartggSet("2", sf6.copy(round = "Winners Semi-Final", player1 = "Brasa", player2 = "Nordwind")),
                StartggSet("3", sf6.copy(round = "Losers Semi-Final", player1 = "Mochi", player2 = "Lotte", characters1 = "Juri", characters2 = "Cammy")),
                StartggSet("4", sf6.copy(round = "Winners Final", player1 = "Kestrel", player2 = "Brasa", characters1 = "Ryu", characters2 = "")),
                StartggSet("5", sf6.copy(round = "Losers Final", player1 = "Brasa", player2 = "Mochi", characters1 = "Marisa", characters2 = "Juri")),
                StartggSet("6", sf6.copy(round = "Grand Final", player1 = "Kestrel", player2 = "Brasa", characters1 = "Ryu, Ken", characters2 = "Marisa")),
            ),
        )
        fun eventProject(event: StartggEvent?, link: String, error: String?) =
            @Composable {
                ProjectScreen(project.copy(startggEvent = event), projectFolder, SaveState.Saved, {}, none2) {
                    StartggEventSection(event, link, {}, loading = false, error = error, onLoad = {})
                }
            }
        snapshot(outDir, "30-project-link-event.png", eventProject(null, "$eventUrl/overview", null))
        snapshot(outDir, "31-project-event-loaded.png", eventProject(event, eventUrl, null))
        snapshot(
            outDir,
            "32-project-event-not-a-link.png",
            eventProject(null, "start.gg/tournament/hamburg-weekly-13/details", StartggMessages.NOT_AN_EVENT_LINK),
        )
    }
}
