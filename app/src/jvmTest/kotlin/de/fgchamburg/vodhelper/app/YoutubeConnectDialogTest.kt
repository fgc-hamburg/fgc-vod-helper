package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.youtube.YoutubeMessages
import de.fgchamburg.vodhelper.core.youtube.YoutubeSignInState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class YoutubeConnectDialogTest {
    @Test
    fun `while waiting the sign-in page can be opened again`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            YoutubeConnectDialog(YoutubeSignInState.WaitingForBrowser("https://accounts.google.com/x"), { opened += it }, {}, {})
        }

        onNodeWithText(YoutubeMessages.WAITING).assertExists()
        onNodeWithText(YoutubeMessages.OPEN_BROWSER).performClick()
        assertEquals(listOf("https://accounts.google.com/x"), opened)
    }

    @Test
    fun `connected shows the channel name`() = runComposeUiTest {
        setContent { YoutubeConnectDialog(YoutubeSignInState.Connected("FGC Hamburg"), {}, {}, {}) }

        onNodeWithText("Connected as FGC Hamburg").assertExists()
        onNodeWithText(YoutubeMessages.DONE).assertExists()
    }

    @Test
    fun `failure offers to try again`() = runComposeUiTest {
        var again = 0
        setContent { YoutubeConnectDialog(YoutubeSignInState.Failed(YoutubeMessages.DENIED), {}, { again++ }, {}) }

        onNodeWithText(YoutubeMessages.DENIED).assertExists()
        onNodeWithText(YoutubeMessages.TRY_AGAIN).performClick()
        assertEquals(1, again)
    }
}
