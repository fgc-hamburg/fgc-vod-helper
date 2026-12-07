package de.fgchamburg.vodhelper.core.export

import de.fgchamburg.vodhelper.core.project.AudioSettings
import de.fgchamburg.vodhelper.core.project.VideoSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExportCommandsTest {
    private val fixed = listOf(
        "-map_metadata", "-1", "-map_chapters", "-1",
        "-fflags", "+bitexact", "-flags:v", "+bitexact", "-flags:a", "+bitexact",
    )
    private val head = listOf("ff", "-v", "error", "-nostdin", "-y", "-progress", "pipe:1", "-nostats")

    @Test
    fun `seconds are written with six decimals and no locale`() {
        assertEquals("2.021333", ExportCommands.seconds(2_021_333))
        assertEquals("0.000500", ExportCommands.seconds(500))
        assertEquals("3600.000000", ExportCommands.seconds(3_600_000_000))
        assertEquals("-0.045667", ExportCommands.seconds(-45_667))
    }

    @Test
    fun `video pieces copy the stream from just past the start keyframe`() {
        assertEquals(
            head + listOf("-seek_timestamp", "1", "-ss", "2.021833", "-t", "3.915834", "-i", "in.mp4", "-map", "0:v:0", "-c", "copy") +
                fixed + listOf("-f", "mpegts", "001.ts"),
            ExportCommands.videoCopy("ff", "in.mp4", 2_021_333, 5_937_667, "001.ts"),
        )
    }

    @Test
    fun `a video piece to the end of the file has no length`() {
        val command = ExportCommands.videoCopy("ff", "in.mp4", 2_021_333, null, "001.ts")
        assertFalse("-t" in command)
    }

    @Test
    fun `re-encoded pieces get fixed encoder settings`() {
        val target = VideoSettings("h264", 1920, 1080, "30000/1001", "yuv420p")
        assertEquals(
            head + listOf(
                "-seek_timestamp", "1", "-ss", "3.999500", "-t", "4.000000", "-i", "in.mp4", "-map", "0:v:0",
                "-vf", "scale=1920:1080,fps=30000/1001,format=yuv420p",
                "-c:v", "libopenh264", "-threads", "1", "-b:v", "6M", "-g", "60",
            ) + fixed + listOf("-f", "mpegts", "002.ts"),
            ExportCommands.videoReencode("ff", "in.mp4", 4_000_000, 8_000_000, target, "002.ts"),
        )
    }

    @Test
    fun `a re-encode at the very start does not seek before zero`() {
        val command = ExportCommands.videoReencode("ff", "in.mp4", 0, 2_000_000, VideoSettings("h264", 2, 2, "60/1", "yuv420p"), "o.ts")
        assertEquals(listOf("-ss", "0.000000", "-t", "1.999500"), command.subList(command.indexOf("-ss"), command.indexOf("-ss") + 4))
        assertEquals("120", command[command.indexOf("-g") + 1])
    }

    @Test
    fun `audio pieces are decoded to flac at the target rate`() {
        assertEquals(
            head + listOf(
                "-seek_timestamp", "1", "-ss", "2.021333", "-t", "4.000000", "-i", "in.mp4", "-map", "0:a:0",
                "-c:a", "flac", "-ar", "48000", "-ac", "2",
            ) + fixed + listOf("-f", "flac", "001.flac"),
            ExportCommands.audio("ff", "in.mp4", 2_021_333, 6_021_333, AudioSettings("aac", 48000, 2), "001.flac"),
        )
    }

    @Test
    fun `the join copies the video and encodes the audio once`() {
        assertEquals(
            head + listOf(
                "-f", "concat", "-safe", "0", "-i", "video.txt", "-f", "concat", "-safe", "0", "-i", "audio.txt",
                "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "256k", "-ar", "44100", "-ac", "1", "-threads", "1",
            ) + fixed + listOf("-movflags", "+faststart", "-f", "mp4", "out.part"),
            ExportCommands.join("ff", "video.txt", "audio.txt", AudioSettings("aac", 44100, 1), "out.part"),
        )
    }

    @Test
    fun `end packets are read around the end keyframe`() {
        assertEquals(
            listOf(
                "fp", "-v", "error", "-select_streams", "v:0", "-read_intervals", "3.021000%7.021000",
                "-show_entries", "packet=pts_time,dts_time", "-of", "csv=p=0", "in.mp4",
            ),
            ExportCommands.endPackets("fp", "in.mp4", 6_021_000),
        )
        assertEquals("0.000000%2.500000", ExportCommands.endPackets("fp", "in.mp4", 1_500_000)[6])
    }

    @Test
    fun `a copy stops halfway between the decode times before the end keyframe`() {
        // B-frames: decode order differs from display order, the end keyframe decodes 67 ms before it shows.
        val lines = listOf(
            "5.987667,5.887667",
            "5.954333,5.921000",
            "6.021000,5.954333",
            "6.121000,5.987667",
        )
        assertEquals(5_937_666, ExportCommands.copyLimitMicros(lines, 6_021_000))
    }

    @Test
    fun `no copy limit when the end keyframe is missing or first`() {
        assertNull(ExportCommands.copyLimitMicros(listOf("5.954333,5.921000"), 6_021_000))
        assertNull(ExportCommands.copyLimitMicros(listOf("6.021000,5.954333", "6.121000,5.987667"), 6_021_000))
        assertNull(ExportCommands.copyLimitMicros(listOf("N/A,N/A", ""), 6_021_000))
    }

    @Test
    fun `concat lists keep order and quote names`() {
        assertEquals("ffconcat version 1.0\nfile '001.ts'\nfile 'it'\\''s.ts'\n", ExportCommands.concatList(listOf("001.ts", "it's.ts")))
    }

    @Test
    fun `progress reads out_time_us`() {
        assertEquals(1_234_567, ExportCommands.progressMicros("out_time_us=1234567"))
        assertEquals(0, ExportCommands.progressMicros("out_time_us=-21333"))
        assertNull(ExportCommands.progressMicros("out_time_us=N/A"))
        assertNull(ExportCommands.progressMicros("out_time_ms=1234567"))
    }

    @Test
    fun `the length may be off by a little per match`() {
        assertTrue(ExportCommands.lengthMatches(60_250, 60_000, 0))
        assertTrue(ExportCommands.lengthMatches(59_700, 60_000, 10))
        assertFalse(ExportCommands.lengthMatches(59_699, 60_000, 10))
        assertFalse(ExportCommands.lengthMatches(62_000, 60_000, 3))
    }
}
