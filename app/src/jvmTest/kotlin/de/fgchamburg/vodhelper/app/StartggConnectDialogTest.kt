package de.fgchamburg.vodhelper.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.startgg.StartggApi
import de.fgchamburg.vodhelper.core.startgg.StartggConnectState
import de.fgchamburg.vodhelper.core.startgg.StartggMessages
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StartggConnectDialogTest {
    @Test
    fun `link opens the developer settings`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent { StartggConnectDialog(StartggConnectState.Entering(), "", {}, { opened += it }, {}, {}) }

        onNodeWithText(StartggMessages.STEPS).assertExists()
        onNodeWithText(StartggMessages.OPEN_TOKEN_PAGE).performClick()
        assertEquals(listOf(StartggApi.TOKEN_PAGE_URL), opened)
    }

    @Test
    fun `connect is disabled until a token is pasted`() = runComposeUiTest {
        var token by mutableStateOf(" ")
        var submitted = 0
        setContent { StartggConnectDialog(StartggConnectState.Entering(), token, {}, {}, { submitted++ }, {}) }
        onNodeWithText(StartggMessages.CONNECT).assertIsNotEnabled()

        token = "tok"
        onNodeWithText(StartggMessages.CONNECT).assertIsEnabled().performClick()
        assertEquals(1, submitted)
    }

    @Test
    fun `the token is hidden`() = runComposeUiTest {
        setContent { StartggConnectDialog(StartggConnectState.Entering(), "secret-token", {}, {}, {}, {}) }

        // Masked fields are marked as passwords; the screen shows dots instead of the text.
        onNodeWithTag("startgg-token").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    }

    @Test
    fun `shows why a token was refused`() = runComposeUiTest {
        setContent { StartggConnectDialog(StartggConnectState.Entering(StartggMessages.REJECTED), "wrong", {}, {}, {}, {}) }

        onNodeWithText(StartggMessages.REJECTED).assertExists()
    }

    @Test
    fun `checking can't be sent twice`() = runComposeUiTest {
        setContent { StartggConnectDialog(StartggConnectState.Checking, "tok", {}, {}, {}, {}) }

        onNodeWithText(StartggMessages.CHECKING).assertExists()
        onNodeWithText(StartggMessages.CONNECT).assertIsNotEnabled()
    }

    @Test
    fun `connected shows the user name`() = runComposeUiTest {
        var closed = 0
        setContent { StartggConnectDialog(StartggConnectState.Connected("Renato"), "tok", {}, {}, {}, { closed++ }) }

        onNodeWithText("Connected as Renato").assertExists()
        onNodeWithText(StartggMessages.DONE).performClick()
        assertEquals(1, closed)
    }
}
