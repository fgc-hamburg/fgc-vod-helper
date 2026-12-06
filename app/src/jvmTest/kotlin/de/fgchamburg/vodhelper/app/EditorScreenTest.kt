package de.fgchamburg.vodhelper.app

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.player.TimelineVod
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorScreenTest {
    private val timeline = Timeline(
        listOf(
            TimelineVod("1", "vods/1.mp4", 600_000, FrameRate(30, 1)),
            TimelineVod("2", "vods/2.mp4", 240_000, FrameRate(30, 1)),
            TimelineVod("3", "vods/3.mp4", 360_000, FrameRate(30, 1)),
        ),
    )
    private val paused = PlaybackState(positionMillis = 720_000, playing = false)

    // Every callback, as text: "toggle", "jump -5000", "previous", "next", "seek 600000", "back".
    private val calls = mutableListOf<String>()
    private val seeks get() = calls.filter { it.startsWith("seek ") }.map { it.removePrefix("seek ").toLong() }

    private fun ComposeUiTest.show(state: PlaybackState = paused) = setContent {
        AppTheme {
            EditorScreen(
                projectName = "Weekly",
                timeline = timeline,
                state = state,
                frame = null,
                onTogglePlay = { calls += "toggle" },
                onSeek = { calls += "seek $it" },
                onJump = { calls += "jump $it" },
                onPreviousFrame = { calls += "previous" },
                onNextFrame = { calls += "next" },
                onBack = { calls += "back" },
            )
        }
    }

    private fun assertNear(expected: Long, actual: Long) =
        assertTrue(abs(expected - actual) <= expected / 100, "expected about $expected, was $actual")

    @Test
    fun `shows the video, the time bar and the controls`() = runComposeUiTest {
        show()

        onNodeWithTag("video").assertExists()
        onNodeWithTag("time-bar").assertExists()
        listOf("VOD 1", "VOD 2", "VOD 3").forEach { onNodeWithText(it).assertExists() }
        listOf(
            PlayerMessages.BACK, PlayerMessages.BACK_30, PlayerMessages.BACK_5, PlayerMessages.PREVIOUS_FRAME, PlayerMessages.PLAY,
            PlayerMessages.NEXT_FRAME, PlayerMessages.FORWARD_5, PlayerMessages.FORWARD_30,
        ).forEach { onNodeWithText(it).assertExists() }
        onNodeWithText("Weekly").assertExists()
        onNodeWithText(PlayerMessages.KEYS).assertExists()
    }

    @Test
    fun `shows the overall time and the vod time`() = runComposeUiTest {
        show()

        onNodeWithTag("overall-time").assertTextEquals("0:12:00.000 / 0:20:00.000")
        onNodeWithTag("vod-time").assertTextEquals("VOD 2, 0:02:00.000")
    }

    @Test
    fun `the play button says pause while playing`() = runComposeUiTest {
        show(paused.copy(playing = true))

        onNodeWithText(PlayerMessages.PAUSE).assertExists()
        onNodeWithText(PlayerMessages.PLAY).assertDoesNotExist()
    }

    @Test
    fun `buttons jump, step and play`() = runComposeUiTest {
        show()

        onNodeWithText(PlayerMessages.BACK_30).performClick()
        onNodeWithText(PlayerMessages.BACK_5).performClick()
        onNodeWithText(PlayerMessages.FORWARD_5).performClick()
        onNodeWithText(PlayerMessages.FORWARD_30).performClick()
        onNodeWithText(PlayerMessages.PREVIOUS_FRAME).performClick()
        onNodeWithText(PlayerMessages.NEXT_FRAME).performClick()
        onNodeWithText(PlayerMessages.PLAY).performClick()
        onNodeWithText(PlayerMessages.BACK).performClick()

        assertEquals(
            listOf("jump -30000", "jump -5000", "jump 5000", "jump 30000", "previous", "next", "toggle", "back"),
            calls,
        )
    }

    @Test
    fun `keys jump, step and play`() = runComposeUiTest {
        show()
        waitForIdle()

        // The editor has the keys as soon as it opens, without a click.
        onNodeWithTag("editor").assertIsFocused()
        onNodeWithTag("editor").performKeyInput {
            pressKey(Key.Spacebar)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
            withKeyDown(Key.ShiftLeft) {
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionLeft)
            }
            pressKey(Key.Comma)
            pressKey(Key.Period)
        }
        assertEquals(listOf("toggle", "jump 5000", "jump -5000", "jump 30000", "jump -30000", "previous", "next"), calls)

        // Clicking a button or the time bar doesn't take the keys away from the editor.
        calls.clear()
        onNodeWithText(PlayerMessages.FORWARD_5).performClick()
        onNodeWithTag("time-bar").performTouchInput { click(center) }
        onNodeWithTag("editor").assertIsFocused()
        onNodeWithTag("editor").performKeyInput { pressKey(Key.Spacebar) }
        assertEquals("toggle", calls.last())
        assertEquals("jump 5000", calls.first())
    }

    @Test
    fun `clicking the time bar seeks`() = runComposeUiTest {
        show()

        onNodeWithTag("time-bar").performTouchInput { click(center) }
        assertEquals(1, seeks.size)
        assertNear(600_000, seeks.single())

        onNodeWithTag("time-bar").performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        assertEquals(2, seeks.size)
        assertNear(300_000, seeks.last())
    }

    @Test
    fun `dragging the time bar seeks`() = runComposeUiTest {
        show()

        onNodeWithTag("time-bar").performTouchInput { swipe(centerLeft, centerRight) }

        assertTrue(seeks.size > 2, "seeks: $seeks")
        assertEquals(seeks.sorted(), seeks)
        assertNear(1_200_000, seeks.last())
    }
}
