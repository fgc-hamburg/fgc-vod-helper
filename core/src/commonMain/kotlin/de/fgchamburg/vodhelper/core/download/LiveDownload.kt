package de.fgchamburg.vodhelper.core.download

/** What a VOD's download is doing right now. Memory only; project.json keeps DownloadState. */
sealed interface LiveDownload {
    data object Waiting : LiveDownload

    data object Starting : LiveDownload

    data class Running(val progress: DownloadProgress) : LiveDownload

    data object Checking : LiveDownload

    data object Retrying : LiveDownload

    data class Problem(val message: String) : LiveDownload
}
