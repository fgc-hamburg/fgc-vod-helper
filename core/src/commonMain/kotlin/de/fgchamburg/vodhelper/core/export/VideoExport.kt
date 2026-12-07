package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectNames

/** Export [project] (from [projectFolder]) as `<title>.mp4` and `<title>-description.txt` into [outputFolder]. */
data class ExportRequest(val projectFolder: String, val project: Project, val outputFolder: String) {
    val title: String get() = ExportNames.title(project)
}

sealed interface ExportProgress {
    /** 0..1 over the whole export. */
    val overall: Double

    /** Reading where each VOD can be cut (rebuilding a missing keyframe list reads the whole file). */
    data object Preparing : ExportProgress {
        override val overall: Double get() = 0.0
    }

    /** Cutting match [index] (1-based) of [count]. */
    data class Cutting(val index: Int, val count: Int, override val overall: Double) : ExportProgress

    data class Joining(override val overall: Double) : ExportProgress

    data object Checking : ExportProgress {
        override val overall: Double get() = 1.0
    }
}

sealed interface ExportResult {
    /** [video] and [description] are absolute paths; [reencodedVods] as in [ExportPlan.reencodedVods]. */
    data class Done(
        val video: String,
        val description: String,
        val lengthMillis: Long,
        val matches: Int,
        val reencodedVods: List<String>,
    ) : ExportResult

    data class Failed(val message: String) : ExportResult
}

/** Writes an export. Tests use a fake. */
fun interface VideoExport {
    /**
     * Blocking. Interrupting the calling thread stops it, removes what it wrote and throws InterruptedException.
     * Never leaves a half-written video: the video appears under its name only once it is complete and checked.
     */
    fun export(request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult
}

object ExportNames {
    /** The export title, or the project name while none is typed. */
    fun title(project: Project): String = project.exportTitle.trim().ifEmpty { project.name.trim() }

    /** A file name base safe on macOS and Windows; "export" when nothing usable is left. */
    fun fileBase(title: String): String = ProjectNames.folderName(title)?.trimStart('.')?.ifEmpty { null } ?: "export"

    fun video(title: String) = "${fileBase(title)}.mp4"

    fun description(title: String) = "${fileBase(title)}-description.txt"
}
