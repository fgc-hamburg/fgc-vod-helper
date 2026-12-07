package de.fgchamburg.vodhelper.core.youtube

import de.fgchamburg.vodhelper.core.project.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UploadProtocolTest {
    @Test
    fun `metadata carries title, description and visibility`() {
        assertEquals(
            """{"snippet":{"title":"Weekly \"13\"","description":"Line 1\nA – B"},"status":{"privacyStatus":"private"}}""",
            UploadProtocol.metadataJson("Weekly \"13\"", "Line 1\nA – B", Visibility.PRIVATE),
        )
        assertEquals(
            """{"snippet":{"title":"T","description":""},"status":{"privacyStatus":"unlisted"}}""",
            UploadProtocol.metadataJson("T", "", Visibility.UNLISTED),
        )
        assertEquals(
            """{"snippet":{"title":"T","description":""},"status":{"privacyStatus":"public"}}""",
            UploadProtocol.metadataJson("T", "", Visibility.PUBLIC),
        )
    }

    @Test
    fun `ranges`() {
        assertEquals("bytes 0-262143/614400", UploadProtocol.contentRange(0, 262_143, 614_400))
        assertEquals("bytes */614400", UploadProtocol.statusRange(614_400))
    }

    @Test
    fun `received bytes come from the range header`() {
        assertEquals(1000, UploadProtocol.receivedBytes("bytes=0-999"))
        assertEquals(0, UploadProtocol.receivedBytes(null))
        assertEquals(0, UploadProtocol.receivedBytes("garbage"))
        assertEquals(0, UploadProtocol.receivedBytes("bytes=0-x"))
    }

    @Test
    fun `video id from the video resource`() {
        assertEquals("abc", UploadProtocol.videoId("""{"kind":"youtube#video","id":"abc"}"""))
        assertNull(UploadProtocol.videoId("{}"))
        assertNull(UploadProtocol.videoId("<html>"))
    }

    @Test
    fun `error reason and message`() {
        val body = """{"error":{"code":403,"message":"The request cannot be completed because you have exceeded your quota.","errors":[{"reason":"quotaExceeded"}]}}"""
        assertEquals("quotaExceeded", UploadProtocol.errorReason(body))
        assertEquals(
            "The request cannot be completed because you have exceeded your quota.",
            UploadProtocol.errorMessage(body),
        )
        assertNull(UploadProtocol.errorReason("<html>"))
        assertNull(UploadProtocol.errorMessage("<html>"))
        assertNull(UploadProtocol.errorReason("{}"))
    }

    @Test
    fun `studio link`() {
        assertEquals("https://studio.youtube.com/video/abc/edit", UploadProtocol.studioUrl("abc"))
    }

    @Test
    fun `metadata problems are named before uploading`() {
        assertNull(UploadProtocol.metadataProblem("Weekly 13", "Line 1\nA – B"))
        assertEquals("Type a video title before uploading.", UploadProtocol.metadataProblem("  ", "d"))
        assertEquals(
            "YouTube allows titles of up to 100 characters. This one has 101.",
            UploadProtocol.metadataProblem("a".repeat(101), "d"),
        )
        assertNull(UploadProtocol.metadataProblem("a".repeat(100), "d"))
        assertEquals("YouTube doesn't allow < or > in the title.", UploadProtocol.metadataProblem("a <b", "d"))
        assertEquals("YouTube doesn't allow < or > in the description.", UploadProtocol.metadataProblem("t", "a > b"))
        assertEquals(
            "The description is too long for YouTube (it allows 5000 bytes; this one has 5002).",
            UploadProtocol.metadataProblem("t", "é".repeat(2501)),
        )
    }
}
