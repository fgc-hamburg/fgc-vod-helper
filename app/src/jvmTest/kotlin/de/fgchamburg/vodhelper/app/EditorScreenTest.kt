package de.fgchamburg.vodhelper.app

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import de.fgchamburg.vodhelper.core.details.DetailsMessages
import de.fgchamburg.vodhelper.core.marking.Edge
import de.fgchamburg.vodhelper.core.marking.MarkMessages
import de.fgchamburg.vodhelper.core.marking.MatchBlock
import de.fgchamburg.vodhelper.core.player.FrameRate
import de.fgchamburg.vodhelper.core.player.PlaybackState
import de.fgchamburg.vodhelper.core.player.PlayerMessages
import de.fgchamburg.vodhelper.core.player.Timeline
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.VodPosition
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

    private fun ComposeUiTest.show(
        state: PlaybackState = paused,
        blocks: List<MatchBlock> = emptyList(),
        pendingStart: Long? = null,
        message: String? = null,
        canUndo: Boolean = true,
        edgeNear: (Long, Long) -> Pair<Int, Edge>? = { _, _ -> null },
        matches: List<Match> = emptyList(),
        detailsPanel: (@Composable (Modifier) -> Unit)? = null,
    ) = setContent {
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
                blocks = blocks,
                pendingStart = pendingStart,
                markMessage = message,
                canUndo = canUndo,
                onMarkStart = { calls += "start" },
                onMarkEnd = { calls += "end" },
                onUndo = { calls += "undo" },
                onDelete = { calls += "delete $it" },
                edgeNear = edgeNear,
                onEdgeDrag = { index, edge, global -> calls += "drag $index $edge $global" },
                onEdgeDragEnd = { calls += "drag end" },
                matches = matches,
                onDetails = { calls += "details $it" },
                detailsPanel = detailsPanel,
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

    // Match 1 is in VOD 1, match 2 in VOD 2 (which starts at 10:00 on the time bar).
    private val two = listOf(MatchBlock(0, 0, 154_000, 300_000), MatchBlock(1, 1, 610_000, 700_000))

    @Test
    fun `mark buttons and keys call back`() = runComposeUiTest {
        show()
        waitForIdle()

        onNodeWithText(MarkMessages.MATCH_START).performClick()
        onNodeWithText(MarkMessages.MATCH_END).performClick()
        onNodeWithText(MarkMessages.UNDO).performClick()
        onNodeWithTag("editor").performKeyInput {
            pressKey(Key.I)
            pressKey(Key.O)
            pressKey(Key.Z)
            withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) }
            withKeyDown(Key.MetaLeft) { pressKey(Key.Z) }
            // Not ours: Cmd+O, Cmd+I, redo.
            withKeyDown(Key.MetaLeft) {
                pressKey(Key.O)
                pressKey(Key.I)
                withKeyDown(Key.ShiftLeft) { pressKey(Key.Z) }
            }
        }

        assertEquals(listOf("start", "end", "undo", "start", "end", "undo", "undo"), calls)
    }

    @Test
    fun `undo is off with nothing to undo`() = runComposeUiTest {
        show(canUndo = false)

        onNodeWithText(MarkMessages.UNDO).assertIsNotEnabled()
    }

    @Test
    fun `lists each match with start, end and length`() = runComposeUiTest {
        show(blocks = two)

        onNodeWithText("Match 1 · VOD 1").assertExists()
        onNodeWithText("0:02:34.000 – 0:05:00.000").assertExists()
        onNodeWithText("Length 0:02:26.000").assertExists()
        onNodeWithText("Match 2 · VOD 2").assertExists()
        onNodeWithText("0:10:10.000 – 0:11:40.000").assertExists()
        onNodeWithText("Length 0:01:30.000").assertExists()
        onNodeWithText(MarkMessages.EMPTY_LIST).assertDoesNotExist()
    }

    @Test
    fun `an empty list says how to mark, and a set start and a refusal show`() = runComposeUiTest {
        show(pendingStart = 154_000, message = MarkMessages.ACROSS_VODS)

        onNodeWithText(MarkMessages.EMPTY_LIST).assertExists()
        onNodeWithTag("pending-start").assertTextEquals(MarkMessages.pendingStart(154_000))
        onNodeWithTag("mark-message").assertTextEquals(MarkMessages.ACROSS_VODS)
    }

    @Test
    fun `clicking a match jumps to its start and delete removes it`() = runComposeUiTest {
        show(blocks = two)

        onNodeWithTag("match-2").performClick()
        onNode(hasText(MarkMessages.DELETE) and hasAnyAncestor(hasTestTag("match-1"))).performClick()

        assertEquals(listOf("seek 610000", "delete 0"), calls)
    }

    // The block edge at the middle of the bar, 10:00.
    private val edgeInMiddle: (Long, Long) -> Pair<Int, Edge>? = { global, reach -> if (abs(global - 600_000) <= reach) 0 to Edge.END else null }

    @Test
    fun `dragging a block edge moves that mark instead of the playhead`() = runComposeUiTest {
        show(blocks = listOf(MatchBlock(0, 0, 300_000, 600_000)), edgeNear = edgeInMiddle)

        onNodeWithTag("time-bar").performTouchInput { swipe(center, percentOffset(0.75f, 0.5f)) }

        assertTrue(seeks.isEmpty(), "calls: $calls")
        val drags = calls.filter { it.startsWith("drag 0 END ") }.map { it.removePrefix("drag 0 END ").toLong() }
        assertTrue(drags.isNotEmpty(), "calls: $calls")
        assertNear(900_000, drags.last())
        assertEquals("drag end", calls.last())
    }

    @Test
    fun `a click on a block edge without moving seeks`() = runComposeUiTest {
        show(blocks = listOf(MatchBlock(0, 0, 300_000, 600_000)), edgeNear = edgeInMiddle)

        onNodeWithTag("time-bar").performTouchInput { click(center) }

        assertEquals(1, calls.size, "calls: $calls")
        assertNear(600_000, seeks.single())
    }

    private val twoMatches = listOf(
        Match(
            VodPosition("1", 154_000), VodPosition("1", 300_000),
            MatchDetails("Street Fighter 6", "Winners Final", "Alice", "Bob", "Ryu", "Ken"), startggSetId = "101",
        ),
        Match(VodPosition("2", 10_000), VodPosition("2", 100_000), MatchDetails(player1 = "Alice")),
    )

    @Test
    fun `a match row shows its name and what is missing`() = runComposeUiTest {
        show(blocks = two, matches = twoMatches)

        onNodeWithTag("match-name-1", useUnmergedTree = true).assertTextEquals("Winners Final – Alice (Ryu) vs Bob (Ken)")
        onNodeWithTag("missing-details-1", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("match-name-2", useUnmergedTree = true).assertTextEquals("Alice vs ?")
        onNodeWithTag("missing-details-2", useUnmergedTree = true).assertTextEquals("Missing: game, round, player 1's characters, player 2, player 2's characters")
    }

    @Test
    fun `a match without details has no name line`() = runComposeUiTest {
        show(blocks = two, matches = twoMatches.map { it.copy(details = MatchDetails()) })

        onNodeWithTag("match-name-1", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("missing-details-1", useUnmergedTree = true).assertTextEquals("Missing: game, round, player 1, player 1's characters, player 2, player 2's characters")
    }

    @Test
    fun `details button opens the match's details`() = runComposeUiTest {
        show(blocks = two, matches = twoMatches)

        onNodeWithTag("details-2").assertTextEquals(DetailsMessages.DETAILS)
        onNodeWithTag("details-2").performClick()

        assertEquals(listOf("details 1"), calls)
    }

    @Test
    fun `while details are open the panel replaces the list and keys are off`() = runComposeUiTest {
        show(blocks = two, matches = twoMatches, detailsPanel = { Text("The details", it.testTag("details-panel")) })
        waitForIdle()

        onNodeWithTag("match-panel").assertDoesNotExist()
        onNodeWithTag("details-panel").assertTextEquals("The details")
        onNodeWithTag("editor").performKeyInput {
            pressKey(Key.I)
            pressKey(Key.O)
            pressKey(Key.Spacebar)
            pressKey(Key.DirectionRight)
            pressKey(Key.Comma)
            withKeyDown(Key.MetaLeft) { pressKey(Key.Z) }
        }
        assertEquals(emptyList(), calls)

        // The player buttons still work.
        onNodeWithText(PlayerMessages.PLAY).performClick()
        assertEquals(listOf("toggle"), calls)
    }
}
