package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import de.fgchamburg.vodhelper.app.player.EditorSession
import de.fgchamburg.vodhelper.app.player.VideoPlayer
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.SystemClock
import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountAction
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.Accounts
import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.details.MatchDetailsEdits
import de.fgchamburg.vodhelper.core.details.picked
import de.fgchamburg.vodhelper.core.details.typed
import de.fgchamburg.vodhelper.core.download.DiskCheck
import de.fgchamburg.vodhelper.core.download.DiskEstimate
import de.fgchamburg.vodhelper.core.download.DiskSpace
import de.fgchamburg.vodhelper.core.download.DownloadAction
import de.fgchamburg.vodhelper.core.download.DownloadMessages
import de.fgchamburg.vodhelper.core.download.DownloadQueue
import de.fgchamburg.vodhelper.core.download.DownloadStatus
import de.fgchamburg.vodhelper.core.download.VodFetcher
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportNames
import de.fgchamburg.vodhelper.core.export.ExportPlanner
import de.fgchamburg.vodhelper.core.export.ExportProgress
import de.fgchamburg.vodhelper.core.project.ExportRecord
import de.fgchamburg.vodhelper.core.export.ExportRequest
import de.fgchamburg.vodhelper.core.export.ExportResult
import de.fgchamburg.vodhelper.core.export.VideoExport
import de.fgchamburg.vodhelper.core.marking.CutPoints
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.core.marking.MarkState
import de.fgchamburg.vodhelper.core.marking.Marking
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.TimelineVod
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.project.CreateResult
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.LoadResult
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectMessages
import de.fgchamburg.vodhelper.core.project.ProjectSession
import de.fgchamburg.vodhelper.core.project.ProjectStore
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.project.ToolVersion
import de.fgchamburg.vodhelper.core.project.UploadRecord
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.settings.AppSettings
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.settings.RecentProjects
import de.fgchamburg.vodhelper.core.settings.SettingsStore
import de.fgchamburg.vodhelper.core.settings.update
import de.fgchamburg.vodhelper.core.startgg.EventLoad
import de.fgchamburg.vodhelper.core.startgg.StartggAccount
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolUnavailableException
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateState
import de.fgchamburg.vodhelper.core.twitch.ChannelVideos
import de.fgchamburg.vodhelper.core.vods.VodLabels
import de.fgchamburg.vodhelper.core.vods.VodSelection
import de.fgchamburg.vodhelper.core.youtube.UploadMessages
import de.fgchamburg.vodhelper.core.youtube.UploadProtocol
import de.fgchamburg.vodhelper.core.youtube.UploadResult
import de.fgchamburg.vodhelper.core.youtube.VideoUpload
import java.nio.file.Path
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

enum class Screen { SETUP, HOME, SETTINGS, NEW_PROJECT, PROJECT, PICK_VODS, EDITOR }

/**
 * Holds navigation, account and project state; the screens themselves are stateless.
 * Every write to disk (project and settings) goes through [saves], queued at the moment of the
 * change, so writes land in order and aren't lost when the screen goes away or the app quits.
 */
