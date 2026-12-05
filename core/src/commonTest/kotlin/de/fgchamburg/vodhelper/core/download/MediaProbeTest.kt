package de.fgchamburg.vodhelper.core.download

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.MediaInfo
import de.fgchamburg.vodhelper.core.project.VideoSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaProbeTest {
    // ffprobe 7.1 on a 3 s testsrc 320×180 30 fps + sine 48 kHz stereo AAC fixture.
    private val realOutput = """
        {
            "programs": [

            ],
            "stream_groups": [

            ],
            "streams": [
                { "index": 0, "codec_name": "h264", "codec_type": "video", "width": 320, "height": 180, "pix_fmt": "yuv420p", "r_frame_rate": "30/1" },
                { "index": 1, "codec_name": "aac", "codec_type": "audio", "sample_rate": "48000", "channels": 2, "r_frame_rate": "0/0" }
            ],
            "format": { "duration": "3.000000" }
        }
    """.trimIndent()

    @Test
    fun commands() {
        assertEquals(
            listOf(
                "/tools/ffprobe", "-v", "error",
                "-show_entries", "format=duration:stream=index,codec_type,codec_name,width,height,r_frame_rate,pix_fmt,sample_rate,channels",
                "-of", "json", "/p/vods/1.mp4",
            ),
            MediaProbe.infoCommand("/tools/ffprobe", "/p/vods/1.mp4"),
        )
        assertEquals(
            listOf(
                "/tools/ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "packet=pts_time,flags", "-of", "csv=p=0", "/p/vods/1.mp4",
            ),
            MediaProbe.keyframesCommand("/tools/ffprobe", "/p/vods/1.mp4"),
        )
    }

    @Test
    fun `reads length, picture and sound from ffprobe's output`() {
        assertEquals(
            MediaInfo(3000, VideoSettings("h264", 320, 180, "30/1", "yuv420p"), AudioSettings("aac", 48000, 2)),
            MediaProbe.parseInfo(realOutput),
        )
    }

    @Test
    fun `no audio stream`() {
        val output = """{"streams":[{"index":0,"codec_name":"h264","codec_type":"video","width":1920,"height":1080,""" +
            """"pix_fmt":"yuv420p","r_frame_rate":"60/1"}],"format":{"duration":"9131.016667"}}"""
        assertEquals(MediaInfo(9_131_016, VideoSettings("h264", 1920, 1080, "60/1", "yuv420p"), null), MediaProbe.parseInfo(output))
    }

    @Test
    fun `a warning before the json is ignored`() {
        assertEquals(3000L, MediaProbe.parseInfo("[mov,mp4] stream 1: some warning\n$realOutput\n")?.durationMillis)
    }

    @Test
    fun `garbage or no duration is null`() {
        assertNull(MediaProbe.parseInfo(""))
        assertNull(MediaProbe.parseInfo("not json at all"))
        assertNull(MediaProbe.parseInfo("{ broken"))
        assertNull(MediaProbe.parseInfo("""{"streams":[],"format":{}}"""))
        assertNull(MediaProbe.parseInfo("""{"streams":[],"format":{"duration":"N/A"}}"""))
    }

    @Test
    fun `keyframe lines`() {
        val lines = listOf("0.000000,K__", "0.133333,___", "0.066667,___", "1.000000,K__", "1.033333,___", "2.000000,K__", "N/A,K__", "")
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), lines.mapNotNull { MediaProbe.keyframeMicros(it) })
    }

    @Test
    fun `decimals to microseconds without floating point`() {
        assertEquals(3_000_000, MediaProbe.micros("3.000000"))
        assertEquals(12_500_000, MediaProbe.micros("12.5"))
        assertEquals(-21_333, MediaProbe.micros("-0.021333"))
        assertEquals(7_000_000, MediaProbe.micros("7"))
        assertEquals(1_234_567, MediaProbe.micros("1.2345678"))
        assertNull(MediaProbe.micros("N/A"))
        assertNull(MediaProbe.micros(""))
        assertNull(MediaProbe.micros("1e3"))
        assertNull(MediaProbe.micros("1."))
    }
}
