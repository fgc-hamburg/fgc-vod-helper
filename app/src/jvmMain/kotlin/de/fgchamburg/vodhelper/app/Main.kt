package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import de.fgchamburg.vodhelper.app.player.LibVlc
import de.fgchamburg.vodhelper.app.player.LibVlcPlayer
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.BuildConfig
import de.fgchamburg.vodhelper.core.accounts.Accounts
import de.fgchamburg.vodhelper.core.accounts.KeyringSecretStore
import de.fgchamburg.vodhelper.core.SystemClock
import de.fgchamburg.vodhelper.core.download.DownloadTools
import de.fgchamburg.vodhelper.core.download.FileStoreDiskSpace
import de.fgchamburg.vodhelper.core.download.KeyframeCache
import de.fgchamburg.vodhelper.core.download.YtDlpVodFetcher
import de.fgchamburg.vodhelper.core.export.ExportTools
import de.fgchamburg.vodhelper.core.export.FfmpegVideoExport
import de.fgchamburg.vodhelper.core.http.JdkHttpClient
import de.fgchamburg.vodhelper.core.project.FileProjectStore
import de.fgchamburg.vodhelper.core.settings.AppDataDir
import de.fgchamburg.vodhelper.core.settings.FileSettingsStore
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.twitch.TwitchAccount
import de.fgchamburg.vodhelper.core.twitch.TwitchAuth
import de.fgchamburg.vodhelper.core.twitch.TokenResult
import de.fgchamburg.vodhelper.core.tools.GitHubYtDlpReleases
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.SystemProcessRunner
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.twitch.TwitchVideos
import de.fgchamburg.vodhelper.core.tools.VideoToolsChecker
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpGate
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateStore
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdater
import de.fgchamburg.vodhelper.core.youtube.YoutubeAccount
import de.fgchamburg.vodhelper.core.youtube.YoutubeAuth
import de.fgchamburg.vodhelper.core.youtube.YoutubeVideoUpload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.time.Duration
import kotlin.system.exitProcess

// yt-dlp updated from Settings lives in the app-data folder; the bundled copy stays as the fallback.
private val ytDlpUpdates = YtDlpUpdateStore(AppDataDir.current().resolve("tools").resolve("yt-dlp"))

private fun checkTools(): VideoToolsReport =
    VideoToolsChecker(VideoToolsLayout.fromSystem()?.withPreferredYtDlp(ytDlpUpdates, BuildConfig.BUNDLED_YT_DLP_VERSION)).check()

/** Asked at every download, so a yt-dlp updated from Settings is used. */
private fun downloadTools(): DownloadTools? {
    val layout = VideoToolsLayout.fromSystem()?.withPreferredYtDlp(ytDlpUpdates, BuildConfig.BUNDLED_YT_DLP_VERSION) ?: return null
    return DownloadTools(
        ytDlp = layout.executable(VideoTool.YT_DLP).toString(),
        ffmpegDir = layout.executable(VideoTool.FFMPEG).parent.toString(),
        ffprobe = layout.executable(VideoTool.FFPROBE).toString(),
    )
}

/** Export always uses the bundled ffmpeg and ffprobe, whose versions are recorded in the project. */
private fun exportTools(): ExportTools? = VideoToolsLayout.fromSystem()?.let {
    ExportTools(it.executable(VideoTool.FFMPEG).toString(), it.executable(VideoTool.FFPROBE).toString())
}

// `make verify-package` checks what the installer ships, so it never looks at an updated copy.
private fun checkBundledTools(): VideoToolsReport = VideoToolsChecker(VideoToolsLayout.fromSystem()).check()

