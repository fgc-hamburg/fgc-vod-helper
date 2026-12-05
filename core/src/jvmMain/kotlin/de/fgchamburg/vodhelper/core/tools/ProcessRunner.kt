package de.fgchamburg.vodhelper.core.tools

import kotlin.time.Duration

/** exitCode null = timed out and was stopped. output = stdout and stderr merged. */
data class ProcessResult(val exitCode: Int?, val output: String)

/** Runs an outside program. Tests use a fake. */
fun interface ProcessRunner {
    /** Throws IOException if the program can't start. */
    fun run(command: List<String>, timeout: Duration): ProcessResult

    /**
     * Runs [command] to the end, giving each output line (stdout and stderr merged) to [onLine] as it comes,
     * and returns the exit code. Interrupting the calling thread stops the program and its child processes,
     * then throws InterruptedException. Throws IOException if it can't start.
     */
    fun stream(command: List<String>, onLine: (String) -> Unit): Int {
        val result = run(command, Duration.INFINITE)
        result.output.lineSequence().filter { it.isNotEmpty() }.forEach(onLine)
        return result.exitCode ?: -1
    }
}
