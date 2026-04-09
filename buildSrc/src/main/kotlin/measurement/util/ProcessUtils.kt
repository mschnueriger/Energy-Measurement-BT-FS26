package measurement.util

import java.io.File

object ProcessUtils {
    /**
     * Starts a process for the given command. Returns the started Process.
     * workingDir is optional.
     */
    fun startProcess(command: List<String>, workingDir: File? = null): Process {
        val pb = ProcessBuilder(command)
        if (workingDir != null) pb.directory(workingDir)
        pb.redirectErrorStream(true)
        return pb.start()
    }

    /**
     * Waits for the process to finish up to timeoutMillis. Returns exit code or -1 on timeout/error.
     */
    fun waitFor(process: Process, timeoutMillis: Long = 60_000): Int {
        return try {
            if (process.waitFor(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)) process.exitValue() else -1
        } catch (e: InterruptedException) {
            process.destroy()
            -1
        }
    }

    /**
     * Returns the PID of the process (JDK 9+).
     */
    fun pidOf(process: Process): Long {
        return process.pid()
    }
}