package de.fgchamburg.vodhelper.core.tools

/** Keeps downloads and "Check for update" from using yt-dlp at the same time: an update deletes the copy it replaces. */
class YtDlpGate {
    private var downloads = 0
    private var updating = false

    /** False while an update runs. */
    @Synchronized
    fun tryStartDownload(): Boolean {
        if (updating) return false
        downloads++
        return true
    }

    @Synchronized
    fun endDownload() {
        check(downloads > 0) { "no download is running" }
        downloads--
    }

    /** False while any download runs, or another update. */
    @Synchronized
    fun tryStartUpdate(): Boolean {
        if (updating || downloads > 0) return false
        updating = true
        return true
    }

    @Synchronized
    fun endUpdate() {
        updating = false
    }

    val downloading: Boolean
        @Synchronized get() = downloads > 0
}