fun main(args: Array<String>) {
    // Handled before any Compose/AWT call so it works without a display.
    if (CHECK_TOOLS_FLAG in args) exitProcess(runCheckTools(checkBundledTools(), checkToolsReportPath(args), ::println))

    val info = AppInfo.fromBuildConfig()
    val http = JdkHttpClient()
    val twitchAuth = if (info.twitchConfigured) TwitchAuth(info.twitchClientId, http, SystemClock) else null
    val youtubeAuth = if (info.youtubeConfigured) {
        YoutubeAuth(info.googleClientId, info.googleClientSecret, http, SystemClock)
    } else {
        null
    }
    val accounts = Accounts.create(info, KeyringSecretStore(), twitchAuth, StartggApi(http), youtubeAuth)
    val channelVideos = accounts.filterIsInstance<TwitchAccount>().firstOrNull()?.let { TwitchVideos(it, http) }
    val youtube = accounts.filterIsInstance<YoutubeAccount>().firstOrNull()
    // Always set: a build without Google keys shows Upload switched off with the reason. Its own HTTP client has a
    // long timeout, because sending one 8 MiB chunk on a slow line takes longer than the default 30 seconds.
    val upload = YoutubeVideoUpload(JdkHttpClient(Duration.ofMinutes(10)), tokens = { force ->
        when {
            youtube == null -> TokenResult.NotConnected
            force -> youtube.forceRefresh()
            else -> youtube.accessToken()
        }
    })
    val thumbnails = HttpThumbnailLoader()
    val settings = FileSettingsStore(AppDataDir.current())
    val projects = FileProjectStore()
    val saves = SaveQueue()
    // Shared by downloads and "Check for update", so an update never replaces the yt-dlp a download runs.
    val ytDlpGate = YtDlpGate()
    val fetcher = YtDlpVodFetcher(tools = ::downloadTools, SystemProcessRunner(), ytDlpGate)
    // Quitting any way (window close, Cmd+Q, exitProcess) first lets queued saves finish.
    Runtime.getRuntime().addShutdownHook(Thread { saves.awaitIdle() })
    application {
        var tools by remember { mutableStateOf<VideoToolsReport?>(null) }
        LaunchedEffect(Unit) { tools = withContext(Dispatchers.IO) { checkTools() } }
        val updateYtDlp: (suspend () -> YtDlpUpdateResult)? = HostOs.current()?.let { os ->
            val updater = YtDlpUpdater(ytDlpUpdates, GitHubYtDlpReleases(), SystemProcessRunner(), os)
            suspend {
                val inUse = (tools?.statuses?.get(VideoTool.YT_DLP) as? ToolStatus.Ready)?.version
                val result = withContext(Dispatchers.IO) {
                    if (!ytDlpGate.tryStartUpdate()) return@withContext YtDlpUpdateResult.Failed(ToolMessages.UPDATE_WHILE_DOWNLOADING)
                    try {
                        updater.update(inUse)
                    } finally {
                        ytDlpGate.endUpdate()
                    }
                }
                // Re-check so Settings (and every later step) sees the copy now in use.
                if (result is YtDlpUpdateResult.Updated) tools = withContext(Dispatchers.IO) { checkTools() }
                result
            }
        }
        Window(
            onCloseRequest = {
                saves.awaitIdle()
                exitApplication()
            },
            title = "${info.name} ${info.version}",
            state = rememberWindowState(size = DpSize(1100.dp, 720.dp)),
        ) {
            AppRoot(
                info, tools, accounts, settings, projects, SystemFolderPicker, saves, SystemBrowserOpener, updateYtDlp,
                channelVideos = channelVideos, thumbnails = thumbnails,
                bringToFront = {
                    // After a browser sign-in, come back from the browser.
                    window.toFront()
                    window.requestFocus()
                },
                fetcher = fetcher,
                diskSpace = FileStoreDiskSpace,
                newPlayer = { LibVlcPlayer(LibVlc.load(VideoToolsLayout.fromSystem() ?: error("the video tools folder isn't set"))) },
                keyframes = { folder, vod ->
                    val project = Path.of(folder)
                    KeyframeCache.readOrBuild(project, vod.vodId, project.resolve(vod.localFile), downloadTools()?.ffprobe, SystemProcessRunner())
                },
                export = FfmpegVideoExport(::exportTools, SystemProcessRunner()),
                upload = upload,
            )
        }
    }
}
