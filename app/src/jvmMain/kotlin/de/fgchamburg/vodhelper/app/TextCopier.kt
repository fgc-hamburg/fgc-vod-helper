package de.fgchamburg.vodhelper.app

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Puts text on the clipboard. */
fun interface TextCopier {
    fun copy(text: String)
}

object SystemTextCopier : TextCopier {
    // Failures are ignored: the text is also shown on screen, where it can be selected and copied by hand.
    override fun copy(text: String) {
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
    }
}