@Composable
fun AppRoot(
    info: AppInfo,
    tools: VideoToolsReport?,
    accounts: List<Account>,
    settings: SettingsStore,
    projects: ProjectStore,
    pickFolder: FolderPicker,
    saves: SaveQueue,
    openBrowser: BrowserOpener,
    // Null where updating yt-dlp isn't possible (unsupported system); hides "Check for update".
    updateYtDlp: (suspend () -> YtDlpUpdateResult)? = null,
    channelVideos: ChannelVideos? = null,
    thumbnails: ThumbnailLoader = ThumbnailLoader.None,
    clock: Clock = SystemClock,
    zone: ZoneId = ZoneId.systemDefault(),
    bringToFront: () -> Unit = {},
    // Null where VODs can't be downloaded (tests that don't need it); hides the download rows.
    fetcher: VodFetcher? = null,
    diskSpace: DiskSpace = DiskSpace { Long.MAX_VALUE },
    // Null where the editor isn't needed (tests); then "Open editor" does nothing.
    newPlayer: (() -> VideoPlayer)? = null,
    // A downloaded VOD's keyframes in microseconds, read or rebuilt (blocking); null when they can't be found.
    keyframes: (folder: String, vod: TimelineVod) -> List<Long>? = { _, _ -> null },
    copyText: TextCopier = SystemTextCopier,
    // Null where exporting isn't needed (tests); hides the export section.
    export: VideoExport? = null,
    openFolder: FolderOpener = SystemFolderOpener,
    // Null where uploading isn't needed (tests); hides everything about YouTube in the export section.
    upload: VideoUpload? = null,
) {
    val initialSettings = remember { settings.load() }
    var screen by remember { mutableStateOf(if (initialSettings.setupDone) Screen.HOME else Screen.SETUP) }
    var statuses by remember { mutableStateOf<Map<AccountKind, AccountStatus>?>(null) }
    var refreshCount by remember { mutableStateOf(0) }
    var connecting by remember { mutableStateOf<AccountKind?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var recent by remember { mutableStateOf(initialSettings.recentProjects) }
    var lastFolder by remember { mutableStateOf(initialSettings.lastProjectsFolder) }
    var retentionDays by remember { mutableStateOf(initialSettings.twitchRetentionDays) }
    val labels = remember(zone) { VodLabels(zone) }
    var session by remember { mutableStateOf<ProjectSession?>(null) }
    var project by remember { mutableStateOf<Project?>(null) }
    var saveState by remember { mutableStateOf<SaveState>(SaveState.Saved) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var newFolder by remember { mutableStateOf<String?>(null) }
    var newError by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var ytDlpUpdate by remember { mutableStateOf<YtDlpUpdateState>(YtDlpUpdateState.Idle) }
    var eventLink by remember { mutableStateOf("") }
    var eventLoading by remember { mutableStateOf(false) }
    var eventError by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<DownloadQueue?>(null) }
    // Ends once the last closed project's download has really stopped; the next queue waits for it.
    var queueStopped by remember { mutableStateOf<Job?>(null) }
    var downloadNotice by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<List<String>?>(null) }
    var diskWarning by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<EditorSession?>(null) }
    var editorNotice by remember { mutableStateOf<String?>(null) }
    var openingEditor by remember { mutableStateOf(false) }
    var marking by remember { mutableStateOf<Marking?>(null) }
    var marks by remember { mutableStateOf(MarkState(emptyList())) }
    // The marks when an edge drag began; the drag is saved (and becomes one undo step) on release.
    var dragFrom by remember { mutableStateOf<MarkState?>(null) }
    // The match whose details panel is open in the editor, and that panel's start.gg search.
    var detailsIndex by remember { mutableStateOf<Int?>(null) }
    var setQuery by remember { mutableStateOf("") }
    var exportState by remember { mutableStateOf<ExportState>(ExportState.Idle) }
    var exportJob by remember { mutableStateOf<Job?>(null) }
    // Screen state only: every opened project starts at Private, so Public is never carried over by accident.
    var visibility by remember { mutableStateOf(Visibility.PRIVATE) }
    var uploadJob by remember { mutableStateOf<Job?>(null) }
    val startgg = accounts.filterIsInstance<StartggAccount>().firstOrNull()
    val scope = rememberCoroutineScope()

    // If the settings file can't be written, what's on screen is still right for this run.
    fun writeSettings(change: (AppSettings) -> AppSettings) {
        saves.submit { runCatching { settings.update(change) } }
    }

    fun setRecent(list: List<RecentProject>) {
        recent = list
        writeSettings { it.copy(recentProjects = list) }
    }

    // What's on screen changes at once; the save is queued right now and its result shown when it lands.
    fun saveChange(open: ProjectSession, change: (Project) -> Project) {
        val saved = saves.submit { open.update(change) }
        scope.launch {
            val state = saved.await()
            if (session === open) saveState = state
        }
    }

    fun closeEditor() {
        editor?.close()
        editor = null
        editorNotice = null
        // The undo steps and a start without its end live only as long as the editor.
        marking = null
        marks = MarkState(emptyList())
        dragFrom = null
        detailsIndex = null
        setQuery = ""
    }

    // Shows [next] and, if its matches changed, saves them. Ignored during an edge drag: the drag's release would
    // otherwise overwrite this change with the marks from when it began.
    fun setMarks(open: ProjectSession, next: MarkState) {
        if (dragFrom != null) return
        val changed = next.matches != marks.matches
        marks = next
        if (changed) {
            project = project?.copy(matches = next.matches)
            saveChange(open) { it.copy(matches = next.matches) }
        }
    }

    // A running export is stopped; it removes what it wrote. A running upload stops too and stays resumable.
    fun stopExport() {
        exportJob?.cancel()
        uploadJob?.cancel()
        exportState = ExportState.Idle
    }

    fun startSession(folder: String, opened: Project) {
        val open = ProjectSession(projects, folder, opened)
        closeEditor()
        stopExport()
        queue?.stop()?.let { queueStopped = it }
        session = open
        project = opened
        queue = fetcher?.let {
            DownloadQueue(
                scope, folder, it,
                after = queueStopped,
                project = { project.takeIf { session === open } ?: opened },
                change = { change ->
                    // A download's answer for a project that was closed meanwhile isn't saved.
                    if (session === open) {
                        project = project?.let(change)
                        saveChange(open, change)
                    }
                },
            )
        }
        downloadNotice = null
        pendingDownload = null
        diskWarning = null
        saveState = SaveState.Saved
        nameError = null
        eventLink = opened.startggEvent?.url ?: ""
        eventLoading = false
        eventError = null
        visibility = Visibility.PRIVATE
        exportState = opened.upload?.let { r ->
            val id = r.videoId
            if (id != null) {
                ExportState.Finished(UploadMessages.done(r.title, r.visibility), studioUrl = UploadProtocol.studioUrl(id), video = r.video)
            } else {
                ExportState.Finished(UploadMessages.notFinished(r.title), resumable = true, video = r.video)
            }
        } ?: ExportState.Idle
        screen = Screen.PROJECT
    }

    // Uploading needs a connected YouTube account; otherwise its sign-in opens and the user clicks again afterwards.
    fun youtubeReady(): Boolean {
        if (statuses?.get(AccountKind.YOUTUBE) is AccountStatus.Connected) return true
        exportState = ExportState.Finished(UploadMessages.CONNECT_FIRST)
        connecting = AccountKind.YOUTUBE
        return false
    }

    // Uploads [record]'s video. The session address is saved before any video byte is sent, so the upload can
    // resume after a restart; every stop keeps the record for Resume or Discard.
    fun runUpload(open: ProjectSession, record: UploadRecord) {
        val run = upload ?: return
        exportState = ExportState.Uploading(null)
        uploadJob = scope.launch {
            var current = record
            val result = try {
                run.upload(
                    record,
                    onSession = { url ->
                        current = current.copy(sessionUrl = url)
                        val updated = current
                        if (session === open) project = project?.copy(upload = updated)
                        val state = saves.submit { open.update { it.copy(upload = updated) } }.await()
                        if (session === open) saveState = state
                    },
                    // A progress report arriving just after Pause doesn't bring the progress bar back.
                    onProgress = { if (session === open && exportState is ExportState.Uploading) exportState = ExportState.Uploading(it) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UploadResult.Stopped(UploadMessages.refused(e.message ?: "unknown error"))
            }
            if (session !== open) return@launch
            exportState = when (result) {
                is UploadResult.Done -> {
                    val done = current.copy(videoId = result.videoId)
                    current = done
                    project = project?.copy(upload = done)
                    saveChange(open) { it.copy(upload = done) }
                    ExportState.Finished(
                        UploadMessages.done(done.title, done.visibility),
                        studioUrl = UploadProtocol.studioUrl(result.videoId),
                        video = done.video,
                    )
                }
                is UploadResult.Stopped -> {
                    // YouTube refused the token: Home and Settings now offer Reconnect.
                    if (result.accessLost) refreshCount++
                    ExportState.Finished(result.message, error = true, resumable = true, video = current.video)
                }
            }
        }
    }

    // Starts downloading [ids] once the video tools are ready and, if the disk looks too small, the user agreed.
    fun startDownloads(ids: List<String>) {
        val q = queue ?: return
        val f = fetcher ?: return
        val report = tools
        if (report == null) {
            downloadNotice = DownloadMessages.TOOLS_CHECKING
            return
        }
        toolProblem(report)?.let {
            downloadNotice = it
            return
        }
        downloadNotice = null
        val vods = project?.vods.orEmpty().filter { it.download == DownloadState.DOWNLOADING || it.id in ids }
        scope.launch {
            val check = withContext(Dispatchers.IO) {
                // If the free space can't be read, the download itself will say what's wrong.
                runCatching {
                    val needed = DiskEstimate.needed(vods) { id -> f.partialBytes(q.folder, id) }
                    DiskEstimate.check(needed, diskSpace.freeBytes(q.folder))
                }.getOrDefault(DiskCheck.Enough)
            }
            if (queue !== q) return@launch
            when (check) {
                DiskCheck.Enough -> q.download(ids)
                is DiskCheck.NotEnough -> {
                    pendingDownload = ids
                    diskWarning = DownloadMessages.diskWarning(check)
                }
            }
        }
    }

    // Starts the player for the project's downloaded VODs, off the UI thread, once the bundled engine is known to be there.
    fun openEditor(open: ProjectSession, current: Project) {
        val timeline = Timeline.of(current.vods) ?: return
        val create = newPlayer ?: return
        if (openingEditor) return
        val report = tools
        if (report == null) {
            editorNotice = PlayerMessages.TOOLS_CHECKING
            return
        }
        try {
            report.require(VideoTool.VLC)
        } catch (e: VideoToolUnavailableException) {
            editorNotice = e.message
            return
        }
        openingEditor = true
        editorNotice = MarkMessages.PREPARING
        scope.launch {
            // Where each VOD can be cut, so marks snap to it. Rebuilding a missing list reads the whole file.
            val keyframeLists = withContext(Dispatchers.IO) {
                timeline.vods.map { vod -> runCatching { keyframes(open.folder, vod) }.getOrNull() }
            }
            val missing = keyframeLists.indexOfFirst { it == null }
            if (session !== open || missing >= 0) {
                openingEditor = false
                if (session === open) editorNotice = MarkMessages.cutPointsUnreadable(missing)
                return@launch
            }
            val rules = Marking(timeline, timeline.vods.mapIndexed { i, vod -> CutPoints(vod.durationMillis, keyframeLists[i]!!) })
            val started = withContext(Dispatchers.IO) {
                runCatching { EditorSession(timeline, { Path.of(open.folder).resolve(it).toString() }, create()) }
            }
            openingEditor = false
            // The project was closed meanwhile: this player isn't wanted any more.
            if (session !== open) {
                started.getOrNull()?.close()
                return@launch
            }
            started
                .onSuccess {
                    editor = it
                    editorNotice = null
                    marking = rules
                    marks = MarkState(project?.matches.orEmpty())
                    dragFrom = null
                    screen = Screen.EDITOR
                }
                .onFailure { editorNotice = PlayerMessages.unavailable(it.message ?: "unknown error") }
        }
    }

    // Asks for a folder, then exports there off the UI thread. The tools are checked first; their versions and
    // the finished export are saved in the project. With [uploadAs], the export is then uploaded to YouTube with
    // that visibility; YouTube's account and the title and description are checked before anything is exported.
    fun startExport(open: ProjectSession, current: Project, uploadAs: Visibility? = null) {
        val run = export ?: return
        if (exportState is ExportState.Running || exportState is ExportState.Uploading) return
        if (uploadAs != null) {
            if (!youtubeReady()) return
            UploadProtocol.metadataProblem(ExportNames.title(current), DescriptionBuilder.build(current).text)?.let {
                exportState = ExportState.Finished(it, error = true)
                return
            }
        }
        val report = tools
        if (report == null) {
            exportState = ExportState.Finished(ExportMessages.TOOLS_CHECKING, error = true)
            return
        }
        val versions = try {
            listOf(VideoTool.FFMPEG, VideoTool.FFPROBE).map { ToolVersion(it.label, report.require(it)) }
        } catch (e: VideoToolUnavailableException) {
            exportState = ExportState.Finished(e.message ?: "", error = true)
            return
        }
        val startIn = current.lastExport?.video?.let { Path.of(it).parent?.toString() } ?: open.folder
        // The system dialog is modal, so it is called straight from the click.
        val folderTitle = if (uploadAs != null) UploadMessages.CHOOSE_FOLDER_TITLE else ExportMessages.CHOOSE_FOLDER_TITLE
        val folder = pickFolder.pick(folderTitle, startIn) ?: return
        val request = ExportRequest(open.folder, current, folder)
        val progress = MutableStateFlow<ExportProgress>(ExportProgress.Preparing)
        exportState = ExportState.Running(progress.value)
        // A cancelled export may still be removing its pieces; the next one waits, so they never share the work folder.
        val previous = exportJob
        exportJob = scope.launch {
            previous?.join()
            val watch = launch { progress.collect { exportState = ExportState.Running(it) } }
            val result = try {
                runInterruptible(Dispatchers.IO) { run.export(request) { progress.value = it } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExportResult.Failed(ExportMessages.failed(e.message ?: "unknown error"))
            } finally {
                watch.cancel()
            }
            if (session !== open) return@launch
            when (result) {
                is ExportResult.Failed -> exportState = ExportState.Finished(result.message, error = true)
                is ExportResult.Done -> {
                    val record = ExportRecord(result.video, result.lengthMillis, result.reencodedVods)
                    val uploadRecord = uploadAs?.let { UploadRecord(result.video, result.description, request.title, it) }
                    // A new upload replaces the old one; an export over the old upload's video makes that upload meaningless.
                    val overwritten = project?.upload?.video == result.video
                    fun withExport(p: Project) = p.copy(
                        toolVersions = versions,
                        lastExport = record,
                        upload = uploadRecord ?: p.upload.takeUnless { overwritten },
                    )
                    project = project?.let(::withExport)
                    saveChange(open, ::withExport)
                    if (uploadRecord != null) {
                        runUpload(open, uploadRecord)
                    } else {
                        exportState = ExportState.Finished(
                            ExportMessages.done(Path.of(result.video).fileName.toString(), result.lengthMillis, result.matches),
                            note = ExportMessages.reencoded(result.reencodedVods.map { id -> current.vods.indexOfFirst { it.id == id } }),
                            video = result.video,
                        )
                    }
                }
            }
        }
    }

    // A project opened with unfinished downloads continues them once the tools are known to be there.
    LaunchedEffect(queue, tools) {
        val q = queue ?: return@LaunchedEffect
        val report = tools ?: return@LaunchedEffect
        val problem = toolProblem(report)
        if (problem == null) {
            q.resumePending()
        } else if (project?.vods.orEmpty().any { it.download == DownloadState.DOWNLOADING }) {
            downloadNotice = problem
        }
    }

    // Keychain reads can block, so they stay off the UI thread. The stored status shows first;
    // the services' answers (which can take long on a slow network) replace it when they arrive.
    LaunchedEffect(refreshCount) {
        statuses = withContext(Dispatchers.IO) { Accounts.localStatuses(accounts) }
        statuses = withContext(Dispatchers.IO) { Accounts.checkedStatuses(accounts) }
    }

    val onAction: (AccountKind, AccountAction) -> Unit = { kind, action ->
        when (action) {
            AccountAction.CONNECT, AccountAction.RECONNECT -> connecting = kind
            AccountAction.SIGN_OUT -> scope.launch {
                withContext(Dispatchers.IO) { runCatching { accounts.first { it.kind == kind }.signOut() } }
                refreshCount++
            }
        }
    }

    val liveFlow = remember(queue) { queue?.live ?: MutableStateFlow(emptyMap()) }
    val live by liveFlow.collectAsState()

    AppTheme {
        when (screen) {
            Screen.SETUP -> SetupScreen(
                statuses,
                onAction,
                onContinue = {
                    screen = Screen.HOME
                    // If the settings file can't be written, setup simply shows again next launch.
                    writeSettings { it.copy(setupDone = true) }
                },
            )
            Screen.HOME -> HomeScreen(
                info,
                statuses,
                recent,
                onNewProject = {
                    notice = null
                    newName = ""
                    newError = null
                    newFolder = lastFolder
                    screen = Screen.NEW_PROJECT
                },
                onOpenRecent = { entry ->
                    notice = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { projects.load(entry.folder) }.getOrElse { LoadResult.Unreadable(it.message ?: "") }
                        }
                        if (result is LoadResult.Loaded) {
                            startSession(entry.folder, result.project)
                            setRecent(RecentProjects.opened(recent, RecentProject(entry.folder, result.project.name)))
                        } else {
                            notice = ProjectMessages.cannotOpen(entry.name, result)
                        }
                    }
                },
                onRemoveRecent = { entry -> setRecent(RecentProjects.removed(recent, entry.folder)) },
                onOpenSettings = {
                    notice = null
                    screen = Screen.SETTINGS
                },
                notice = notice,
            )
            Screen.SETTINGS -> SettingsScreen(
                info,
                statuses,
                tools,
                onAction,
                onBack = { screen = Screen.HOME },
                ytDlpUpdate = ytDlpUpdate,
                onCheckForUpdate = updateYtDlp?.let { update ->
                    {
                        if (ytDlpUpdate != YtDlpUpdateState.Working) {
                            ytDlpUpdate = YtDlpUpdateState.Working
                            scope.launch { ytDlpUpdate = YtDlpUpdateState.Done(update()) }
                        }
                    }
                },
                retentionDays = retentionDays,
                onRetentionChange = { days ->
                    retentionDays = days
                    writeSettings { it.copy(twitchRetentionDays = days) }
                },
            )
            Screen.NEW_PROJECT -> NewProjectScreen(
                name = newName,
                folder = newFolder,
                error = newError,
                onNameChange = {
                    newName = it
                    newError = null
                },
                onChooseFolder = {
                    // The system dialog is modal, so it is called straight from the click.
                    pickFolder.pick(ProjectMessages.CHOOSE_FOLDER_TITLE, newFolder)?.let {
                        newFolder = it
                        newError = null
                    }
                },
                onCreate = {
                    val parent = newFolder
                    if (parent != null && !creating) {
                        creating = true
                        val name = newName
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { projects.create(parent, name) }
                                    .getOrElse { CreateResult.Refused(ProjectMessages.couldNotCreate(it.message ?: "unknown error")) }
                            }
                            creating = false
                            when (result) {
                                is CreateResult.Refused -> newError = result.message
                                is CreateResult.Created -> {
                                    startSession(result.folder, result.project)
                                    val list = RecentProjects.opened(recent, RecentProject(result.folder, result.project.name))
                                    recent = list
                                    lastFolder = parent
                                    writeSettings { it.copy(recentProjects = list, lastProjectsFolder = parent) }
                                }
                            }
                        }
                    }
                },
                onCancel = { screen = Screen.HOME },
                creating = creating,
            )
            Screen.PROJECT -> {
                val open = session
                val current = project
                if (open != null && current != null) {
                    ProjectScreen(
                        project = current,
                        folder = open.folder,
                        saveState = saveState,
                        onRename = { newProjectName ->
                            // The text field follows the keys at once; the save is queued right now.
                            project = project?.copy(name = newProjectName)
                            if (newProjectName.isBlank()) {
                                // A blank name is shown while typing but never saved.
                                nameError = ProjectMessages.NAME_REQUIRED
                            } else {
                                nameError = null
                                saveChange(open) { it.copy(name = newProjectName) }
                                setRecent(RecentProjects.opened(recent, RecentProject(open.folder, newProjectName)))
                            }
                        },
                        onClose = {
                            closeEditor()
                            stopExport()
                            queue?.stop()?.let { queueStopped = it }
                            queue = null
                            downloadNotice = null
                            pendingDownload = null
                            diskWarning = null
                            session = null
                            project = null
                            screen = Screen.HOME
                        },
                        nameError = nameError,
                        eventSection = {
                            StartggEventSection(
                                event = current.startggEvent,
                                link = eventLink,
                                onLinkChange = {
                                    eventLink = it
                                    eventError = null
                                },
                                loading = eventLoading,
                                error = eventError,
                                onLoad = {
                                    if (!eventLoading) {
                                        eventLoading = true
                                        eventError = null
                                        val link = eventLink
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                runCatching { startgg?.loadEvent(link) ?: EventLoad.Failed(StartggMessages.NOT_CONNECTED) }
                                                    .getOrElse { EventLoad.Failed(StartggMessages.loadFailed(it.message ?: "unknown error")) }
                                            }
                                            // Another project was opened meanwhile: this answer isn't for it.
                                            if (session !== open) return@launch
                                            eventLoading = false
                                            when (result) {
                                                is EventLoad.Loaded -> {
                                                    // Match marks stay where they are; their details take the reloaded
                                                    // values, except fields typed by hand.
                                                    val event = result.event
                                                    project = project?.let { it.copy(startggEvent = event, matches = MatchDetailsEdits.refreshed(it.matches, event)) }
                                                    eventLink = event.url
                                                    saveChange(open) { it.copy(startggEvent = event, matches = MatchDetailsEdits.refreshed(it.matches, event)) }
                                                    if (marking != null) {
                                                        // The editor opened meanwhile: its undo steps and a running drag
                                                        // get the reloaded details too, so neither brings back old ones.
                                                        fun refreshed(state: MarkState) = state.copy(
                                                            matches = MatchDetailsEdits.refreshed(state.matches, event),
                                                            undo = state.undo.map { MatchDetailsEdits.refreshed(it, event) },
                                                        )
                                                        marks = refreshed(marks)
                                                        dragFrom = dragFrom?.let(::refreshed)
                                                    }
                                                }
                                                is EventLoad.Failed -> {
                                                    eventError = result.message
                                                    // start.gg refused the token: Home and Settings now offer Reconnect.
                                                    if (result.message == StartggMessages.TOKEN_LOST) refreshCount++
                                                }
                                            }
                                        }
                                    }
                                },
                            )
                        },
                        vods = current.vods.map { labels.row(it, retentionDays, clock.nowEpochSeconds()) },
                        thumbnails = thumbnails,
                        onPickVods = { screen = Screen.PICK_VODS },
                        downloads = if (queue == null) emptyMap() else current.vods.associate { it.id to DownloadStatus.of(it, live[it.id]) },
                        onDownloadAction = { id, action ->
                            when (action) {
                                DownloadAction.DOWNLOAD, DownloadAction.RESUME, DownloadAction.TRY_AGAIN -> startDownloads(listOf(id))
                                DownloadAction.PAUSE -> queue?.pause(id)
                                DownloadAction.CANCEL -> queue?.cancel(id)
                            }
                        },
                        onDownloadAll = current.vods.filter(DownloadStatus::startable).map { it.id }
                            .takeIf { queue != null && it.isNotEmpty() }
                            ?.let { ids -> { startDownloads(ids) } },
                        downloadNotice = downloadNotice,
                        showCloseHint = queue != null && current.vods.any { it.download == DownloadState.DOWNLOADING },
                        diskWarning = diskWarning,
                        onDiskWarningAnswer = { downloadAnyway ->
                            val ids = pendingDownload
                            pendingDownload = null
                            diskWarning = null
                            if (downloadAnyway && ids != null) queue?.download(ids)
                        },
                        editorReady = Timeline.of(current.vods) != null,
                        onOpenEditor = { openEditor(open, current) },
                        editorNotice = editorNotice,
                        descriptionSection = {
                            val description = DescriptionBuilder.build(current)
                            DescriptionSection(
                                header = current.descriptionHeader,
                                description = description,
                                onHeaderChange = { header ->
                                    // The text field follows the keys at once; the save is queued right now.
                                    project = project?.copy(descriptionHeader = header)
                                    saveChange(open) { it.copy(descriptionHeader = header) }
                                },
                                onCopy = { copyText.copy(description.text) },
                            )
                        },
                        exportSection = {
                            if (export != null) {
                                ExportSection(
                                    title = current.exportTitle,
                                    placeholder = current.name,
                                    onTitleChange = { title ->
                                        // The text field follows the keys at once; the save is queued right now.
                                        project = project?.copy(exportTitle = title)
                                        saveChange(open) { it.copy(exportTitle = title) }
                                    },
                                    state = exportState,
                                    blocked = ExportPlanner.blocker(current),
                                    onSaveLocally = { startExport(open, current) },
                                    onCancel = {
                                        exportJob?.cancel()
                                        exportState = ExportState.Finished(ExportMessages.CANCELLED)
                                    },
                                    onShowInFolder = openFolder::show,
                                    visibility = visibility,
                                    onVisibilityChange = { visibility = it },
                                    onUpload = upload?.let { { startExport(open, current, visibility) } },
                                    uploadBlocked = UploadMessages.NOT_AVAILABLE
                                        .takeIf { statuses?.get(AccountKind.YOUTUBE) == AccountStatus.NotConfigured },
                                    onPause = {
                                        uploadJob?.cancel()
                                        exportState = ExportState.Finished(UploadMessages.PAUSED, resumable = true, video = project?.upload?.video)
                                    },
                                    onResume = {
                                        project?.upload?.let { r -> if (exportState !is ExportState.Uploading && youtubeReady()) runUpload(open, r) }
                                    },
                                    onDiscard = {
                                        // YouTube drops an unfinished session by itself.
                                        uploadJob?.cancel()
                                        project = project?.copy(upload = null)
                                        saveChange(open) { it.copy(upload = null) }
                                        exportState = ExportState.Idle
                                    },
                                    onOpenStudio = openBrowser::open,
                                )
                            }
                        },
                    )
                }
            }
            Screen.EDITOR -> {
                val open = session
                val current = project
                val e = editor
                val m = marking
                if (open != null && current != null && e != null && m != null) {
                    val state by e.state.collectAsState()
                    val frame by e.frames.collectAsState()
                    EditorScreen(
                        current.name, e.timeline, state, frame,
                        onTogglePlay = e::togglePlay,
                        onSeek = e::seekTo,
                        onJump = e::jump,
                        onPreviousFrame = e::previousFrame,
                        onNextFrame = e::nextFrame,
                        onBack = {
                            closeEditor()
                            screen = Screen.PROJECT
                        },
                        blocks = m.blocks(marks.matches),
                        pendingStart = marks.pendingStart,
                        markMessage = marks.message,
                        canUndo = marks.canUndo,
                        onMarkStart = { setMarks(open, m.markStart(marks, state.positionMillis)) },
                        onMarkEnd = { setMarks(open, m.markEnd(marks, state.positionMillis)) },
                        onUndo = { setMarks(open, m.undo(marks)) },
                        onDelete = { setMarks(open, m.delete(marks, it)) },
                        edgeNear = { global, reach -> m.edgeNear(m.blocks(marks.matches), global, reach) },
                        onEdgeDrag = { index, edge, global ->
                            val from = dragFrom ?: marks.also { dragFrom = it }
                            // Shown while dragging; saved on release.
                            marks = m.moveEdge(from, index, edge, global)
                        },
                        onEdgeDragEnd = {
                            val from = dragFrom
                            dragFrom = null
                            if (from != null && marks.matches != from.matches) {
                                project = project?.copy(matches = marks.matches)
                                saveChange(open) { it.copy(matches = marks.matches) }
                            }
                        },
                        matches = marks.matches,
                        onDetails = {
                            detailsIndex = it
                            setQuery = ""
                        },
                        detailsPanel = detailsIndex?.takeIf { it in marks.matches.indices }?.let { i ->
                            { modifier ->
                                MatchDetailsPanel(
                                    i + 1, i, marks.matches[i], marks.matches, current.startggEvent, setQuery,
                                    onQueryChange = { setQuery = it },
                                    onPick = { setMarks(open, marks.picked(i, it)) },
                                    onType = { field, value -> setMarks(open, marks.typed(i, field, value)) },
                                    onDone = {
                                        detailsIndex = null
                                        // Typing after reopening is a new undo step.
                                        marks = marks.copy(lastEdit = null)
                                    },
                                    modifier = modifier,
                                )
                            }
                        },
                    )
                }
            }
            Screen.PICK_VODS -> {
                val open = session
                val current = project
                if (open != null && current != null) {
                    VodPicker(
                        project = current,
                        channel = channelVideos,
                        rowOf = { vod, onTwitch -> labels.row(vod, retentionDays, clock.nowEpochSeconds(), onTwitch) },
                        thumbnails = thumbnails,
                        onSave = { chosen ->
                            project = project?.let { VodSelection.save(it, chosen) }
                            saveChange(open) { VodSelection.save(it, chosen) }
                            // A removed VOD's download stops.
                            queue?.sync()
                            screen = Screen.PROJECT
                        },
                        onCancel = { screen = Screen.PROJECT },
                    )
                }
            }
        }
        connecting?.let { kind ->
            ConnectDialog(accounts.firstOrNull { it.kind == kind }, openBrowser, bringToFront) {
                connecting = null
                refreshCount++
            }
        }
    }
}

/** The tools a download runs: yt-dlp, the ffmpeg it uses to finish the file, and ffprobe to read it. */
private val DOWNLOAD_TOOLS = listOf(VideoTool.YT_DLP, VideoTool.FFMPEG, VideoTool.FFPROBE)

/** Why downloads can't run with [report]'s tools, or null when they can. */
private fun toolProblem(report: VideoToolsReport): String? =
    try {
        DOWNLOAD_TOOLS.forEach { report.require(it) }
        null
    } catch (e: VideoToolUnavailableException) {
        e.message
    }
