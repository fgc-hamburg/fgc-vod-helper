package de.fgchamburg.vodhelper.core

import de.fgchamburg.vodhelper.core.tools.ToolVersionParser
import kotlin.test.Test
import kotlin.test.assertEquals

class BuildConfigTest {
    @Test
    fun `version matches the Gradle property`() {
        // Set by Gradle's test task; other runners (e.g. the IDE's) don't pass it.
        val expected = System.getProperty("app.version") ?: return
        assertEquals(expected, BuildConfig.VERSION)
    }

    @Test
    fun `app info from build config uses the build version`() {
        assertEquals(BuildConfig.VERSION, AppInfo.fromBuildConfig().version)
    }

    @Test
    fun `bundled yt-dlp version is a yt-dlp version`() {
        assertEquals(BuildConfig.BUNDLED_YT_DLP_VERSION, ToolVersionParser.ytDlp(BuildConfig.BUNDLED_YT_DLP_VERSION))
    }
}
