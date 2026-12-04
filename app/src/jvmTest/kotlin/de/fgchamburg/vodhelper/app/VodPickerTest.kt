package de.fgchamburg.vodhelper.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import de.fgchamburg.vodhelper.core.twitch.ChannelVideos
import de.fgchamburg.vodhelper.core.twitch.VideoListResult
import de.fgchamburg.vodhelper.core.vods.VodLabels
import kotlinx.coroutines.CompletableDeferred
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class VodPickerTest {
    private val v1 = Vod("1", "Weekly pt 1", "2026-11-14T09:00:00Z", 3_600_000, "https://t/1.jpg")
    private val v2 = Vod("2", "Last week", "2026-11-07T18:00:00Z", 2_710_000, "")
    private val v3 = Vod("3", "Weekly pt 3", "2026-11-14T13:00:05Z", 7_503_000, "https://t/3.jpg")

    // One day and a second after v1 started.
    private val now = 1_794_646_800L + 86_400 + 1
    private val labels = VodLabels(ZoneId.of("Europe/Berlin"))
    private val loaded = java.util.Collections.synchronizedList(mutableListOf<String>()) // loaded off the UI thread
    private val thumbnails = ThumbnailLoader { url -> loaded += url; ImageBitmap(16, 9) }
    private var saved: List<Vod>? = null
    private var cancelled = 0

    private fun ComposeUiTest.picker(project: Project, channel: ChannelVideos?) = setContent {
        VodPicker(project, channel, { vod, onTwitch -> labels.row(vod, 7, now, onTwitch) }, thumbnails, { saved = it }, { cancelled++ })
    }

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private val listed = ChannelVideos { VideoListResult.Listed(listOf(v3, v1, v2)) }

    @Test
    fun `shows each broadcast with thumbnail, title, date, length and days left`() = runComposeUiTest {
        picker(Project(name = "p"), listed)
        waitForText("Weekly pt 3")

        onNodeWithTag("vod-3").assert(hasText("Sat 14 Nov 2026, 14:00 · 2:05:03"))
        onNodeWithTag("vod-3").assert(hasText("About 6 days left on Twitch"))
        onNodeWithTag("vod-1").assert(hasText("Sat 14 Nov 2026, 10:00 · 1:00:00"))
        onNodeWithTag("vod-1").assert(hasText("About 5 days left on Twitch"))
        onNodeWithTag("vod-2").assert(hasText("Twitch has probably deleted it already"))
        for (id in listOf("1", "3")) {
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("thumbnail-$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        }
        onNodeWithTag("thumbnail-2", useUnmergedTree = true).assertDoesNotExist() // Twitch has none for it
        assertEquals(setOf("https://t/1.jpg", "https://t/3.jpg"), loaded.toSet())
    }

    @Test
    fun `ticking and saving gives the ticked vods`() = runComposeUiTest {
        picker(Project(name = "p"), listed)
        waitForText("Weekly pt 3")

        onNodeWithText("Save selection (0 VODs)").assertExists()
        onNodeWithTag("vod-3").performClick()
        onNodeWithTag("vod-2").performClick()
        onNodeWithTag("vod-2").performClick()
        onNodeWithTag("vod-1").performClick()
        onNodeWithTag("vod-3").assertIsOn()
        onNodeWithTag("vod-2").assertIsOff()
        onNodeWithText("Save selection (2 VODs)").performClick()

        assertEquals(setOf("1", "3"), saved?.map { it.id }?.toSet())
    }

    @Test
    fun `starts from the project's vods and keeps ones twitch no longer lists`() = runComposeUiTest {
        val gone = Vod("0", "Old stream", "2026-11-14T08:00:00Z", 1_000)
        picker(Project(name = "p", vods = listOf(gone, v1)), ChannelVideos { VideoListResult.Listed(listOf(v3, v1)) })
        waitForText("Old stream")

        onNodeWithTag("vod-0").assertIsOn()
        onNodeWithTag("vod-1").assertIsOn()
        onNodeWithTag("vod-3").assertIsOff()
        onNodeWithTag("vod-0").assert(hasText("No longer on Twitch"))
        onNodeWithTag("vod-0").performClick()
        onNodeWithText("Save selection (1 VOD)").performClick()

        assertEquals(listOf(v1), saved)
    }

    @Test
    fun `removing a vod with match marks asks first`() = runComposeUiTest {
        val marks = listOf(Match(VodPosition("3", 0), VodPosition("3", 60_000)), Match(VodPosition("3", 90_000), VodPosition("3", 120_000)))
        picker(Project(name = "p", vods = listOf(v1, v3), matches = marks), listed)
        waitForText("Weekly pt 3")

        onNodeWithTag("vod-3").performClick()
        onNodeWithText("Save selection (1 VOD)").performClick()

        onNodeWithText("Remove VODs with match marks?").assertExists()
        onNodeWithText("\"Weekly pt 3\" has 2 match marks.").assertExists()
        assertNull(saved)

        onNodeWithText("Keep them").performClick()
        onAllNodesWithText("Remove VODs with match marks?").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        onNodeWithTag("vod-3").assertIsOff() // the ticks stay as the user left them
        assertNull(saved)

        onNodeWithText("Save selection (1 VOD)").performClick()
        onNodeWithText("Remove and delete marks").performClick()
        assertEquals(listOf(v1), saved)
    }

    @Test
    fun `removing a vod without marks saves straight away`() = runComposeUiTest {
        picker(Project(name = "p", vods = listOf(v1, v3)), listed)
        waitForText("Weekly pt 3")

        onNodeWithTag("vod-1").performClick()
        onNodeWithText("Save selection (1 VOD)").performClick()

        assertEquals(listOf(v3), saved)
    }

    @Test
    fun `cannot save while loading`() = runComposeUiTest {
        val never = CompletableDeferred<VideoListResult>()
        picker(Project(name = "p"), ChannelVideos { never.await() })

        onNodeWithText("Loading past broadcasts from Twitch…").assertExists()
        onNodeWithText("Save selection (0 VODs)").assertIsNotEnabled()
        onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun `problems say what to do and try again reloads`() = runComposeUiTest {
        val answers = ArrayDeque(
            listOf(
                VideoListResult.Offline,
                VideoListResult.NotConnected,
                VideoListResult.AccessLost,
                VideoListResult.Failed("Twitch answered HTTP 503"),
                VideoListResult.Listed(emptyList()),
                VideoListResult.Listed(listOf(v1)),
            ),
        )
        picker(Project(name = "p"), ChannelVideos { answers.removeFirst() })

        for (
            text in listOf(
                "Couldn't reach Twitch. Check your internet connection and try again.",
                "Twitch isn't connected. Connect it in Settings, then try again.",
                "The app lost access to Twitch. Reconnect it in Settings, then try again.",
                "Couldn't load the past broadcasts: Twitch answered HTTP 503",
                "Twitch has no past broadcasts for this channel. Check that \"Store past broadcasts\" is on in the channel's Twitch settings.",
            )
        ) {
            waitForText(text)
            onNodeWithText("Try again").performClick()
        }
        waitForText("Weekly pt 1")
        onNodeWithText("Save selection (0 VODs)").assertIsEnabled()
    }

    @Test
    fun `a build without twitch says so`() = runComposeUiTest {
        picker(Project(name = "p"), null)
        waitForText("This version of the app can't connect to Twitch.")
    }
}
