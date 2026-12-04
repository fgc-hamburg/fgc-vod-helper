package de.fgchamburg.vodhelper.core.tools

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Where each bundled tool sits inside the app's resources folder. [ytDlpDir] is the yt-dlp folder in use:
 * the bundled one, or an updated copy in the app-data folder (see [withPreferredYtDlp]).
 */
data class VideoToolsLayout(val root: Path, val os: HostOs, val ytDlpDir: Path = root.resolve("yt-dlp")) {
    private val exe = if (os == HostOs.WINDOWS) ".exe" else ""
    private val lib = if (os == HostOs.WINDOWS) ".dll" else ".dylib"

    fun executable(tool: VideoTool): Path = when (tool) {
        VideoTool.FFMPEG -> root.resolve("ffmpeg").resolve("ffmpeg$exe")
        VideoTool.FFPROBE -> root.resolve("ffmpeg").resolve("ffprobe$exe")
        VideoTool.YT_DLP -> ytDlpDir.resolve(ytDlpLauncher(os))
        VideoTool.VLC -> throw IllegalArgumentException("${tool.label} is a library, not a program")
    }

    val vlcLibraryDir: Path
        get() = if (os == HostOs.MAC) root.resolve("vlc").resolve("lib") else root.resolve("vlc")

    /** libvlccore first, then libvlc: the order they must be loaded in. */
    val vlcLibraries: List<Path>
        get() = listOf(vlcLibraryDir.resolve("libvlccore$lib"), vlcLibraryDir.resolve("libvlc$lib"))

    val vlcPluginDir: Path
        get() = root.resolve("vlc").resolve("plugins")

    /** Uses the yt-dlp updated from Settings when it is newer than the bundled [bundledVersion]. */
    fun withPreferredYtDlp(store: YtDlpUpdateStore, bundledVersion: String): VideoToolsLayout {
        val updated = store.installed(os) ?: return this
        return if (YtDlpVersions.compare(updated.version, bundledVersion) > 0) copy(ytDlpDir = updated.dir) else this
    }

    companion object {
        const val RESOURCES_DIR_PROPERTY = "compose.application.resources.dir"

        /** yt-dlp's folder build: this launcher sits next to its `_internal/` folder. */
        fun ytDlpLauncher(os: HostOs): String = if (os == HostOs.WINDOWS) "yt-dlp.exe" else "yt-dlp_macos"

        /** The yt-dlp release file holding that folder build (the same one the app bundles). */
        fun ytDlpAsset(os: HostOs): String = if (os == HostOs.WINDOWS) "yt-dlp_win.zip" else "yt-dlp_macos.zip"

        /** From the folder Compose gives the running app; null if unset or the OS isn't supported. */
        fun fromSystem(): VideoToolsLayout? {
            val dir = System.getProperty(RESOURCES_DIR_PROPERTY)?.takeIf { it.isNotBlank() } ?: return null
            val os = HostOs.current() ?: return null
            return VideoToolsLayout(Paths.get(dir), os)
        }
    }
}
