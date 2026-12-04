package de.fgchamburg.vodhelper.core.tools

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class VideoToolsLayoutTest {
    private val root: Path = Paths.get("res")

    @Test
    fun `mac paths`() {
        val l = VideoToolsLayout(root, HostOs.MAC)
        assertEquals(root.resolve("ffmpeg/ffmpeg"), l.executable(VideoTool.FFMPEG))
        assertEquals(root.resolve("ffmpeg/ffprobe"), l.executable(VideoTool.FFPROBE))
        assertEquals(root.resolve("yt-dlp/yt-dlp_macos"), l.executable(VideoTool.YT_DLP))
        assertEquals(root.resolve("vlc/lib"), l.vlcLibraryDir)
        assertEquals(root.resolve("vlc/plugins"), l.vlcPluginDir)
        assertFailsWith<IllegalArgumentException> { l.executable(VideoTool.VLC) }
    }

    @Test
    fun `windows paths add exe`() {
        val l = VideoToolsLayout(root, HostOs.WINDOWS)
        assertEquals(root.resolve("ffmpeg/ffmpeg.exe"), l.executable(VideoTool.FFMPEG))
        assertEquals(root.resolve("ffmpeg/ffprobe.exe"), l.executable(VideoTool.FFPROBE))
        assertEquals(root.resolve("yt-dlp/yt-dlp.exe"), l.executable(VideoTool.YT_DLP))
        assertEquals(root.resolve("vlc"), l.vlcLibraryDir)
        assertEquals(root.resolve("vlc/plugins"), l.vlcPluginDir)
    }

    @Test
    fun `vlc libraries load core first`() {
        assertEquals(
            listOf(root.resolve("vlc/lib/libvlccore.dylib"), root.resolve("vlc/lib/libvlc.dylib")),
            VideoToolsLayout(root, HostOs.MAC).vlcLibraries,
        )
        assertEquals(
            listOf(root.resolve("vlc/libvlccore.dll"), root.resolve("vlc/libvlc.dll")),
            VideoToolsLayout(root, HostOs.WINDOWS).vlcLibraries,
        )
    }

    @Test
    fun `fromSystem is null without the property`() {
        val key = VideoToolsLayout.RESOURCES_DIR_PROPERTY
        val saved = System.getProperty(key)
        try {
            System.clearProperty(key)
            assertNull(VideoToolsLayout.fromSystem())
        } finally {
            if (saved != null) System.setProperty(key, saved) else System.clearProperty(key)
        }
    }

    @Test
    fun `updated yt-dlp changes only the yt-dlp path`() {
        val bundled = VideoToolsLayout(root, HostOs.MAC)
        val updated = VideoToolsLayout(root, HostOs.MAC, ytDlpDir = Paths.get("data/2026.11.23"))
        assertEquals(Paths.get("data/2026.11.23/yt-dlp_macos"), updated.executable(VideoTool.YT_DLP))
        assertEquals(bundled.executable(VideoTool.FFMPEG), updated.executable(VideoTool.FFMPEG))
        assertEquals(bundled.executable(VideoTool.FFPROBE), updated.executable(VideoTool.FFPROBE))
        assertEquals(bundled.vlcLibraries, updated.vlcLibraries)
        assertEquals(bundled.vlcPluginDir, updated.vlcPluginDir)
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun `prefers the newer of bundled and updated yt-dlp`() {
        val data = Files.createTempDirectory("yt-dlp-updates")
        try {
            val store = YtDlpUpdateStore(data)
            val bundled = VideoToolsLayout(root, HostOs.MAC)
            assertEquals(bundled, bundled.withPreferredYtDlp(store, "2026.10.26"), "nothing installed")

            data.resolve("2026.11.23").createDirectories().resolve("yt-dlp_macos").createFile()
            data.resolve("current.txt").writeText("2026.11.23\n")
            assertEquals(data.resolve("2026.11.23"), bundled.withPreferredYtDlp(store, "2026.10.26").ytDlpDir)
            assertEquals(bundled, bundled.withPreferredYtDlp(store, "2026.11.23"), "same version: bundled")
            assertEquals(bundled, bundled.withPreferredYtDlp(store, "2026.12.01"), "newer app release: bundled")

            data.resolve("current.txt").writeText("../../somewhere")
            assertEquals(bundled, bundled.withPreferredYtDlp(store, "2026.10.26"), "marker isn't a version")
            data.resolve("current.txt").writeText("2026.11.30")
            assertEquals(bundled, bundled.withPreferredYtDlp(store, "2026.10.26"), "marker names a missing folder")
        } finally {
            data.deleteRecursively()
        }
    }
}
