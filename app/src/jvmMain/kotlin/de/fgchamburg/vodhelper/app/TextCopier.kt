package de.fgchamburg.vodhelper.app

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Puts text on the clipboard; false when the clipboard refused it. */
fun interface TextCopier {
    fun copy(text: String): Boolean
}

object SystemTextCopier : TextCopier {
    // A failure only leaves out "Copied": the text is also shown on screen, where it can be selected and copied by hand.
    override fun copy(text: String): Boolean =
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }.isSuccess
}
