package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import de.fgchamburg.vodhelper.core.http.FakeHttpClient
import de.fgchamburg.vodhelper.core.http.HttpResponse
import de.fgchamburg.vodhelper.core.project.InMemoryProjectStore
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.settings.AppSettings
import de.fgchamburg.vodhelper.core.settings.InMemorySettingsStore
import de.fgchamburg.vodhelper.core.settings.RecentProject
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import de.fgchamburg.vodhelper.core.twitch.TwitchAuth
import kotlinx.coroutines.awaitCancellation
import de.fgchamburg.vodhelper.core.tools.ToolStatus
import de.fgchamburg.vodhelper.core.tools.VideoTool
import de.fgchamburg.vodhelper.core.tools.VideoToolsReport
import de.fgchamburg.vodhelper.core.tools.YtDlpUpdateResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppRootTest {
    private val info = AppInfo.from("1.2.3", twitchClientId = "x", googleClientId = "g", googleClientSecret = "s")
    private val store = InMemorySecretStore()
    private val opened = mutableListOf<String>()
    private val browser = BrowserOpener { opened += it }
    private val uri = "https://www.twitch.tv/activate?device-code=ABCDEFGH"
    private var refreshAnswer = HttpResponse(200, """{"access_token":"acc2","expires_in":14000,"refresh_token":"ref2"}""")
    private var approve = true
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
            StartggApi.API_URL ->
                if (req.headers.toMap()["Authorization"] in listOf("Bearer wrong", "Bearer expired")) {
                    HttpResponse(400, """{"success":false,"message":"Invalid authentication token"}""")
                } else {
                    HttpResponse(200, """{"data":{"currentUser":{"id":7,"slug":"user/abc","player":{"gamerTag":"Renato"}}}}""")
                }
            else -> HttpResponse(404, "{}")
        }
    }
    private val accounts = Accounts.create(info, store, TwitchAuth("cid", fakeHttp, Clock { 1_000 }), StartggApi(fakeHttp))
    private val settings = InMemorySettingsStore()
    private val projects = InMemoryProjectStore()
    private val picker = FolderPicker { _, _ -> "/projects" }
    private val saves = SaveQueue()

    private fun connect(kind: AccountKind, name: String) =
        accounts.first { it.kind == kind }.save(AccountCredential(name, "secret", null, expiresAtEpochSeconds = 1_000_000))

    private fun ComposeUiTest.start() {
        setContent { AppRoot(info, tools = null, accounts = accounts, settings = settings, projects = projects, pickFolder = picker, saves = saves, openBrowser = browser) }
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
    fun `connect opens the sign-in dialog`() = runComposeUiTest {
        start()

        onAllNodesWithText("Connect")[2].performClick()
        onNodeWithText("Connect YouTube").assertExists()
        onNodeWithText("OK").performClick()
        waitForStatuses()
        onAllNodesWithText("Connect YouTube").assertCountEquals(0)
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
}
