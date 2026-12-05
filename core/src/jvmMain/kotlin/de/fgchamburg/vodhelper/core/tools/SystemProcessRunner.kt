package de.fgchamburg.vodhelper.core.tools

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

class SystemProcessRunner : ProcessRunner {
    override fun run(command: List<String>, timeout: Duration): ProcessResult {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        // Read on a separate thread so a chatty process can't fill the pipe and block.
        val output = StringBuilder()
        val reader = Thread {
            process.inputStream.bufferedReader().use { r ->
                val buffer = CharArray(4096)
                while (true) {
                    val n = r.read(buffer)
                    if (n < 0) break
                    synchronized(output) { output.appendRange(buffer, 0, n) }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val finished = process.waitFor(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            process.waitFor(5, TimeUnit.SECONDS)
        }
        reader.join(2_000)
        val text = synchronized(output) { output.toString() }
        return ProcessResult(if (finished) process.exitValue() else null, text)
    }

    override fun stream(command: List<String>, onLine: (String) -> Unit): Int {
        if (shuttingDown) throw InterruptedException("the app is quitting")
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        running.add(process)
        ensureShutdownHook()
        try {
            val reader = Thread {
                // A failing handler drops its line only: the pipe keeps draining, so the program never blocks on it.
                runCatching {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> runCatching { onLine(line) } }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
            val code = try {
                process.waitFor()
            } catch (e: InterruptedException) {
                stop(process)
                reader.join(2_000)
                throw e
            }
            // The program has ended; read what is still in the pipe so no line is lost. Bounded: a leftover
            // child still holding the pipe must not hang this.
            reader.join(10_000)
            // Quitting killed the program: its exit code isn't a real failure.
            if (shuttingDown) throw InterruptedException("the app is quitting")
            return code
        } finally {
            running.remove(process)
        }
    }

    private companion object {
        /** Streamed programs still running, stopped when the JVM exits so quitting never leaves yt-dlp behind. */
        val running: MutableSet<Process> = ConcurrentHashMap.newKeySet()

        /** Set when the JVM is exiting, before the running programs are stopped. */
        @Volatile
        var shuttingDown = false

        val shutdownHook by lazy {
            Runtime.getRuntime().addShutdownHook(
                Thread {
                    shuttingDown = true
                    running.toList().forEach(::destroyTree)
                },
            )
        }

        fun ensureShutdownHook() = shutdownHook

        fun destroyTree(process: Process) {
            process.descendants().forEach { it.destroy() }
            process.destroy()
        }

        /** Asks the program and its children to end, then forces them after 5 s. */
        fun stop(process: Process) {
            val children = process.descendants().toList()
            children.forEach { it.destroy() }
            process.destroy()
            if (!waitUninterruptibly(process, 5)) {
                children.forEach { it.destroyForcibly() }
                process.destroyForcibly()
                waitUninterruptibly(process, 5)
            } else {
                children.filter { it.isAlive }.forEach { it.destroyForcibly() }
            }
        }

        /** Further interrupts are ignored: the caller is already handling one and throws it afterwards. */
        fun waitUninterruptibly(process: Process, seconds: Long): Boolean {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
            while (true) {
                try {
                    return process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
                } catch (_: InterruptedException) {
                    // keep waiting until the deadline
                }
            }
        }
    }
}
