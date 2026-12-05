package de.fgchamburg.vodhelper.core.tools

import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SystemProcessRunnerTest {
    private val java = System.getProperty("java.home") + "/bin/" +
        if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java"

    @Test
    fun `runs a real process and captures output`() {
        val result = SystemProcessRunner().run(listOf(java, "-version"), 30.seconds)
        assertEquals(0, result.exitCode)
        assertTrue(result.output.contains("version"), result.output)
    }

    @Test
    fun `a missing program throws IOException`() {
        assertFailsWith<IOException> {
            SystemProcessRunner().run(listOf("/definitely/not/a/program"), 5.seconds)
        }
    }

    /** A Java single-file program with [body] as its main method, so the test runs the same on every OS. */
    private fun program(body: String): String {
        val file = Files.createTempDirectory("fgc-stream").resolve("Prog.java")
        file.writeText("public class Prog { public static void main(String[] args) throws Exception { $body } }")
        file.toFile().deleteOnExit()
        file.parent.toFile().deleteOnExit()
        return file.toString()
    }

    @Test
    fun `streams lines as they come and returns the exit code`() {
        val source = program(
            """System.out.println("one"); System.out.flush(); System.err.println("two"); System.err.flush(); System.exit(3);""",
        )
        val lines = mutableListOf<String>()
        val code = SystemProcessRunner().stream(listOf(java, source)) { lines += it }
        assertEquals(listOf("one", "two"), lines)
        assertEquals(3, code)
    }

    @Test
    fun `a failing line handler doesn't hang the stream`() {
        // Enough output after the failing line to fill the pipe if nobody kept reading it.
        val source = program(
            """for (int i = 0; i < 3; i++) System.out.println("line " + i); System.out.print("x".repeat(1 << 20)); System.out.flush(); System.exit(5);""",
        )
        val lines = CopyOnWriteArrayList<String>()
        var code: Int? = null
        val thread = Thread {
            code = SystemProcessRunner().stream(listOf(java, source)) {
                lines += it
                if (it == "line 0") error("handler broke")
            }
        }
        thread.start()
        thread.join(10_000)
        assertFalse(thread.isAlive, "stream didn't return")
        assertEquals(5, code)
        assertEquals(listOf("line 0", "line 1", "line 2"), lines.take(3))
    }

    @Test
    fun `stopping a streamed process ends it`() {
        val source = program(
            """System.out.println("pid " + ProcessHandle.current().pid()); System.out.println("started"); System.out.flush(); Thread.sleep(60000);""",
        )
        val lines = CopyOnWriteArrayList<String>()
        val started = CountDownLatch(1)
        var thrown: Throwable? = null
        val thread = Thread {
            try {
                SystemProcessRunner().stream(listOf(java, source)) {
                    lines += it
                    if (it == "started") started.countDown()
                }
            } catch (e: Throwable) {
                thrown = e
            }
        }
        thread.start()
        assertTrue(started.await(30, TimeUnit.SECONDS), "the program didn't start: $lines")
        val pid = lines.first { it.startsWith("pid ") }.removePrefix("pid ").toLong()
        val handle = assertNotNull(ProcessHandle.of(pid).orElse(null))

        thread.interrupt()

        thread.join(10_000)
        assertFalse(thread.isAlive, "stream didn't return after the interrupt")
        assertIs<InterruptedException>(thrown)
        handle.onExit().get(10, TimeUnit.SECONDS)
        assertFalse(handle.isAlive)
    }
}
