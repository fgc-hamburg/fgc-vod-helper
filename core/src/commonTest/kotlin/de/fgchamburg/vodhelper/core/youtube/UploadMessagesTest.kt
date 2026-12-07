package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.project.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals

class UploadMessagesTest {
    @Test
    fun `progress in gigabytes`() {
        assertEquals(
            "Uploading to YouTube… 3.2 of 9.8 GB (32 %)",
            UploadMessages.uploading(UploadProgress(3_435_973_837, 10_522_669_876)),
        )
    }

    @Test
    fun `progress under a gigabyte in megabytes`() {
        // 12 MiB + 500000 bytes of 600 MiB: 2.08 %.
        assertEquals(
            "Uploading to YouTube… 12 of 600 MB (2 %)",
            UploadMessages.uploading(UploadProgress(13_082_912, 629_145_600)),
        )
    }

    @Test
    fun `done names the visibility`() {
        assertEquals("Uploaded “Weekly” to YouTube as a private video.", UploadMessages.done("Weekly", Visibility.PRIVATE))
    }

    @Test
    fun `visibility labels`() {
        assertEquals("Private", UploadMessages.visibility(Visibility.PRIVATE))
        assertEquals("Unlisted", UploadMessages.visibility(Visibility.UNLISTED))
        assertEquals("Public", UploadMessages.visibility(Visibility.PUBLIC))
    }
}
