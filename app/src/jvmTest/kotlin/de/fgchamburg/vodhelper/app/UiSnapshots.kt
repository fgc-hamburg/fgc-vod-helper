package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.accounts.AccountAction
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.download.DiskCheck
import de.fgchamburg.vodhelper.core.download.DownloadMessages
import de.fgchamburg.vodhelper.core.download.DownloadProgress
import de.fgchamburg.vodhelper.core.download.DownloadStatus
import de.fgchamburg.vodhelper.core.download.LiveDownload
import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.LoadResult
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.details.MatchDetailsEdits
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectMessages
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.startgg.StartggConnectState
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsChecker
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.twitch.TwitchMessages
import de.fgchamburg.vodhelper.core.twitch.TwitchSignInState
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateState
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.youtube.UploadMessages
import de.fgchamburg.vodhelper.core.youtube.UploadProgress
import de.fgchamburg.vodhelper.core.youtube.UploadProtocol
import de.fgchamburg.vodhelper.core.youtube.YoutubeMessages
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignInState
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.vods.VodLabels
import de.fgchamburg.vodhelper.core.vods.VodMarks
import de.fgchamburg.vodhelper.core.vods.VodMessages
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelinePoint
import java.awt.Color
import java.awt.image.BufferedImage
import de.fgchamburg.vodhelper.core.marking.CutPoints
import de.fgchamburg.vodhelper.core.marking.MarkState
import de.fgchamburg.vodhelper.core.marking.Marking
import java.io.File
import java.time.ZoneId
import java.nio.file.Path
import javax.imageio.ImageIO
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportNames
import de.fgchamburg.vodhelper.core.export.ExportProgress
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

    /** [height]: taller than the window for screens whose point is further down than the window shows. */
    private fun snapshot(outDir: File, name: String, thumbnails: Int = 0, height: Int = 720, content: @Composable () -> Unit) {
        runDesktopComposeUiTest(width = 1024, height = maxOf(768, height)) {
            setContent {
                Box(Modifier.size(1100.dp, height.dp)) { AppTheme(content) }
            }
            // Thumbnails load in the background; wait until [thumbnails] of them are on screen.
            val isThumbnail = SemanticsMatcher("is a thumbnail") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("thumbnail-") == true }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(isThumbnail, useUnmergedTree = true).fetchSemanticsNodes().size >= thumbnails }
            val image = onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage()
            ImageIO.write(image, "png", File(outDir, name))
        }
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
                StartggSet("1", sf6.copy(round = "Winners Semi-Final", player1 = "Kestrel", player2 = "Mochi", characters1 = "Ryu", characters2 = "JP/Juri")),
                StartggSet("2", sf6.copy(round = "Winners Semi-Final", player1 = "Brasa", player2 = "Nordwind")),
                StartggSet("3", sf6.copy(round = "Losers Semi-Final", player1 = "Mochi", player2 = "Lotte", characters1 = "Juri", characters2 = "Cammy")),
                StartggSet("4", sf6.copy(round = "Winners Final", player1 = "Kestrel", player2 = "Brasa", characters1 = "Ryu", characters2 = "")),
                StartggSet("5", sf6.copy(round = "Losers Final", player1 = "Brasa", player2 = "Mochi", characters1 = "Marisa", characters2 = "Juri")),
                StartggSet("6", sf6.copy(round = "Grand Final", player1 = "Kestrel", player2 = "Brasa", characters1 = "Ryu/Ken", characters2 = "Marisa")),
            ),
        )
        fun eventProject(event: StartggEvent?, link: String, error: String?) =
            @Composable {
                ProjectScreen(project.copy(startggEvent = event), projectFolder, SaveState.Saved, {}, none2) {
                    StartggEventSection(event, link, {}, loading = false, error = error, onLoad = {})
                }
            }
        snapshot(outDir, "30-project-link-event.png", content = eventProject(null, "$eventUrl/overview", null))
        snapshot(outDir, "31-project-event-loaded.png", content = eventProject(event, eventUrl, null))
        snapshot(
            outDir,
            "32-project-event-not-a-link.png",
            content = eventProject(null, "start.gg/tournament/hamburg-weekly-13/details", StartggMessages.NOT_AN_EVENT_LINK),
        )

        renderVodScreens(outDir, projectFolder)
        renderDownloadScreens(outDir, projectFolder)
        renderEditorScreens(outDir, projectFolder)
    }

    /** Colour bars, one hue per VOD: a stand-in for Twitch thumbnails, made in code. */
    private val colourBars = ThumbnailLoader { url ->
        val hue = url.takeLast(2).toInt() * 0.37f
        val image = BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 320) {
            val color = Color.HSBtoRGB(hue + (x / 40) * 0.125f, 0.55f, 0.85f)
            for (y in 0 until 180) image.setRGB(x, y, if (y > 140) Color.HSBtoRGB(hue, 0.3f, 0.25f) else color)
        }
        image.toComposeImageBitmap()
    }

    private fun renderVodScreens(outDir: File, projectFolder: String) {
        val labels = VodLabels(ZoneId.of("Europe/Berlin"))
        val now = 1_794_733_201L // Sun 15 Nov 2026, 10:00 in Hamburg
        val part1 = Vod("2301", "Hamburg Weekly #13 – SF6 pools", "2026-11-14T13:00:05Z", 9_131_000, "https://t/2301")
        val part2 = Vod("2302", "Hamburg Weekly #13 – Top 8 (stream restarted)", "2026-11-14T15:41:12Z", 7_503_000, "https://t/2302")
        val lastWeek = Vod("2290", "Hamburg Weekly #12", "2026-11-08T13:02:44Z", 21_600_000, "https://t/2290")
        val older = Vod("2271", "Tekken 8 casuals", "2026-11-03T18:30:00Z", 5_400_000, "https://t/2271")
        val listed = listOf(part2, part1, lastWeek, older).map { labels.row(it, 7, now) }
        val picked = setOf(part1.id, part2.id)
        val project = Project(name = "Hamburg Weekly #13", vods = listOf(part1, part2))
        val pickedRows = project.vods.map { labels.row(it, 7, now) }

        snapshot(outDir, "23-pick-vods.png", thumbnails = 4) {
            VodPickerScreen(VodPickerContent.Ready(listed), picked, colourBars, {}, {}, {}, {})
        }
        snapshot(outDir, "24-project-with-vods.png", thumbnails = 2) {
            ProjectScreen(project, projectFolder, SaveState.Saved, {}, {}, vods = pickedRows, thumbnails = colourBars)
        }
        snapshot(outDir, "25-remove-vod-warning.png", thumbnails = 4) {
            VodPickerScreen(
                VodPickerContent.Ready(listed), setOf(part1.id), colourBars, {}, {}, {}, {},
                removals = listOf(VodMarks(part2, 5)),
            )
        }
        snapshot(outDir, "26-pick-vods-offline.png") {
            VodPickerScreen(VodPickerContent.Failed(VodMessages.OFFLINE), picked, colourBars, {}, {}, {}, {})
        }
        snapshot(outDir, "27-settings-retention.png") {
            SettingsScreen(info, all, realOrFakeReport(), { _, _ -> }, {}, retentionDays = 14)
        }
    }

    private fun renderDownloadScreens(outDir: File, projectFolder: String) {
        val labels = VodLabels(ZoneId.of("Europe/Berlin"))
        val now = 1_794_733_201L // Sun 15 Nov 2026, 10:00 in Hamburg
        val part1 = Vod("2301", "Hamburg Weekly #13 – SF6 pools", "2026-11-14T13:00:05Z", 9_131_000, "https://t/2301")
        val part2 = Vod("2302", "Hamburg Weekly #13 – Top 8 (stream restarted)", "2026-11-14T15:41:12Z", 7_503_000, "https://t/2302")
        val part3 = Vod("2303", "Hamburg Weekly #13 – Top 8 (part 2)", "2026-11-14T18:02:40Z", 3_912_000, "https://t/2303")

        fun downloadsProject(
            vods: List<Vod>,
            live: Map<String, LiveDownload> = emptyMap(),
            downloadAll: Boolean = false,
            closeHint: Boolean = false,
            diskWarning: String? = null,
        ) = @Composable {
            val project = Project(name = "Hamburg Weekly #13", vods = vods)
            ProjectScreen(
                project, projectFolder, SaveState.Saved, {}, {},
                vods = vods.map { labels.row(it, 7, now) },
                thumbnails = colourBars,
                downloads = vods.associate { it.id to DownloadStatus.of(it, live[it.id]) },
                onDownloadAll = if (downloadAll) ({}) else null,
                showCloseHint = closeHint,
                diskWarning = diskWarning,
            )
        }

        val media = MediaInfo(9_131_000, VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"), AudioSettings("aac", 48_000, 2))
        snapshot(
            outDir, "50-project-downloading.png", thumbnails = 3, height = DOWNLOADS_HEIGHT,
            content = downloadsProject(
                listOf(
                    part1.copy(download = DownloadState.DONE, localFile = "vods/2301.mp4", media = media),
                    part2.copy(download = DownloadState.DOWNLOADING),
                    part3.copy(download = DownloadState.DOWNLOADING),
                ),
                live = mapOf(
                    part2.id to LiveDownload.Running(DownloadProgress(1_271_000_000, 3_126_000_000, 12_582_912, 154)),
                    part3.id to LiveDownload.Waiting,
                ),
                closeHint = true,
            ),
        )
        snapshot(
            outDir, "51-project-download-problems.png", thumbnails = 3, height = DOWNLOADS_HEIGHT,
            content = downloadsProject(
                listOf(
                    part1.copy(download = DownloadState.PAUSED),
                    part2.copy(download = DownloadState.EXPIRED),
                    part3.copy(download = DownloadState.FAILED),
                ),
                live = mapOf(
                    part3.id to LiveDownload.Problem(ToolMessages.downloadFailed("Unable to extract video info", "please report this issue on")),
                ),
                downloadAll = true,
            ),
        )
        snapshot(
            outDir, "52-disk-space-warning.png", thumbnails = 3, height = DOWNLOADS_HEIGHT,
            content = downloadsProject(
                listOf(part1, part2, part3),
                downloadAll = true,
                diskWarning = DownloadMessages.diskWarning(DiskCheck.NotEnough(43_500_000_000, 12_300_000_000)),
            ),
        )
    }

    /** A video picture made in code: eight colour bars over a dark band, the size of a 720p stream. */
    private fun colourBarsFrame(): ImageBitmap {
        val image = BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 1280) {
            val bar = Color.HSBtoRGB(x / 160 / 8f, 0.6f, 0.85f)
            for (y in 0 until 720) image.setRGB(x, y, if (y >= 600) Color.HSBtoRGB(0f, 0f, 0.15f) else bar)
        }
        return image.toComposeImageBitmap()
    }

    private fun renderEditorScreens(outDir: File, projectFolder: String) {
        val labels = VodLabels(ZoneId.of("Europe/Berlin"))
        val now = 1_794_733_201L // Sun 15 Nov 2026, 10:00 in Hamburg
        fun downloaded(vod: Vod) = vod.copy(
            download = DownloadState.DONE,
            localFile = "vods/${vod.id}.mp4",
            media = MediaInfo(vod.lengthMillis, VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"), AudioSettings("aac", 48_000, 2)),
        )
        val part1 = downloaded(Vod("2301", "Hamburg Weekly #13 – SF6 pools", "2026-11-14T13:00:05Z", 9_131_000, "https://t/2301"))
        val part2 = downloaded(Vod("2302", "Hamburg Weekly #13 – Top 8 (stream restarted)", "2026-11-14T15:41:12Z", 7_503_000, "https://t/2302"))
        val part3 = downloaded(Vod("2303", "Hamburg Weekly #13 – Top 8 (part 2)", "2026-11-14T18:02:40Z", 3_912_000, "https://t/2303"))
        val timeline = Timeline.of(listOf(part1, part2, part3))!!
        val frame = colourBarsFrame()

        fun editor(state: PlaybackState) = @Composable {
            EditorScreen("Hamburg Weekly #13", timeline, state, frame, {}, {}, {}, {}, {}, {})
        }
        snapshot(outDir, "60-editor.png", content = editor(PlaybackState(timeline.globalOf(TimelinePoint(1, 1_234_567)), playing = false)))
        snapshot(outDir, "61-editor-playing.png", content = editor(PlaybackState(timeline.globalOf(TimelinePoint(2, 61_000)), playing = true)))

        // Twitch puts a keyframe every 2 s.
        val marking = Marking(timeline, timeline.vods.map { vod -> CutPoints(vod.durationMillis, (0..vod.durationMillis / 2_000).map { it * 2_000_000 }) })
        fun at(vod: Int, millis: Long) = timeline.globalOf(TimelinePoint(vod, millis))
        fun marked(vararg spans: Pair<Long, Long>) = spans.fold(MarkState(emptyList())) { state, (start, end) ->
            marking.markEnd(marking.markStart(state, start), end)
        }
        val four = marked(
            at(0, 1_803_400) to at(0, 2_391_900),
            at(0, 2_655_100) to at(0, 3_402_500),
            at(0, 7_950_000) to at(0, 8_871_300),
            at(1, 412_700) to at(1, 1_530_200),
        )
        fun marks(state: MarkState, position: Long) = @Composable {
            EditorScreen(
                "Hamburg Weekly #13", timeline, PlaybackState(position), frame, {}, {}, {}, {}, {}, {},
                blocks = marking.blocks(state.matches), pendingStart = state.pendingStart, markMessage = state.message, canUndo = state.canUndo,
            )
        }
        snapshot(outDir, "70-editor-matches.png", content = marks(four, at(0, 3_000_000)))
        val started = marking.markStart(four, at(1, 3_605_300))
        snapshot(outDir, "71-editor-start-set.png", content = marks(started, at(1, 3_605_300)))
        val across = marking.markEnd(marking.markStart(four, at(1, 7_400_100)), at(2, 95_000))
        snapshot(outDir, "72-editor-refused.png", content = marks(across, at(2, 95_000)))

        val sf6 = MatchDetails(game = "Street Fighter 6")
        val event = StartggEvent(
            url = "https://www.start.gg/tournament/hamburg-weekly-13/event/street-fighter-6",
            name = "Hamburg Weekly #13 – Street Fighter 6",
            sets = listOf(
                StartggSet("1", sf6.copy(round = "Winners Semi-Final", player1 = "Kestrel", player2 = "Mochi", characters1 = "Ryu", characters2 = "Juri")),
                StartggSet("2", sf6.copy(round = "Winners Semi-Final", player1 = "Brasa", player2 = "Nordwind", characters1 = "Luke", characters2 = "Kimberly")),
                StartggSet("3", sf6.copy(round = "Losers Semi-Final", player1 = "Mochi", player2 = "Lotte", characters1 = "Juri", characters2 = "Chun-Li")),
                StartggSet("4", sf6.copy(round = "Winners Final", player1 = "Kestrel", player2 = "Brasa")),
                StartggSet("5", sf6.copy(round = "Losers Final", player1 = "Brasa", player2 = "Mochi", characters1 = "Luke", characters2 = "Juri/Jamie")),
                StartggSet("6", sf6.copy(round = "Grand Final", player1 = "Kestrel", player2 = "Brasa", characters1 = "Ryu/Ken", characters2 = "Akuma")),
            ),
            characters = listOf("Akuma", "Chun-Li", "Jamie", "Juri", "Ken", "Kimberly", "Luke", "Ryu"),
        )
        val detailed = four.copy(
            matches = four.matches.mapIndexed { i, match ->
                when (i) {
                    0 -> MatchDetailsEdits.picked(match, event.sets[0])
                    1 -> MatchDetailsEdits.picked(match, event.sets[1])
                    2 -> MatchDetailsEdits.picked(match, event.sets[3])
                    else -> match
                }
            },
        )
        snapshot(outDir, "80-editor-match-details.png", height = DETAILS_HEIGHT) {
            EditorScreen(
                "Hamburg Weekly #13", timeline, PlaybackState(at(0, 3_000_000)), frame, {}, {}, {}, {}, {}, {},
                blocks = marking.blocks(detailed.matches), canUndo = true, matches = detailed.matches,
            )
        }
        fun details(state: MarkState, index: Int, query: String) = @Composable {
            EditorScreen(
                "Hamburg Weekly #13", timeline, PlaybackState(at(0, 3_000_000)), frame, {}, {}, {}, {}, {}, {},
                blocks = marking.blocks(state.matches), canUndo = true, matches = state.matches,
                detailsPanel = { modifier ->
                    MatchDetailsPanel(index + 1, index, state.matches[index], state.matches, event, query, {}, {}, { _, _ -> }, {}, modifier)
                },
            )
        }
        snapshot(outDir, "81-editor-pick-match.png", height = DETAILS_HEIGHT, content = details(detailed, 2, "winners"))
        val typing = detailed.copy(
            matches = detailed.matches.mapIndexed { i, match ->
                if (i != 3) match
                else MatchDetailsEdits.typed(MatchDetailsEdits.typed(match, MatchField.PLAYER1, "Alice"), MatchField.CHARACTERS1, "Ju")
            },
        )
        snapshot(outDir, "82-editor-character-suggestions.png", height = DETAILS_HEIGHT, content = details(typing, 3, ""))

        // The description section as it sits on the project screen, under the start.gg event.
        val header = "Hamburg Weekly #13 – Street Fighter 6\nBrackets and results: https://www.start.gg/tournament/hamburg-weekly-13\n" +
            "Thanks to everyone who came out!"
        fun description(state: MarkState, header: String) = @Composable {
            val p = Project(name = "Hamburg Weekly #13", vods = listOf(part1, part2, part3), matches = state.matches, descriptionHeader = header)
            // The theme's surface stretches its child; the Box lets the section keep the project screen's width.
            Box {
                Column(Modifier.padding(24.dp).width(640.dp)) {
                    DescriptionSection(p.descriptionHeader, DescriptionBuilder.build(p), {}, { true })
                }
            }
        }
        val six = marked(
            at(0, 1_803_400) to at(0, 2_391_900),
            at(0, 2_655_100) to at(0, 3_402_500),
            at(0, 7_950_000) to at(0, 8_871_300),
            at(1, 412_700) to at(1, 1_530_200),
            at(1, 2_000_000) to at(1, 3_900_000),
            at(2, 120_000) to at(2, 1_500_000),
        ).let { state ->
            val sets = listOf(0, 1, 3, 2, 4, 5)
            state.copy(matches = state.matches.mapIndexed { i, match -> MatchDetailsEdits.picked(match, event.sets[sets[i]]) })
        }
        snapshot(outDir, "90-project-description.png", height = DESCRIPTION_HEIGHT, content = description(six, header))
        val tooShort = marked(at(0, 1_803_400) to at(0, 2_391_900), at(0, 2_400_000) to at(0, 2_407_000)).let { state ->
            state.copy(matches = state.matches.mapIndexed { i, match -> MatchDetailsEdits.picked(match, event.sets[i]) })
        }
        snapshot(outDir, "91-project-description-warnings.png", content = description(tooShort, header))

        // The export section as it sits on the project screen, under the description.
        fun exportSection(title: String, state: ExportState, blocked: String? = null) = @Composable {
            Box {
                Column(Modifier.padding(24.dp).width(640.dp)) {
                    ExportSection(title, "Hamburg Weekly #13", {}, state, blocked, {}, {}, {})
                }
            }
        }
        val exportTitle = "Hamburg Weekly #13 – Street Fighter 6"
        val exported = Project(name = "Hamburg Weekly #13", vods = listOf(part1, part2, part3), matches = six.matches)
        val exportedLength = DescriptionBuilder.build(exported).chapters.sumOf { it.lengthMillis }
        snapshot(outDir, "100-export-ready.png", content = exportSection("", ExportState.Idle))
        snapshot(outDir, "101-export-running.png", content = exportSection(exportTitle, ExportState.Running(ExportProgress.Cutting(3, 6, 0.42))))
        snapshot(
            outDir, "102-export-done.png",
            content = exportSection(
                exportTitle,
                ExportState.Finished(
                    ExportMessages.done("${ExportNames.fileBase(exportTitle)}.mp4", exportedLength, six.matches.size),
                    note = ExportMessages.reencoded(listOf(2)),
                    video = "/Users/fgc/Videos/Hamburg Weekly #13 – Street Fighter 6.mp4",
                ),
            ),
        )
        snapshot(outDir, "103-export-not-ready.png", content = exportSection("", ExportState.Idle, ExportMessages.NOT_DOWNLOADED))
        snapshot(
            outDir, "104-export-failed.png",
            content = exportSection(exportTitle, ExportState.Finished(ExportMessages.wrongLength(exportedLength - 4_000, exportedLength), error = true)),
        )

        // The same section with uploading to YouTube offered.
        fun uploadSection(state: ExportState, visibility: Visibility = Visibility.PRIVATE, uploadBlocked: String? = null) = @Composable {
            Box {
                Column(Modifier.padding(24.dp).width(640.dp)) {
                    ExportSection(
                        exportTitle, "Hamburg Weekly #13", {}, state, null, {}, {}, {},
                        visibility = visibility, onUpload = {}, uploadBlocked = uploadBlocked,
                    )
                }
            }
        }
        val exportedVideo = "/Users/fgc/Videos/Hamburg Weekly #13 – Street Fighter 6.mp4"
        snapshot(outDir, "110-upload-ready.png", content = uploadSection(ExportState.Idle))
        snapshot(outDir, "111-upload-connect-first.png", content = uploadSection(ExportState.Finished(UploadMessages.CONNECT_FIRST)))
        snapshot(outDir, "112-uploading.png", content = uploadSection(ExportState.Uploading(UploadProgress(3_435_973_837, 10_522_669_876))))
        snapshot(
            outDir, "113-uploaded.png",
            content = uploadSection(
                ExportState.Finished(
                    UploadMessages.done(exportTitle, Visibility.PRIVATE),
                    studioUrl = UploadProtocol.studioUrl("dQw4w9WgXcQ"),
                    video = exportedVideo,
                ),
            ),
        )
        snapshot(
            outDir, "114-upload-quota.png",
            content = uploadSection(ExportState.Finished(UploadMessages.QUOTA_EXCEEDED, error = true, resumable = true, video = exportedVideo)),
        )
        snapshot(
            outDir, "115-upload-not-finished.png",
            content = uploadSection(ExportState.Finished(UploadMessages.notFinished(exportTitle), resumable = true, video = exportedVideo)),
        )
        snapshot(outDir, "116-upload-not-available.png", content = uploadSection(ExportState.Idle, uploadBlocked = UploadMessages.NOT_AVAILABLE))

        fun editorProject(vods: List<Vod>, live: Map<String, LiveDownload> = emptyMap()) = @Composable {
            ProjectScreen(
                Project(name = "Hamburg Weekly #13", vods = vods), projectFolder, SaveState.Saved, {}, {},
                vods = vods.map { labels.row(it, 7, now) },
                thumbnails = colourBars,
                downloads = vods.associate { it.id to DownloadStatus.of(it, live[it.id]) },
                showCloseHint = vods.any { it.download == DownloadState.DOWNLOADING },
                editorReady = Timeline.of(vods) != null,
            )
        }
        snapshot(
            outDir, "62-project-open-editor.png", thumbnails = 3, height = DOWNLOADS_HEIGHT,
            content = editorProject(listOf(part1, part2, part3)),
        )
        val stillDownloading = part3.copy(download = DownloadState.DOWNLOADING, localFile = null, media = null)
        snapshot(
            outDir, "63-project-editor-waiting.png", thumbnails = 3, height = DOWNLOADS_HEIGHT,
            content = editorProject(
                listOf(part1, part2, stillDownloading),
                live = mapOf(part3.id to LiveDownload.Running(DownloadProgress(1_271_000_000, 1_630_000_000, 12_582_912, 29))),
            ),
        )
    }

    private companion object {
        // Three VODs with their download rows, plus the buttons under them.
        const val DOWNLOADS_HEIGHT = 1000

        // Four matches with names and a Missing tag, or every details field, without scrolling.
        const val DETAILS_HEIGHT = 1100

        // A three-line header and six chapters, with the Copy button.
        const val DESCRIPTION_HEIGHT = 820
    }
}
