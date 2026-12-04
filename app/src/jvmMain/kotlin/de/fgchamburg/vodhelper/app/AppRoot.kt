package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.SystemClock
import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountAction
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.Accounts
import de.fgchamburg.vodhelper.core.project.CreateResult
import de.fgchamburg.vodhelper.core.project.LoadResult
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectMessages
import de.fgchamburg.vodhelper.core.project.ProjectSession
import de.fgchamburg.vodhelper.core.project.ProjectStore
import de.fgchamburg.vodhelper.core.project.SaveState
import de.fgchamburg.vodhelper.core.settings.AppSettings
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.settings.RecentProjects
import de.fgchamburg.vodhelper.core.settings.SettingsStore
import de.fgchamburg.vodhelper.core.settings.update
import de.fgchamburg.vodhelper.core.startgg.EventLoad
import de.fgchamburg.vodhelper.core.startgg.StartggAccount
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateState
import de.fgchamburg.vodhelper.core.twitch.ChannelVideos
import de.fgchamburg.vodhelper.core.vods.VodLabels
import de.fgchamburg.vodhelper.core.vods.VodSelection
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { SETUP, HOME, SETTINGS, NEW_PROJECT, PROJECT, PICK_VODS }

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

    fun startSession(folder: String, opened: Project) {
        session = ProjectSession(projects, folder, opened)
        project = opened
        saveState = SaveState.Saved
        nameError = null
        eventLink = opened.startggEvent?.url ?: ""
        eventLoading = false
        eventError = null
        screen = Screen.PROJECT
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
                                                    // Only the event is replaced; the match marks stay as they are.
                                                    project = project?.copy(startggEvent = result.event)
                                                    eventLink = result.event.url
                                                    saveChange(open) { it.copy(startggEvent = result.event) }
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
                            project = VodSelection.save(current, chosen)
                            saveChange(open) { VodSelection.save(it, chosen) }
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
