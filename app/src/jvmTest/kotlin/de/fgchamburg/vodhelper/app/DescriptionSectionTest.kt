package de.fgchamburg.vodhelper.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import de.fgchamburg.vodhelper.core.description.Chapter
import de.fgchamburg.vodhelper.core.description.Description
import de.fgchamburg.vodhelper.core.description.DescriptionMessages
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DescriptionSectionTest {
    private val description = Description(
        "Weekly #13\n\n0:00 Winners Final – Alice (Ryu) vs Bob (Ken)\n0:05 Match 2\n",
        listOf(Chapter(1, 0, 5_000, "Winners Final – Alice (Ryu) vs Bob (Ken)"), Chapter(2, 5_000, 60_000, "Match 2")),
        listOf(DescriptionMessages.tooFewMatches(2), DescriptionMessages.tooShort(1, 5_000)),
    )

    @Test
    fun `shows the whole description`() = runComposeUiTest {
        setContent { DescriptionSection("Weekly #13", description, {}, { true }) }

        onNodeWithTag("description-preview").assertTextEquals("Weekly #13\n\n0:00 Winners Final – Alice (Ryu) vs Bob (Ken)\n0:05 Match 2")
    }

    @Test
    fun `typing the header calls back`() = runComposeUiTest {
        var typed: String? = null
        setContent { DescriptionSection("", description, { typed = it }, { true }) }

        onNodeWithTag("description-header").performTextInput("Weekly #14")

        assertEquals("Weekly #14", typed)
    }

    @Test
    fun `shows the warnings`() = runComposeUiTest {
        setContent { DescriptionSection("Weekly #13", description, {}, { true }) }

        onNodeWithTag("description-warning-0").assertTextEquals(DescriptionMessages.tooFewMatches(2))
        onNodeWithTag("description-warning-1").assertTextEquals(DescriptionMessages.tooShort(1, 5_000))
    }

    @Test
    fun `copy says so only when the clipboard took the text`() = runComposeUiTest {
        var copies = 0
        setContent {
            DescriptionSection("Weekly #13", description, {}) {
                copies++
                copies > 1
            }
        }

        onNodeWithTag("description-copy").performClick()

        // The clipboard refused the first copy.
        assertEquals(1, copies)
        onAllNodesWithText(DescriptionMessages.COPIED).assertCountEquals(0)

        onNodeWithTag("description-copy").performClick()

        assertEquals(2, copies)
        onNodeWithText(DescriptionMessages.COPIED).assertExists()
    }
}
