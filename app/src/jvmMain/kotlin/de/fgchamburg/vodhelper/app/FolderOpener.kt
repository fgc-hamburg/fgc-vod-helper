package de.fgchamburg.vodhelper.app

import de.fgchamburg.vodhelper.core.tools.HostOs
import java.awt.Desktop
import java.io.File

/** Shows a file in the system's file manager. Tests pass a fake. */
fun interface FolderOpener {
    fun show(file: String)
}

object SystemFolderOpener : FolderOpener {
    // Failures are ignored: the export message also names the file.
    override fun show(file: String) {
        runCatching {
            when (HostOs.current()) {
                // Opens Finder with the file selected.
                HostOs.MAC -> ProcessBuilder("open", "-R", file).start()
                HostOs.WINDOWS -> ProcessBuilder("explorer.exe", "/select,", file).start()
                else -> Desktop.getDesktop().open(File(file).parentFile)
            }
        }
    }
}
