package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.project.Project
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportNamesTest {
    @Test
    fun `the title is the export title, or the project name while none is typed`() {
        assertEquals("Weekly #12 – SF6", ExportNames.title(Project(name = "Weekly", exportTitle = " Weekly #12 – SF6 ")))
        assertEquals("Weekly", ExportNames.title(Project(name = "Weekly", exportTitle = "  ")))
    }

    @Test
    fun `file names are safe on mac and windows`() {
        assertEquals("Weekly #12- SF6 - Top 8.mp4", ExportNames.video("Weekly #12: SF6 / Top 8"))
        assertEquals("Weekly #12- SF6 - Top 8-description.txt", ExportNames.description("Weekly #12: SF6 / Top 8"))
        assertEquals("CON-.mp4", ExportNames.video("CON"))
        // No hidden files and nothing empty.
        assertEquals("hidden.mp4", ExportNames.video(".hidden"))
        assertEquals("export.mp4", ExportNames.video("..."))
        assertEquals("export-description.txt", ExportNames.description(""))
    }
}
