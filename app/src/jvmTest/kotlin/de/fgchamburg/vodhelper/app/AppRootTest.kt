package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.AppInfo
import de.fgchamburg.vodhelper.core.Clock
import de.fgchamburg.vodhelper.core.accounts.Account
import de.fgchamburg.vodhelper.core.accounts.AccountCredential
import de.fgchamburg.vodhelper.core.accounts.AccountKind
import de.fgchamburg.vodhelper.core.accounts.AccountStatus
import de.fgchamburg.vodhelper.core.accounts.Accounts
import de.fgchamburg.vodhelper.core.accounts.InMemorySecretStore
import de.fgchamburg.vodhelper.core.accounts.SecretStore
import de.fgchamburg.vodhelper.core.download.DiskSpace
import de.fgchamburg.vodhelper.core.download.DownloadMessages
import de.fgchamburg.vodhelper.core.download.DownloadProgress
import de.fgchamburg.vodhelper.core.download.FetchResult
import de.fgchamburg.vodhelper.core.download.VodFetcher
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.http.NetworkException
import de.fgchamburg.vodhelper.core.project.InMemoryProjectStore
import de.fgchamburg.vodhelper.core.project.DownloadState
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.details.DetailsMessages
import de.fgchamburg.vodhelper.core.description.DescriptionBuilder
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.TimelineVod
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.app.player.VideoPlayer
import androidx.compose.ui.semantics.SemanticsProperties
import java.nio.file.Path
import de.fgchamburg.vodhelper.core.settings.AppSettings
import de.fgchamburg.vodhelper.core.settings.InMemorySettingsStore
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.twitch.ChannelVideos
import de.fgchamburg.vodhelper.core.twitch.TwitchAuth
import de.fgchamburg.vodhelper.core.youtube.YoutubeAuth
import de.fgchamburg.vodhelper.core.youtube.YoutubeMessages
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import kotlin.concurrent.thread
import de.fgchamburg.vodhelper.core.twitch.VideoListResult
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import de.fgchamburg.vodhelper.core.tools.ToolMessages
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import de.fgchamburg.vodhelper.core.export.ExportMessages
import de.fgchamburg.vodhelper.core.export.ExportProgress
import de.fgchamburg.vodhelper.core.export.ExportRequest
import de.fgchamburg.vodhelper.core.export.ExportResult
import de.fgchamburg.vodhelper.core.export.VideoExport
import de.fgchamburg.vodhelper.core.project.ExportRecord
import de.fgchamburg.vodhelper.core.project.ToolVersion
import de.fgchamburg.vodhelper.core.project.UploadRecord
import de.fgchamburg.vodhelper.core.project.Visibility
import de.fgchamburg.vodhelper.core.youtube.UploadMessages
import de.fgchamburg.vodhelper.core.youtube.UploadProgress
import de.fgchamburg.vodhelper.core.youtube.UploadResult
import de.fgchamburg.vodhelper.core.youtube.VideoUpload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppRootTest {
    private val info = AppInfo.from("1.2.3", twitchClientId = "x", googleClientId = "g", googleClientSecret = "s")
    private val store = InMemorySecretStore()
    private val opened = mutableListOf<String>()
    private var youtubeRefresh = HttpResponse(200, """{"access_token":"yacc2","expires_in":3599}""")

    // Plays the user's part in Google's sign-in: the browser goes back to the app's local address.
    private val browser = BrowserOpener { url ->
        opened += url
        if (url.startsWith(YoutubeAuth.AUTH_URL)) {
            val query = URI(url).rawQuery.split('&').associate {
                val (k, v) = it.split('=', limit = 2)
                k to URLDecoder.decode(v, Charsets.UTF_8)
            }
            thread {
                val back = URI("${query["redirect_uri"]}/?code=gcode&state=${query["state"]}")
                HttpClient.newHttpClient().send(HttpRequest.newBuilder(back).build(), BodyHandlers.discarding())
            }
        }
    }
    private val uri = "https://www.twitch.tv/activate?device-code=ABCDEFGH"
    private var refreshAnswer = HttpResponse(200, """{"access_token":"acc2","expires_in":14000,"refresh_token":"ref2"}""")
    private var approve = true

    // start.gg's event: the organizers can fix results, or start.gg can be unreachable.
    private var resultsFixed = false
    private var startggDown = false
    private val fakeHttp = FakeHttpClient { req ->
        when (req.url) {
            TwitchAuth.DEVICE_URL -> HttpResponse(
                200,
                """{"device_code":"dev","expires_in":1800,"interval":0,"user_code":"ABCDEFGH","verification_uri":"$uri"}""",
            )
            TwitchAuth.TOKEN_URL ->
                if ("grant_type=refresh_token" in (req.body ?: "")) {
                    refreshAnswer
                } else if (!approve) {
                    HttpResponse(400, """{"status":400,"message":"authorization_pending"}""")
                } else {
                    HttpResponse(200, """{"access_token":"acc","expires_in":14000,"refresh_token":"ref"}""")
                }
            TwitchAuth.USERS_URL -> HttpResponse(200, """{"data":[{"id":"1","login":"fgchamburg","display_name":"FGCHamburg"}]}""")
            TwitchAuth.VALIDATE_URL -> HttpResponse(200, "{}")
            // start.gg accepts every token except "wrong" (pasted badly) and "expired" (stopped working).
            StartggApi.API_URL -> {
                val body = req.body ?: ""
                when {
                    req.headers.toMap()["Authorization"] in listOf("Bearer wrong", "Bearer expired") ->
                        HttpResponse(400, """{"success":false,"message":"Invalid authentication token"}""")
                    "currentUser" in body ->
                        HttpResponse(200, """{"data":{"currentUser":{"id":7,"slug":"user/abc","player":{"gamerTag":"Renato"}}}}""")
                    startggDown -> throw NetworkException("Couldn't reach api.start.gg")
                    "query Event(" in body -> HttpResponse(200, EVENT_ANSWER)
                    "query EventSets" in body -> HttpResponse(200, if (resultsFixed) FIXED_SETS_ANSWER else SETS_ANSWER)
                    else -> HttpResponse(400, """{"errors":[{"message":"unknown query"}]}""")
                }
            }
            YoutubeAuth.TOKEN_URL ->
                if ("grant_type=refresh_token" in (req.body ?: "")) {
                    youtubeRefresh
                } else {
                    HttpResponse(200, """{"access_token":"yacc","expires_in":3599,"refresh_token":"yref"}""")
                }
            YoutubeAuth.CHANNELS_URL -> HttpResponse(200, """{"items":[{"id":"UC1","snippet":{"title":"FGC Hamburg"}}]}""")
            else -> HttpResponse(404, "{}")
        }
    }
    private val accounts = Accounts.create(
        info, store, TwitchAuth("cid", fakeHttp, Clock { 1_000 }), StartggApi(fakeHttp),
        YoutubeAuth("gid", "gsecret", fakeHttp, Clock { 1_000 }),
    )
    private val settings = InMemorySettingsStore()
    private val projects = InMemoryProjectStore()
    private val picker = FolderPicker { _, _ -> "/projects" }
    private val saves = SaveQueue()
    private val clipboard = mutableListOf<String>()
    private val v1 = Vod("1", "Weekly pt 1", "2026-11-14T09:00:00Z", 3_600_000, "https://t/1.jpg")
    private val v2 = Vod("2", "Last week", "2026-11-07T18:00:00Z", 2_710_000, "")
    private val v3 = Vod("3", "Weekly pt 3", "2026-11-14T13:00:05Z", 7_503_000, "https://t/3.jpg")
    private val channel = ChannelVideos { VideoListResult.Listed(listOf(v3, v1, v2)) }

    // One day and a second after v1 started.
    private val now = 1_794_646_800L + 86_400 + 1

    private fun connect(kind: AccountKind, name: String) =
        accounts.first { it.kind == kind }.save(AccountCredential(name, "secret", null, expiresAtEpochSeconds = 1_000_000))

    private fun ComposeUiTest.start() {
        setContent {
            AppRoot(
                info, tools = null, accounts = accounts, settings = settings, projects = projects, pickFolder = picker,
                saves = saves, openBrowser = browser, channelVideos = channel, clock = Clock { now }, zone = ZoneId.of("Europe/Berlin"),
                copyText = { clipboard.add(it) },
            )
        }
        waitForStatuses()
    }

    private fun ComposeUiTest.waitForStatuses() =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Checking accounts…").fetchSemanticsNodes().isEmpty() }

    @Test
    fun `password store errors show accounts as not connected`() = runComposeUiTest {
        val broken = object : SecretStore {
            override fun get(key: String): String = error("password store locked")
            override fun put(key: String, value: String) = error("password store locked")
            override fun delete(key: String) = error("password store locked")
        }
        val brokenAccounts = Accounts.create(info, broken)
        setContent { AppRoot(info, tools = null, accounts = brokenAccounts, settings = settings, projects = projects, pickFolder = picker, saves = saves, openBrowser = browser) }
        waitForStatuses()

        onAllNodesWithText("Not connected").assertCountEquals(3)
    }

    @Test
    fun `stored sign-ins show while twitch is slow to answer`() = runComposeUiTest {
        connect(AccountKind.TWITCH, "FGCHamburg")
        val twitch = accounts.first()
        val slowTwitch = object : Account by twitch {
            override suspend fun checkStatus(): AccountStatus = awaitCancellation()
        }
        val slowAccounts = listOf(slowTwitch) + accounts.drop(1)
        setContent { AppRoot(info, tools = null, accounts = slowAccounts, settings = settings, projects = projects, pickFolder = picker, saves = saves, openBrowser = browser) }
        waitForStatuses()

        onNodeWithText("Connected as FGCHamburg").assertExists()
        onAllNodesWithText("Not connected").assertCountEquals(2)
    }

    @Test
    fun `first launch shows setup with all three accounts`() = runComposeUiTest {
        start()

        onNodeWithText("Welcome to FGC VOD Helper").assertExists()
        for (kind in AccountKind.entries) onNodeWithText(kind.label).assertExists()
    }

    @Test
    fun `connect youtube opens google sign-in and shows the channel`() = runComposeUiTest {
        start()

        onNode(hasText("Connect") and hasAnyAncestor(hasTestTag("account-youtube"))).performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(YoutubeMessages.DONE).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(opened.single().startsWith(YoutubeAuth.AUTH_URL))
        onNodeWithText(YoutubeMessages.DONE).performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Connect YouTube").fetchSemanticsNodes().isEmpty() &&
                onAllNodesWithText("Checking accounts…").fetchSemanticsNodes().isEmpty()
        }
        onNode(hasText("Connected as FGC Hamburg") and hasAnyAncestor(hasTestTag("account-youtube"))).assertExists()
        assertEquals(AccountStatus.Connected("FGC Hamburg"), accounts[2].status())
    }

    @Test
    fun `youtube can be skipped`() = runComposeUiTest {
        connect(AccountKind.TWITCH, "a")
        connect(AccountKind.STARTGG, "b")
        start()

        onNode(hasText("Not connected") and hasAnyAncestor(hasTestTag("account-youtube"))).assertExists()
        onNodeWithText("Continue").performClick()
        onNodeWithText("New project").assertIsEnabled()
    }

    @Test
    fun `lost youtube access asks to reconnect`() = runComposeUiTest {
        youtubeRefresh = HttpResponse(400, """{"error":"invalid_grant","error_description":"Token has been expired or revoked."}""")
        accounts[2].save(AccountCredential("FGC Hamburg", "old", "yref", "UC1", expiresAtEpochSeconds = 0))
        start()

        onNodeWithText("Access was lost. Reconnect to keep using FGC Hamburg.").assertExists()
        onNode(hasText("Reconnect") and hasAnyAncestor(hasTestTag("account-youtube"))).assertExists()
    }

    private val dialogConnect = hasText(StartggMessages.CONNECT) and hasAnyAncestor(isDialog())

    private fun ComposeUiTest.pasteStartggToken(token: String) {
        onAllNodesWithText("Connect")[1].performClick()
        onNodeWithTag("startgg-token").performTextInput(token)
        onNode(dialogConnect).performClick()
    }

    @Test
    fun `connect start gg opens the token dialog`() = runComposeUiTest {
        start()

        onAllNodesWithText("Connect")[1].performClick()
        onNodeWithText("Connect start.gg").assertExists()
        onNodeWithText(StartggMessages.OPEN_TOKEN_PAGE).performClick()
        assertEquals(listOf(StartggApi.TOKEN_PAGE_URL), opened)
    }

    @Test
    fun `after a good start gg token setup shows the user name`() = runComposeUiTest {
        start()

        pasteStartggToken("good-token")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Connected as Renato").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(StartggMessages.DONE).performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Connect start.gg").fetchSemanticsNodes().isEmpty() &&
                onAllNodesWithText("Checking accounts…").fetchSemanticsNodes().isEmpty()
        }
        onNode(hasText("Connected as Renato") and hasAnyAncestor(hasTestTag("account-startgg"))).assertExists()
        assertTrue("good-token" in store.get("startgg")!!)
    }

    @Test
    fun `wrong start gg token is not saved`() = runComposeUiTest {
        start()

        pasteStartggToken("wrong")

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(StartggMessages.REJECTED).fetchSemanticsNodes().isNotEmpty() }
        assertNull(store.get("startgg"))

        // Pasting again clears the old complaint.
        onNodeWithTag("startgg-token").performTextReplacement("good-token")
        onAllNodesWithText(StartggMessages.REJECTED).assertCountEquals(0)
    }

    @Test
    fun `a start gg token that stopped working asks to reconnect`() = runComposeUiTest {
        accounts.first { it.kind == AccountKind.STARTGG }.save(AccountCredential("Renato", "expired", accountId = "7"))
        start()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Access was lost. Reconnect to keep using Renato.").fetchSemanticsNodes().isNotEmpty()
        }
        onNode(hasText("Reconnect") and hasAnyAncestor(hasTestTag("account-startgg"))).performClick()
        onNodeWithTag("startgg-token").performTextInput("new-token")
        onNode(dialogConnect).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(StartggMessages.DONE).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(StartggMessages.DONE).performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Connected as Renato").fetchSemanticsNodes().isNotEmpty() &&
                onAllNodesWithText("Checking accounts…").fetchSemanticsNodes().isEmpty()
        }
        onAllNodesWithText("Access was lost. Reconnect to keep using Renato.").assertCountEquals(0)
    }

    @Test
    fun `connect twitch shows the code and opens the browser`() = runComposeUiTest {
        approve = false
        start()

        onAllNodesWithText("Connect")[0].performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("twitch-code").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("twitch-code").assertTextEquals("ABCDEFGH")
        assertEquals(listOf(uri), opened)
    }

    @Test
    fun `after approving twitch setup shows the channel name`() = runComposeUiTest {
        start()

        onAllNodesWithText("Connect")[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Connected as FGCHamburg").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Done").performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Connect Twitch").fetchSemanticsNodes().isEmpty() &&
                onAllNodesWithText("Checking accounts…").fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText("Connected as FGCHamburg").assertExists()
    }

    @Test
    fun `lost twitch access asks to reconnect`() = runComposeUiTest {
        refreshAnswer = HttpResponse(400, """{"status":400,"message":"Invalid refresh token"}""")
        accounts.first { it.kind == AccountKind.TWITCH }
            .save(AccountCredential("fgchamburg", "old", "ref", accountId = "1", expiresAtEpochSeconds = 0))
        start()

        onNodeWithText("Access was lost. Reconnect to keep using fgchamburg.").assertExists()
        onNodeWithText("Reconnect").assertExists()
    }

    @Test
    fun `sign out disconnects the account`() = runComposeUiTest {
        connect(AccountKind.TWITCH, "fgchamburg")
        start()

        onNodeWithText("Connected as fgchamburg").assertExists()
        onNodeWithText("Sign out").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Connected as fgchamburg").fetchSemanticsNodes().isEmpty() }
        assertNull(store.get("twitch"))
    }

    @Test
    fun `continue marks setup done and opens home`() = runComposeUiTest {
        connect(AccountKind.TWITCH, "a")
        connect(AccountKind.STARTGG, "b")
        start()

        onNodeWithText("Continue").performClick()

        onNodeWithText("New project").assertExists()
        waitUntil(timeoutMillis = 5_000) { settings.current.setupDone }
        assertTrue(settings.current.setupDone)
    }

    @Test
    fun `after setup the app opens on the home screen`() = runComposeUiTest {
        settings.current = AppSettings(setupDone = true)
        start()

        onNodeWithText("New project").assertExists()
        onAllNodesWithText("Welcome to FGC VOD Helper").assertCountEquals(0)
    }

    @Test
    fun `settings shows the accounts`() = runComposeUiTest {
        settings.current = AppSettings(setupDone = true)
        start()

        onNodeWithText("Settings").performClick()
        waitForStatuses()
        onNodeWithText("Accounts").assertExists()
        onNodeWithText("Twitch").assertExists()
        onNodeWithText("Video tools").assertExists()

        onNodeWithText("Back").performClick()
        onNodeWithText("New project").assertExists()
    }

    @Test
    fun `check for update shows the result`() = runComposeUiTest {
        settings.current = AppSettings(setupDone = true)
        var calls = 0
        val tools = VideoToolsReport(VideoTool.entries.associateWith { ToolStatus.Ready("1") } + (VideoTool.YT_DLP to ToolStatus.Ready("2026.10.26")))
        setContent {
            AppRoot(
                info, tools, accounts, settings, projects, picker, saves, browser,
                updateYtDlp = {
                    calls++
                    YtDlpUpdateResult.Updated("2026.11.23")
                },
            )
        }
        waitForStatuses()

        onNodeWithText("Settings").performClick()
        onNodeWithText("Check for update").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Updated yt-dlp to 2026.11.23. Downloads use the new version now.").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, calls)
    }

    private fun readyForProjects(recent: List<RecentProject> = emptyList()) {
        connect(AccountKind.TWITCH, "a")
        connect(AccountKind.STARTGG, "b")
        settings.current = AppSettings(setupDone = true, recentProjects = recent)
    }

    private fun ComposeUiTest.createProject(name: String) {
        onNodeWithText("New project").performClick()
        onNodeWithTag("project-name").performTextInput(name)
        onNodeWithText("Choose folder…").performClick()
        onNodeWithText("Create project").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("All changes saved").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `new project creates and opens the project`() = runComposeUiTest {
        readyForProjects()
        start()

        createProject("Weekly")

        assertTrue("/projects/Weekly" in projects.projects)
        waitUntil(timeoutMillis = 5_000) { settings.current.lastProjectsFolder == "/projects" }
        assertEquals(listOf(RecentProject("/projects/Weekly", "Weekly")), settings.current.recentProjects)
        assertEquals("/projects", settings.current.lastProjectsFolder)
    }

    @Test
    fun `creating an existing project shows why`() = runComposeUiTest {
        readyForProjects()
        projects.projects["/projects/Weekly"] = Project(name = "Weekly")
        start()

        onNodeWithText("New project").performClick()
        onNodeWithTag("project-name").performTextInput("Weekly")
        onNodeWithText("Choose folder…").performClick()
        onNodeWithText("Create project").performClick()

        val text = "There is already a project called \"Weekly\" in this folder. " +
            "Open it from Recent projects or pick another name."
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `renaming the project saves it`() = runComposeUiTest {
        readyForProjects()
        start()
        createProject("Weekly")

        onNodeWithTag("project-name").performTextReplacement("Weekly #13")

        waitUntil(timeoutMillis = 5_000) {
            projects.projects["/projects/Weekly"]?.name == "Weekly #13" &&
                settings.current.recentProjects.firstOrNull()?.name == "Weekly #13"
        }
        assertEquals(RecentProject("/projects/Weekly", "Weekly #13"), settings.current.recentProjects.single())
    }

    @Test
    fun `a blank name is not saved`() = runComposeUiTest {
        readyForProjects()
        start()
        createProject("Weekly")

        onNodeWithTag("project-name").performTextReplacement("   ")

        onNodeWithText("Give the project a name.").assertExists()
        saves.awaitIdle()
        assertEquals("Weekly", projects.projects["/projects/Weekly"]?.name)
        assertEquals("Weekly", settings.current.recentProjects.single().name)
    }

    @Test
    fun `fast renames all land, in order`() = runComposeUiTest {
        readyForProjects()
        start()
        createProject("W")

        for (name in listOf("We", "Wee", "Week", "Weekl", "Weekly")) onNodeWithTag("project-name").performTextReplacement(name)
        saves.awaitIdle()

        assertEquals("Weekly", projects.projects["/projects/W"]?.name)
        assertEquals(RecentProject("/projects/W", "Weekly"), settings.current.recentProjects.single())
    }

    @Test
    fun `reopen a recent project`() = runComposeUiTest {
        readyForProjects(listOf(RecentProject("/p/Old", "Old")))
        projects.projects["/p/Old"] = Project(name = "Old")
        start()

        onNodeWithText("Old").performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("All changes saved").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("project-name").assertTextContains("Old")
        onNodeWithText("/p/Old").assertExists()
    }

    @Test
    fun `a missing recent project shows a message`() = runComposeUiTest {
        readyForProjects(listOf(RecentProject("/p/Gone", "Gone")))
        start()

        onNodeWithText("Gone").performClick()

        val text = "\"Gone\" can't be opened: its folder or project file is gone."
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Gone").assertExists()

        onNodeWithText("Remove from list").performClick()
        waitUntil(timeoutMillis = 5_000) { settings.current.recentProjects.isEmpty() }
        onNodeWithText("No projects yet.").assertExists()
    }

    @Test
    fun `close project returns to the start screen`() = runComposeUiTest {
        readyForProjects()
        start()
        createProject("Weekly")

        onNodeWithText("Close project").performClick()

        onNodeWithText("New project").assertExists()
        onNodeWithText("Recent projects").assertExists()
    }

    private val eventUrl = "https://www.start.gg/tournament/weekly-13/event/street-fighter-6"
    private val sf6 = MatchDetails(game = "Street Fighter 6")
    private val loadedEvent = StartggEvent(
        url = eventUrl,
        name = "Weekly #13 – Street Fighter 6",
        sets = listOf(
            StartggSet("101", sf6.copy(round = "Winners Final", player1 = "Alice", player2 = "Bob", characters1 = "Ryu", characters2 = "Ken")),
            StartggSet("102", sf6.copy(round = "Losers Final", player1 = "Carol", player2 = "Dave")),
        ),
        characters = listOf("Ken", "Ryu"),
    )

    private fun ComposeUiTest.openStoredProject(project: Project) {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = project
        start()
        onNodeWithText("Weekly").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("All changes saved").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `pasting an event link loads and saves its matches`() = runComposeUiTest {
        readyForProjects()
        start()
        createProject("Weekly")

        onNodeWithTag("startgg-event-link").performTextInput("$eventUrl/overview")
        onNodeWithText(StartggMessages.LOAD_MATCHES).performClick()

        waitUntil(timeoutMillis = 5_000) { projects.projects["/projects/Weekly"]?.startggEvent != null }
        assertEquals(loadedEvent, projects.projects["/projects/Weekly"]?.startggEvent)
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("startgg-set-102").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Winners Final – Alice (Ryu) vs Bob (Ken)").assertExists()
        onNodeWithTag("missing-characters-102").assertTextEquals("No characters reported")
        onNodeWithTag("startgg-event-link").assertTextContains(eventUrl)
        onNodeWithText(StartggMessages.REFRESH).assertExists()
        onAllNodesWithText(StartggMessages.LOAD_MATCHES).assertCountEquals(0)
    }

    @Test
    fun `refresh reloads the matches and keeps match marks`() = runComposeUiTest {
        val marks = listOf(
            Match(VodPosition("v1", 10_000), VodPosition("v1", 600_000), loadedEvent.sets[0].details, startggSetId = "101"),
            // Player 2 was typed by hand.
            Match(
                VodPosition("v1", 700_000), VodPosition("v2", 50_000), MatchDetails(round = "Losers Final", player2 = "Dave (typed)"),
                startggSetId = "102", edited = listOf(MatchField.PLAYER2),
            ),
        )
        openStoredProject(Project(name = "Weekly", startggEvent = loadedEvent, matches = marks))
        onNodeWithTag("missing-characters-102").assertExists()
        resultsFixed = true

        onNodeWithText(StartggMessages.REFRESH).performClick()

        val fixed = loadedEvent.sets[1].copy(details = loadedEvent.sets[1].details.copy(player2 = "Dan", characters1 = "Ken", characters2 = "Ryu"))
        waitUntil(timeoutMillis = 5_000) { projects.projects["/p/Weekly"]?.startggEvent?.sets?.getOrNull(1) == fixed }
        saves.awaitIdle()
        // Same positions; match 2 takes the fixed set's fields except the one typed by hand.
        val refreshed = listOf(marks[0], marks[1].copy(details = fixed.details.copy(player2 = "Dave (typed)")))
        assertEquals(refreshed, projects.projects["/p/Weekly"]?.matches)
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("missing-characters-102").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Losers Final – Carol (Ken) vs Dan (Ryu)").assertExists()
    }

    @Test
    fun `the description header is saved and the preview follows it`() = runComposeUiTest {
        val vod = v3.copy(download = DownloadState.DONE)
        val matches = listOf(
            Match(VodPosition("3", 10_000), VodPosition("3", 764_500), loadedEvent.sets[0].details, startggSetId = "101"),
            Match(VodPosition("3", 800_000), VodPosition("3", 861_000)),
            Match(VodPosition("3", 900_000), VodPosition("3", 960_000)),
        )
        openStoredProject(Project(name = "Weekly", vods = listOf(vod), matches = matches))

        onNodeWithTag("description-header").performScrollTo().performTextInput("Weekly #13")

        saves.awaitIdle()
        val stored = projects.projects["/p/Weekly"]!!
        assertEquals("Weekly #13", stored.descriptionHeader)
        val text = "Weekly #13\n\n0:00 Winners Final – Alice (Ryu) vs Bob (Ken)\n12:34 Match 2\n13:35 Match 3\n"
        assertEquals(text, DescriptionBuilder.build(stored).text)
        onNodeWithTag("description-preview").assertTextEquals(text.removeSuffix("\n"))
        onAllNodesWithTag("description-warning-0").assertCountEquals(0)

        onNodeWithTag("description-copy").performScrollTo().performClick()

        assertEquals(listOf(text), clipboard)
    }

    @Test
    fun `a failed refresh keeps the loaded matches`() = runComposeUiTest {
        openStoredProject(Project(name = "Weekly", startggEvent = loadedEvent))
        startggDown = true

        onNodeWithText(StartggMessages.REFRESH).performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(StartggMessages.LOAD_OFFLINE).fetchSemanticsNodes().isNotEmpty() }
        saves.awaitIdle()
        assertEquals(loadedEvent, projects.projects["/p/Weekly"]?.startggEvent)
        onNodeWithTag("startgg-set-101").assertExists()
        onNodeWithTag("startgg-set-102").assertExists()
    }

    private companion object {
        const val EVENT_ANSWER = """{"data":{"event":{"id":7,"name":"Street Fighter 6","tournament":{"name":"Weekly #13"},""" +
            """"videogame":{"name":"Street Fighter 6","displayName":"Street Fighter 6",""" +
            """"characters":[{"id":1,"name":"Ryu"},{"id":2,"name":"Ken"}]}}}}"""

        private fun sets(vararg sets: String) =
            """{"data":{"event":{"sets":{"pageInfo":{"totalPages":1},"nodes":[${sets.joinToString(",")}]}}}}"""

        private fun set(id: Int, round: String, p1: String, p2: String, games: String) =
            """{"id":$id,"fullRoundText":"$round","slots":[{"entrant":{"id":${id}1,"name":"$p1"}},""" +
                """{"entrant":{"id":${id}2,"name":"$p2"}}],"games":$games}"""

        private fun picks(id: Int, character1: Int, character2: Int) =
            """[{"orderNum":1,"selections":[{"entrant":{"id":${id}1},"selectionValue":$character1},""" +
                """{"entrant":{"id":${id}2},"selectionValue":$character2}]}]"""

        val SETS_ANSWER = sets(
            set(101, "Winners Final", "Alice", "Bob", picks(101, 1, 2)),
            set(102, "Losers Final", "Carol", "Dave", "null"),
        )

        // The organizers fixed set 102: the right opponent, and the characters reported.
        val FIXED_SETS_ANSWER = sets(
            set(101, "Winners Final", "Alice", "Bob", picks(101, 1, 2)),
            set(102, "Losers Final", "Carol", "Dan", picks(102, 2, 1)),
        )
    }

    private fun ComposeUiTest.openRecent(name: String) {
        onNodeWithText(name).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("All changes saved").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `pick vods from the channel and save them in broadcast order`() = runComposeUiTest {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = Project(name = "Weekly")
        start()
        openRecent("Weekly")

        onNodeWithText("Pick VODs").performClick()
        waitForText("Weekly pt 3")
        onNodeWithTag("vod-3").performClick() // newest first in the list, ticked first
        onNodeWithTag("vod-1").performClick()
        onNodeWithText("Save selection (2 VODs)").performClick()

        waitUntil(timeoutMillis = 5_000) { projects.projects["/p/Weekly"]?.vods?.size == 2 }
        assertEquals(listOf(v1, v3), projects.projects["/p/Weekly"]?.vods)
        onNodeWithTag("picked-1").assert(hasAnyDescendant(hasText("1."))).assert(hasAnyDescendant(hasText("About 5 days left on Twitch")))
        onNodeWithTag("picked-3").assert(hasAnyDescendant(hasText("2.")))
        onNodeWithText("All changes saved").assertExists()
    }

    @Test
    fun `changing the selection asks before removing a vod with marks`() = runComposeUiTest {
        val mark = Match(VodPosition("3", 0), VodPosition("3", 60_000))
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = Project(name = "Weekly", vods = listOf(v1, v3), matches = listOf(mark))
        start()
        openRecent("Weekly")

        onNodeWithText("Change VODs").performClick()
        waitForText("Weekly pt 3")
        onNodeWithTag("vod-3").assertIsOn()
        onNodeWithTag("vod-3").performClick()
        onNodeWithText("Save selection (1 VOD)").performClick()
        onNodeWithText("\"Weekly pt 3\" has 1 match mark.").assertExists()
        onNodeWithText("Remove and delete marks").performClick()

        waitUntil(timeoutMillis = 5_000) { projects.projects["/p/Weekly"]?.vods?.size == 1 }
        assertEquals(Project(name = "Weekly", vods = listOf(v1)), projects.projects["/p/Weekly"])
        onAllNodesWithTag("picked-3").assertCountEquals(0)
    }

    @Test
    fun `cancel leaves the project as it was`() = runComposeUiTest {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = Project(name = "Weekly", vods = listOf(v1))
        start()
        openRecent("Weekly")

        onNodeWithText("Change VODs").performClick()
        waitForText("Weekly pt 3")
        onNodeWithTag("vod-3").performClick()
        onNodeWithText("Cancel").performClick()

        onNodeWithTag("picked-1").assertExists()
        onAllNodesWithTag("picked-3").assertCountEquals(0)
        saves.awaitIdle()
        assertEquals(listOf(v1), projects.projects["/p/Weekly"]?.vods)
    }

    @Test
    fun `retention setting changes days left and is saved`() = runComposeUiTest {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = Project(name = "Weekly", vods = listOf(v1))
        start()

        onNodeWithText("Settings").performClick()
        onNodeWithText("60 days (Twitch Partners, or with Turbo or Prime)").performClick()
        waitUntil(timeoutMillis = 5_000) { settings.current.twitchRetentionDays == 60 }
        onNodeWithText("Back").performClick()
        openRecent("Weekly")

        onNodeWithTag("picked-1").assert(hasAnyDescendant(hasText("About 58 days left on Twitch")))
    }

    /** Answers with [results] (Done by default); a VOD in [held] keeps "downloading" until its gate completes. */
    private class FakeFetcher : VodFetcher {
        val results = ConcurrentHashMap<String, FetchResult>()
        val held = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
        val fetched = CopyOnWriteArrayList<String>()
        val stopped = CopyOnWriteArrayList<String>()
        val discarded = CopyOnWriteArrayList<String>()

        override suspend fun fetch(folder: String, vod: Vod, onProgress: (DownloadProgress) -> Unit, onChecking: () -> Unit): FetchResult {
            fetched += vod.id
            try {
                held[vod.id]?.await()
            } catch (e: CancellationException) {
                stopped += vod.id
                throw e
            }
            return results[vod.id] ?: FetchResult.Done("vods/${vod.id}.mp4", MediaInfo(5_000))
        }

        override fun discard(folder: String, vodId: String) {
            discarded += vodId
        }

        override fun partialBytes(folder: String, vodId: String): Long = 0
    }

    private val fetcher = FakeFetcher()
    private val readyTools = VideoToolsReport(VideoTool.entries.associateWith { ToolStatus.Ready("1") })

    private fun ComposeUiTest.openForDownloads(
        project: Project,
        tools: VideoToolsReport = readyTools,
        disk: DiskSpace = DiskSpace { Long.MAX_VALUE },
    ) {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = project
        setContent {
            AppRoot(
                info, tools, accounts, settings, projects, picker, saves, browser,
                channelVideos = channel, clock = Clock { now }, zone = ZoneId.of("Europe/Berlin"),
                fetcher = fetcher, diskSpace = disk,
            )
        }
        waitForStatuses()
        openRecent("Weekly")
    }

    private fun stored(id: String) = projects.projects["/p/Weekly"]?.vods?.firstOrNull { it.id == id }

    private fun rowButton(id: String, label: String) = hasText(label) and hasAnyAncestor(hasTestTag("download-$id"))

    @Test
    fun `download all downloads every vod and saves the result`() = runComposeUiTest {
        openForDownloads(Project(name = "Weekly", vods = listOf(v1, v3)))

        onNodeWithText(DownloadMessages.DOWNLOAD_ALL).performClick()

        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.DONE && stored("3")?.download == DownloadState.DONE }
        assertEquals(listOf("1", "3"), fetcher.fetched)
        assertEquals(v1.copy(download = DownloadState.DONE, localFile = "vods/1.mp4", media = MediaInfo(5_000), lengthMillis = 5_000), stored("1"))
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(DownloadMessages.downloaded(MediaInfo(5_000))).fetchSemanticsNodes().size == 2 }
        onAllNodesWithText(DownloadMessages.DOWNLOAD_ALL).assertCountEquals(0)
    }

    @Test
    fun `pause, resume and cancel a download`() = runComposeUiTest {
        fetcher.held["1"] = CompletableDeferred()
        openForDownloads(Project(name = "Weekly", vods = listOf(v1)))

        onNode(rowButton("1", DownloadMessages.DOWNLOAD)).performClick()
        waitUntil(timeoutMillis = 5_000) { fetcher.fetched.size == 1 && stored("1")?.download == DownloadState.DOWNLOADING }
        onNodeWithText(DownloadMessages.CLOSE_HINT).assertExists()

        onNode(rowButton("1", DownloadMessages.PAUSE)).performClick()
        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.PAUSED }
        waitForText(DownloadMessages.PAUSED)
        assertEquals(listOf("1"), fetcher.stopped)

        onNode(rowButton("1", DownloadMessages.RESUME)).performClick()
        waitUntil(timeoutMillis = 5_000) { fetcher.fetched.size == 2 && stored("1")?.download == DownloadState.DOWNLOADING }

        onNode(rowButton("1", DownloadMessages.CANCEL)).performClick()
        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.NOT_STARTED && fetcher.discarded == listOf("1") }
        assertEquals(listOf("1", "1"), fetcher.stopped)
        waitForText(DownloadMessages.NOT_DOWNLOADED)
    }

    @Test
    fun `not enough disk space warns before downloading`() = runComposeUiTest {
        openForDownloads(Project(name = "Weekly", vods = listOf(v1)), disk = DiskSpace { 1 })

        onNode(rowButton("1", DownloadMessages.DOWNLOAD)).performClick()
        waitForText(DownloadMessages.DISK_TITLE)
        // One hour, plus room for the finished copy.
        onNodeWithText(
            "These downloads need about 6.0 GB, but only 0.0 GB is free on this disk. Free up space or download fewer VODs.",
        ).assertExists()
        onNodeWithText(DownloadMessages.DISK_CANCEL).performClick()
        onAllNodesWithText(DownloadMessages.DISK_TITLE).assertCountEquals(0)
        saves.awaitIdle()
        assertEquals(DownloadState.NOT_STARTED, stored("1")?.download)
        assertTrue(fetcher.fetched.isEmpty())

        onNode(rowButton("1", DownloadMessages.DOWNLOAD)).performClick()
        waitForText(DownloadMessages.DISK_TITLE)
        onNodeWithText(DownloadMessages.DISK_ANYWAY).performClick()
        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.DONE }
        assertEquals(listOf("1"), fetcher.fetched)
    }

    @Test
    fun `reopening a project continues its unfinished downloads`() = runComposeUiTest {
        openForDownloads(Project(name = "Weekly", vods = listOf(v1.copy(download = DownloadState.DOWNLOADING))), disk = DiskSpace { 1 })

        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.DONE }
        assertEquals(listOf("1"), fetcher.fetched)
        onAllNodesWithText(DownloadMessages.DISK_TITLE).assertCountEquals(0)
    }

    @Test
    fun `closing the project stops its downloads`() = runComposeUiTest {
        fetcher.held["1"] = CompletableDeferred()
        openForDownloads(Project(name = "Weekly", vods = listOf(v1.copy(download = DownloadState.DOWNLOADING))))
        waitUntil(timeoutMillis = 5_000) { fetcher.fetched.isNotEmpty() }

        onNodeWithText("Close project").performClick()

        waitUntil(timeoutMillis = 5_000) { fetcher.stopped == listOf("1") }
        saves.awaitIdle()
        assertEquals(DownloadState.DOWNLOADING, stored("1")?.download)
        assertTrue(fetcher.discarded.isEmpty())
    }

    @Test
    fun `a missing download tool says so`() = runComposeUiTest {
        val noYtDlp = VideoToolsReport(readyTools.statuses + (VideoTool.YT_DLP to ToolStatus.Missing("/tools/yt-dlp")))
        openForDownloads(Project(name = "Weekly", vods = listOf(v1)), tools = noYtDlp)

        onNode(rowButton("1", DownloadMessages.DOWNLOAD)).performClick()

        waitForText(ToolMessages.stepBlocked(VideoTool.YT_DLP, ToolStatus.Missing("/tools/yt-dlp")))
        saves.awaitIdle()
        assertTrue(fetcher.fetched.isEmpty())
        assertEquals(DownloadState.NOT_STARTED, stored("1")?.download)
    }

    @Test
    fun `an expired vod says so`() = runComposeUiTest {
        fetcher.results["1"] = FetchResult.Unavailable
        openForDownloads(Project(name = "Weekly", vods = listOf(v1)))

        onNode(rowButton("1", DownloadMessages.DOWNLOAD)).performClick()

        waitUntil(timeoutMillis = 5_000) { stored("1")?.download == DownloadState.EXPIRED }
        waitForText(DownloadMessages.EXPIRED)
        onNode(rowButton("1", DownloadMessages.TRY_AGAIN)).assertExists()
    }

    // Two downloaded VODs; the downloaded files are a bit shorter than Twitch said.
    private val editorProject = Project(
        name = "Weekly",
        vods = listOf(
            v1.copy(download = DownloadState.DONE, localFile = "vods/a.mp4", media = MediaInfo(600_000)),
            v3.copy(download = DownloadState.DONE, localFile = "vods/b.mp4", media = MediaInfo(240_000)),
        ),
    )

    // A keyframe every 2 s in every VOD.
    private val everyTwoSeconds: (String, TimelineVod) -> List<Long>? = { _, vod -> (0 until vod.durationMillis / 2_000).map { it * 2_000_000 } }

    private fun ComposeUiTest.openForEditor(
        tools: VideoToolsReport = readyTools,
        keyframes: (String, TimelineVod) -> List<Long>? = everyTwoSeconds,
        project: Project = editorProject,
        newPlayer: () -> VideoPlayer,
    ) {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = project
        setContent {
            AppRoot(
                info, tools, accounts, settings, projects, picker, saves, browser,
                channelVideos = channel, clock = Clock { now }, zone = ZoneId.of("Europe/Berlin"),
                newPlayer = newPlayer,
                keyframes = keyframes,
            )
        }
        waitForStatuses()
        openRecent("Weekly")
    }

    @Test
    fun `open editor plays the project's vods`() = runComposeUiTest {
        val player = FakeVideoPlayer()
        openForEditor { player }

        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("editor").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("vod-time").assertTextEquals("VOD 1, 0:00:00.000")
        onNodeWithTag("overall-time").assertTextEquals("0:00:00.000 / 0:14:00.000")
        waitUntil(timeoutMillis = 5_000) { player.calls.isNotEmpty() }
        assertEquals("open ${Path.of("/p/Weekly").resolve("vods/a.mp4")} 0 paused", player.calls.first())

        onNodeWithText(PlayerMessages.FORWARD_30).performClick()
        waitUntil(timeoutMillis = 5_000) {
            onNodeWithTag("overall-time").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString().startsWith("0:00:30.000")
        }

        onNodeWithText(PlayerMessages.BACK).performClick()
        waitForText("All changes saved")
        onAllNodesWithTag("editor").assertCountEquals(0)
        waitUntil(timeoutMillis = 5_000) { player.calls.lastOrNull() == "release" }
    }

    @Test
    fun `the editor needs the video player`() = runComposeUiTest {
        val noVlc = VideoToolsReport(readyTools.statuses + (VideoTool.VLC to ToolStatus.Missing("/tools/vlc")))
        var players = 0
        openForEditor(noVlc) {
            players++
            FakeVideoPlayer()
        }

        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()

        waitForText(ToolMessages.stepBlocked(VideoTool.VLC, ToolStatus.Missing("/tools/vlc")))
        onNodeWithText(PlayerMessages.OPEN_EDITOR).assertExists()
        onAllNodesWithTag("editor").assertCountEquals(0)
        assertEquals(0, players)
    }

    @Test
    fun `a player that can't start says why`() = runComposeUiTest {
        openForEditor { throw IllegalStateException("no plugins") }

        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()

        waitForText("The video player can't start: no plugins")
        onAllNodesWithTag("editor").assertCountEquals(0)
    }

    private fun ComposeUiTest.waitForOverallTime(prefix: String) = waitUntil(timeoutMillis = 5_000) {
        onNodeWithTag("overall-time").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString().startsWith(prefix)
    }

    @Test
    fun `marking a match in the editor saves it`() = runComposeUiTest {
        openForEditor { FakeVideoPlayer() }
        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("editor").fetchSemanticsNodes().isNotEmpty() }
        val vod = editorProject.vods[0].id
        fun stored() = run { saves.awaitIdle(); projects.projects["/p/Weekly"]?.matches }

        // 5 s snaps back to 4 s; 35 s snaps forward to 36 s.
        onNodeWithText(PlayerMessages.FORWARD_5).performClick()
        waitForOverallTime("0:00:05.000")
        onNodeWithText(MarkMessages.MATCH_START).performClick()
        onNodeWithText(PlayerMessages.FORWARD_30).performClick()
        waitForOverallTime("0:00:35.000")
        onNodeWithText(MarkMessages.MATCH_END).performClick()

        waitForText("Match 1 · VOD 1")
        onNodeWithText("0:00:04.000 – 0:00:36.000").assertExists()
        val marked = listOf(Match(VodPosition(vod, 4_000), VodPosition(vod, 36_000)))
        assertEquals(marked, stored())

        onNodeWithText(MarkMessages.DELETE).performClick()
        waitForText(MarkMessages.EMPTY_LIST)
        assertEquals(emptyList(), stored())

        onNodeWithText(MarkMessages.UNDO).performClick()
        waitForText("Match 1 · VOD 1")
        assertEquals(marked, stored())

        // Back in the project and in again: the match is still there, the undo steps are not.
        onNodeWithText(PlayerMessages.BACK).performClick()
        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()
        waitForText("Match 1 · VOD 1")
        onNodeWithText(MarkMessages.UNDO).assertIsNotEnabled()
    }

    @Test
    fun `a vod without a readable keyframe list says so`() = runComposeUiTest {
        var players = 0
        openForEditor(keyframes = { _, vod -> if (vod.vodId == editorProject.vods[1].id) null else listOf(0) }) {
            players++
            FakeVideoPlayer()
        }

        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()

        waitForText(MarkMessages.cutPointsUnreadable(1))
        onAllNodesWithTag("editor").assertCountEquals(0)
        assertEquals(0, players)
    }

    @Test
    fun `dragging a match edge saves on release and ignores marks pressed meanwhile`() = runComposeUiTest {
        val vod = editorProject.vods[0].id
        val match = Match(VodPosition(vod, 4_000), VodPosition(vod, 36_000))
        openForEditor(project = editorProject.copy(matches = listOf(match))) { FakeVideoPlayer() }
        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()
        waitForText("Match 1 · VOD 1")
        // A start set at 2:00 and the playhead at 2:30, clear of the drag below, so O would add a match there.
        repeat(4) { onNodeWithText(PlayerMessages.FORWARD_30).performClick() }
        waitForOverallTime("0:02:00.000")
        onNodeWithText(MarkMessages.MATCH_START).performClick()
        onNodeWithText(PlayerMessages.FORWARD_30).performClick()
        waitForOverallTime("0:02:30.000")
        onNodeWithTag("pending-start").assertExists()

        // The match's end sits at 36 s of 14 min on the bar.
        onNodeWithTag("time-bar").performTouchInput {
            down(percentOffset(36_000f / 840_000, 0.5f))
            moveBy(Offset(30f, 0f))
        }
        onNodeWithTag("editor").performKeyInput { pressKey(Key.O) }
        // Ignored: a match added now would vanish again at the next move of the drag.
        waitForIdle()
        onNodeWithText("Match 2 · VOD 1").assertDoesNotExist()
        onNodeWithTag("time-bar").performTouchInput {
            moveBy(Offset(10f, 0f))
            up()
        }

        saves.awaitIdle()
        val saved = projects.projects["/p/Weekly"]!!.matches
        assertEquals(1, saved.size, "saved: $saved")
        assertEquals(match.start, saved[0].start)
        assertTrue(saved[0].end.millis > 36_000 && saved[0].end.millis % 2_000 == 0L, "saved: $saved")
        // The key pressed during the drag did nothing; the start still waits for its end.
        onNodeWithTag("pending-start").assertExists()
        onNodeWithText(MarkMessages.UNDO).performClick()
        waitUntil(timeoutMillis = 5_000) { saves.awaitIdle(); projects.projects["/p/Weekly"]!!.matches == listOf(match) }
    }

    private val detailsMatch = Match(VodPosition(editorProject.vods[0].id, 4_000), VodPosition(editorProject.vods[0].id, 36_000))

    private fun ComposeUiTest.openDetails() {
        openForEditor(project = editorProject.copy(startggEvent = loadedEvent, matches = listOf(detailsMatch))) { FakeVideoPlayer() }
        onNodeWithText(PlayerMessages.OPEN_EDITOR).performClick()
        waitForText("Match 1 · VOD 1")
        onNodeWithTag("details-1").performClick()
    }

    private fun storedMatches() = run { saves.awaitIdle(); projects.projects["/p/Weekly"]?.matches }

    @Test
    fun `picking a start gg match fills the details and saves them`() = runComposeUiTest {
        openDetails()

        onNodeWithTag("set-search").performTextInput("carol")
        onNodeWithTag("pick-101").assertDoesNotExist()
        onNodeWithTag("pick-102").performClick()

        assertEquals(listOf(detailsMatch.copy(details = loadedEvent.sets[1].details, startggSetId = "102")), storedMatches())
        onNodeWithTag("details-done").performClick()
        onNodeWithTag("match-name-1", useUnmergedTree = true).assertTextEquals("Losers Final – Carol vs Dave")
        onNodeWithTag("missing-details-1", useUnmergedTree = true)
            .assertTextEquals(DetailsMessages.missing(listOf(MatchField.CHARACTERS1, MatchField.CHARACTERS2))!!)
    }

    @Test
    fun `typing a detail saves it`() = runComposeUiTest {
        openDetails()

        // Key by key, as the user types.
        listOf("R", "y", "u").forEach { onNodeWithTag("field-characters1").performTextInput(it) }

        val typed = storedMatches()!!.single()
        assertEquals("Ryu", typed.details.characters1)
        assertEquals(listOf(MatchField.CHARACTERS1), typed.edited)

        // The whole typing is one undo step.
        onNodeWithTag("details-done").performClick()
        onNodeWithText(MarkMessages.UNDO).performClick()
        waitUntil(timeoutMillis = 5_000) { storedMatches() == listOf(detailsMatch) }
    }

    @Test
    fun `the editor keys work again after the details are done`() = runComposeUiTest {
        openDetails()
        onNodeWithTag("field-player1").performTextInput("Alice")
        onNodeWithTag("details-done").performClick()
        waitForIdle()

        onNodeWithTag("editor").performKeyInput { pressKey(Key.I) }

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("pending-start").fetchSemanticsNodes().isNotEmpty() }
    }

    private val exportRequests: MutableList<ExportRequest> = CopyOnWriteArrayList()
    private val shown = mutableListOf<String>()

    private fun ComposeUiTest.openForExport(
        project: Project,
        export: VideoExport,
        tools: VideoToolsReport = readyTools,
        upload: VideoUpload? = null,
        accounts: List<Account> = this@AppRootTest.accounts,
    ) {
        readyForProjects(listOf(RecentProject("/p/Weekly", "Weekly")))
        projects.projects["/p/Weekly"] = project
        setContent {
            AppRoot(
                info, tools, accounts, settings, projects, FolderPicker { _, _ -> "/videos" }, saves, browser,
                channelVideos = channel, clock = Clock { now }, zone = ZoneId.of("Europe/Berlin"),
                export = export, openFolder = { shown += it }, upload = upload,
            )
        }
        waitForStatuses()
        openRecent("Weekly")
    }

    private val exportable = Project(
        name = "Weekly",
        vods = listOf(v3.copy(download = DownloadState.DONE)),
        matches = listOf(Match(VodPosition("3", 10_000), VodPosition("3", 70_000))),
    )

    @Test
    fun `save locally exports to the picked folder and saves the title`() = runComposeUiTest {
        openForExport(exportable, VideoExport { request, onProgress ->
            exportRequests += request
            onProgress(ExportProgress.Cutting(1, 1, 0.5))
            ExportResult.Done("/videos/Weekly 13.mp4", "/videos/Weekly 13-description.txt", 60_000, 1, emptyList())
        })

        onNodeWithTag("export-title").performScrollTo().performTextInput("Weekly 13")
        onNodeWithTag("export-save").performScrollTo().performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("export-show").fetchSemanticsNodes().isNotEmpty() }
        val request = exportRequests.single()
        assertEquals("/videos", request.outputFolder)
        assertEquals("/p/Weekly", request.projectFolder)
        assertEquals("Weekly 13", request.title)
        onNodeWithTag("export-message").assertTextEquals(ExportMessages.done("Weekly 13.mp4", 60_000, 1))
        saves.awaitIdle()
        val stored = projects.projects["/p/Weekly"]!!
        assertEquals("Weekly 13", stored.exportTitle)
        assertEquals(ExportRecord("/videos/Weekly 13.mp4", 60_000), stored.lastExport)
        assertEquals(listOf(ToolVersion("ffmpeg", "1"), ToolVersion("ffprobe", "1")), stored.toolVersions)

        onNodeWithTag("export-show").performScrollTo().performClick()

        assertEquals(listOf("/videos/Weekly 13.mp4"), shown)
    }

    @Test
    fun `cancel stops the export`() = runComposeUiTest {
        val stopped = CompletableDeferred<Unit>()
        openForExport(exportable, VideoExport { _, onProgress ->
            onProgress(ExportProgress.Joining(0.95))
            try {
                Thread.sleep(60_000)
            } catch (e: InterruptedException) {
                stopped.complete(Unit)
                throw e
            }
            error("not cancelled")
        })

        onNodeWithTag("export-save").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(ExportMessages.JOINING).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("export-cancel").performScrollTo().performClick()

        waitUntil(timeoutMillis = 5_000) { stopped.isCompleted }
        onNodeWithTag("export-message").assertTextEquals(ExportMessages.CANCELLED)
        onNodeWithTag("export-save").assertExists()
        saves.awaitIdle()
        assertNull(projects.projects["/p/Weekly"]!!.lastExport)
    }

    @Test
    fun `export says why it can't start`() = runComposeUiTest {
        val noFfmpeg = VideoToolsReport(readyTools.statuses + (VideoTool.FFMPEG to ToolStatus.Missing("/tools/ffmpeg")))
        openForExport(exportable, VideoExport { request, _ ->
            exportRequests += request
            ExportResult.Failed("unexpected")
        }, noFfmpeg)

        onNodeWithTag("export-save").performScrollTo().performClick()

        onNodeWithTag("export-message").assertTextEquals(ToolMessages.stepBlocked(VideoTool.FFMPEG, ToolStatus.Missing("/tools/ffmpeg")))
        assertEquals(emptyList(), exportRequests)
    }

    @Test
    fun `export waits for a match`() = runComposeUiTest {
        openForExport(exportable.copy(matches = emptyList()), VideoExport { _, _ -> ExportResult.Failed("unexpected") })

        onNodeWithTag("export-save").performScrollTo().assertIsNotEnabled()
        onNodeWithTag("export-blocked").assertTextEquals(ExportMessages.NOTHING_TO_EXPORT)
    }

    private val uploads: MutableList<UploadRecord> = CopyOnWriteArrayList()

    private val exportsWeekly = VideoExport { request, _ ->
        exportRequests += request
        ExportResult.Done("/videos/Weekly.mp4", "/videos/Weekly-description.txt", 60_000, 1, emptyList())
    }

    private fun storedProject() = run { saves.awaitIdle(); projects.projects["/p/Weekly"]!! }

    private fun ComposeUiTest.waitForTag(tag: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private val unfinished = UploadRecord("/videos/Weekly.mp4", "/videos/Weekly-description.txt", "Weekly", sessionUrl = "https://up/s1")

    @Test
    fun `upload exports to the picked folder then uploads privately and links to studio`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        var storedAfterSession: String? = null
        openForExport(exportable, exportsWeekly, upload = VideoUpload { record, onSession, onProgress ->
            uploads += record
            onSession("https://up/s1")
            storedAfterSession = projects.projects["/p/Weekly"]?.upload?.sessionUrl
            onProgress(UploadProgress(10, 20))
            UploadResult.Done("vid1")
        })

        onNodeWithTag("export-upload").performScrollTo().performClick()

        waitForTag("upload-studio")
        assertEquals("/videos", exportRequests.single().outputFolder)
        assertEquals(UploadRecord("/videos/Weekly.mp4", "/videos/Weekly-description.txt", "Weekly", Visibility.PRIVATE), uploads.single())
        assertEquals("https://up/s1", storedAfterSession)
        val stored = storedProject()
        assertEquals(unfinished.copy(videoId = "vid1"), stored.upload)
        assertEquals(ExportRecord("/videos/Weekly.mp4", 60_000), stored.lastExport)
        onNodeWithTag("export-message").assertTextEquals(UploadMessages.done("Weekly", Visibility.PRIVATE))
        onNodeWithTag("export-show").assertExists()
        onNodeWithTag("upload-studio").performScrollTo().performClick()
        assertEquals("https://studio.youtube.com/video/vid1/edit", opened.last())
    }

    @Test
    fun `the chosen visibility is sent`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        openForExport(exportable, exportsWeekly, upload = VideoUpload { record, _, _ ->
            uploads += record
            UploadResult.Done("vid1")
        })

        onNodeWithTag("visibility-unlisted").performScrollTo().performClick()
        onNodeWithTag("export-upload").performScrollTo().performClick()

        waitForTag("upload-studio")
        assertEquals(Visibility.UNLISTED, uploads.single().visibility)
        onNodeWithTag("export-message").assertTextEquals(UploadMessages.done("Weekly", Visibility.UNLISTED))
    }

    @Test
    fun `upload asks to connect youtube first`() = runComposeUiTest {
        openForExport(exportable, exportsWeekly, upload = VideoUpload { record, _, _ ->
            uploads += record
            UploadResult.Done("vid1")
        })

        onNodeWithTag("export-upload").performScrollTo().performClick()

        onNodeWithTag("export-message").assertTextEquals(UploadMessages.CONNECT_FIRST)
        waitUntil(timeoutMillis = 10_000) { opened.any { it.startsWith(YoutubeAuth.AUTH_URL) } }
        assertEquals(emptyList(), exportRequests)
        assertEquals(emptyList(), uploads)
    }

    @Test
    fun `upload is not offered without google keys`() = runComposeUiTest {
        val noGoogle = Accounts.create(AppInfo.from("1.2.3", twitchClientId = "x"), store, TwitchAuth("cid", fakeHttp, Clock { 1_000 }), StartggApi(fakeHttp))
        openForExport(exportable, exportsWeekly, upload = VideoUpload { _, _, _ -> UploadResult.Done("vid1") }, accounts = noGoogle)

        onNodeWithTag("export-upload").performScrollTo().assertIsNotEnabled()
        onNodeWithTag("upload-blocked").assertTextEquals(UploadMessages.NOT_AVAILABLE)
    }

    @Test
    fun `an unfinished upload resumes after reopening the project`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        openForExport(exportable.copy(upload = unfinished), exportsWeekly, upload = VideoUpload { record, _, _ ->
            uploads += record
            UploadResult.Done("vid1")
        })

        onNodeWithTag("export-message").assertTextEquals(UploadMessages.notFinished("Weekly"))
        onNodeWithTag("upload-resume").performScrollTo().performClick()

        waitForTag("upload-studio")
        assertEquals(unfinished, uploads.single())
        assertEquals(emptyList(), exportRequests)
        assertEquals(unfinished.copy(videoId = "vid1"), storedProject().upload)
    }

    @Test
    fun `pause stops the upload and keeps it resumable`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        var cancelled = false
        openForExport(exportable, exportsWeekly, upload = VideoUpload { _, onSession, _ ->
            onSession("https://up/s1")
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        })

        onNodeWithTag("export-upload").performScrollTo().performClick()
        waitForTag("upload-pause")
        onNodeWithTag("upload-step").assertTextEquals(UploadMessages.STARTING)
        onNodeWithTag("upload-pause").performScrollTo().performClick()

        waitForTag("upload-resume")
        onNodeWithTag("export-message").assertTextEquals(UploadMessages.PAUSED)
        waitUntil(timeoutMillis = 5_000) { cancelled }
        assertEquals("https://up/s1", storedProject().upload?.sessionUrl)
    }

    @Test
    fun `quota exceeded says so and can resume later`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        openForExport(exportable, exportsWeekly, upload = VideoUpload { _, onSession, _ ->
            onSession("https://up/s1")
            UploadResult.Stopped(UploadMessages.QUOTA_EXCEEDED)
        })

        onNodeWithTag("export-upload").performScrollTo().performClick()

        waitForTag("upload-resume")
        onNodeWithTag("export-message").assertTextEquals(UploadMessages.QUOTA_EXCEEDED)
        onNodeWithTag("upload-discard").assertExists()
        assertEquals(unfinished, storedProject().upload)
    }

    @Test
    fun `a title youtube refuses is caught before export`() = runComposeUiTest {
        connect(AccountKind.YOUTUBE, "FGC Hamburg")
        openForExport(exportable.copy(exportTitle = "Weekly <13>"), exportsWeekly, upload = VideoUpload { record, _, _ ->
            uploads += record
            UploadResult.Done("vid1")
        })

        onNodeWithTag("export-upload").performScrollTo().performClick()

        onNodeWithTag("export-message").assertTextEquals(UploadMessages.TITLE_ANGLE_BRACKETS)
        assertEquals(emptyList(), exportRequests)
        assertEquals(emptyList(), uploads)
    }

    @Test
    fun `discard forgets the upload`() = runComposeUiTest {
        openForExport(exportable.copy(upload = unfinished), exportsWeekly, upload = VideoUpload { _, _, _ -> UploadResult.Done("vid1") })

        onNodeWithTag("upload-discard").performScrollTo().performClick()

        onAllNodesWithTag("upload-resume").assertCountEquals(0)
        assertNull(storedProject().upload)
    }

    @Test
    fun `saving locally over the uploaded video forgets its upload`() = runComposeUiTest {
        openForExport(exportable.copy(upload = unfinished.copy(videoId = "vid1")), exportsWeekly, upload = VideoUpload { _, _, _ -> UploadResult.Done("vid2") })
        onNodeWithTag("upload-studio").assertExists()

        onNodeWithTag("export-save").performScrollTo().performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("upload-studio").fetchSemanticsNodes().isEmpty() }
        onNodeWithTag("export-message").assertTextEquals(ExportMessages.done("Weekly.mp4", 60_000, 1))
        assertNull(storedProject().upload)
    }
}
