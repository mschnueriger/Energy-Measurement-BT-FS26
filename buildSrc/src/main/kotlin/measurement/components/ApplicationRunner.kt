package measurement.components

import measurement.util.FileUtils
import java.io.File
import java.lang.ProcessBuilder
import java.util.concurrent.TimeUnit

/**
 * Starts/stops the Petclinic application for measured runs.
 *
 * Usage:
 *   val runner = ApplicationRunner(petclinicDir, logFile)
 *   runner.start()
 *   runner.waitUntilReady(port, preExisting, timeoutMillis)
 *   runner.stop()
 *
 * PID discovery helpers are provided as companion functions.
 */
class ApplicationRunner(private val petclinicDir: File, private val logFile: File) : IApplicationRunner {

    private var process: Process? = null
    private var discoveredPid: Long? = null

    /**
     * Start the application using the wrapper script in the petclinic directory.
     * Output is redirected to [logFile]. Does not block until ready.
     */
    /**
     * Start the application using the wrapper script in the petclinic directory.
     * Output is redirected to [logFile]. Passes bootRun args to disable devtools and set server.port.
     *
     * @param port the port to pass to Spring Boot via --args=--server.port=<port>
     */
    override fun start(port: Int) {
        FileUtils.ensureDir((logFile.parentFile ?: File("/tmp")).absolutePath)

        val bootJar = findBootJar()
        if (bootJar != null) {
            val args = listOf(
                "java",
                "-jar",
                bootJar.absolutePath,
                "--spring.devtools.restart.enabled=false",
                "--server.port=$port"
            )
            val pb = ProcessBuilder(args)
                .directory(petclinicDir)
                .redirectOutput(logFile)
                .redirectErrorStream(true)
            pb.environment()["SPRING_DEVTOOLS_RESTART"] = "false"
            process = pb.start()
            return
        }

        val wrapper = when {
            isWindows() && File(petclinicDir, "gradlew.bat").exists() -> "gradlew.bat"
            File(petclinicDir, "gradlew").exists() -> "./gradlew"
            else -> "gradle"
        }

        val args = if (wrapper.endsWith(".bat")) {
            listOf(wrapper, "bootRun", "--args=--spring.devtools.restart.enabled=false --server.port=$port")
        } else {
            val cmdline = "$wrapper bootRun --args='--spring.devtools.restart.enabled=false --server.port=$port'"
            listOf("bash", "-lc", cmdline)
        }

        val pb = ProcessBuilder(args)
            .directory(petclinicDir)
            .redirectOutput(logFile)
            .redirectErrorStream(true)
        pb.environment()["SPRING_DEVTOOLS_RESTART"] = "false"
        process = pb.start()
    }

    private fun findBootJar(): File? {
        val libsDir = File(petclinicDir, "build/libs")
        if (!libsDir.exists()) return null
        return libsDir.listFiles { file -> file.isFile && file.extension == "jar" }
            ?.maxByOrNull { it.lastModified() }
    }

    /**
     * Wait until a new PID appears listening on [port] that is not in [preExisting].
     * Returns the discovered PID or null on timeout.
     *
     * This combines waiting for a process listening on the port and returns the PID to callers.
     */
    override fun waitUntilReady(port: Int, preExisting: Set<Long>, timeoutMillis: Long, pollIntervalMillis: Long): Long? {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMillis) {
            val now = findPidsListeningOnPort(port)
            val diff = now - preExisting
            val current = ProcessHandle.current().pid()
            val candidate = diff.filter { it != current }.firstOrNull()
            if (candidate != null) {
                discoveredPid = candidate
                return candidate
            }
            // Also short-circuit if the process we launched has terminated
            try {
                if (process != null && !process!!.isAlive) {
                    // allow a brief period for child processes to appear, but if main wrapper died, give up
                    return null
                }
            } catch (_: Exception) {
            }
            Thread.sleep(pollIntervalMillis)
        }
        return null
    }

    /**
     * Stop the application. Attempts to kill the discovered PID (if any), otherwise destroys the process.
     */
    override fun stop() {
        // prefer killing the discovered PID (if set)
        try {
            discoveredPid?.let { pid ->
                if (!isWindows()) {
                    ProcessBuilder(listOf("bash", "-lc", "kill $pid")).start().waitFor(5, TimeUnit.SECONDS)
                } else {
                    ProcessBuilder(listOf("taskkill", "/F", "/PID", pid.toString())).start().waitFor(5, TimeUnit.SECONDS)
                }
            }
        } catch (_: Exception) {
        }

        try {
            process?.destroy()
            process = null
        } catch (_: Exception) {
        }
    }

    /**
     * Record the PID that was discovered for the application instance (used by orchestrator).
     */
    override fun setDiscoveredPid(pid: Long) {
        discoveredPid = pid
    }

    companion object {
        /**
         * Returns the set of PIDs currently listening on the given TCP [port].
         *
         * Platform support:
         *  - **macOS / Linux**: uses `lsof -ti tcp:<port>`
         *  - **Windows**: uses PowerShell `Get-NetTCPConnection -LocalPort <port>`
         *
         * Returns an empty set if the command fails, produces no output, or the current
         * platform does not provide one of the above tools.
         */
        fun findPidsListeningOnPort(port: Int): Set<Long> {
            val cmd = if (isWindows()) {
                listOf(
                    "powershell",
                    "-Command",
                    "Get-NetTCPConnection -LocalPort $port | Select-Object -ExpandProperty OwningProcess"
                )
            } else {
                listOf("lsof", "-ti", "tcp:$port")
            }
            return try {
                val p = ProcessBuilder(cmd).start()
                val output = p.inputStream.bufferedReader().readText().trim()
                p.waitFor(2, TimeUnit.SECONDS)
                if (output.isBlank()) emptySet() else output.lines().mapNotNull { it.trim().toLongOrNull() }.toSet()
            } catch (_: Exception) {
                emptySet()
            }
        }

        /**
         * Return a PID that is listening on [port] but not contained in [preExisting].
         * If multiple new PIDs appear, returns the first one.
         */
        fun findNewPidListeningOnPort(port: Int, preExisting: Set<Long>): Long? {
            val now = findPidsListeningOnPort(port)
            val diff = now - preExisting
            // filter out current process
            val current = ProcessHandle.current().pid()
            return diff.filter { it != current }.firstOrNull()
        }

        private fun isWindows(): Boolean {
            return System.getProperty("os.name").lowercase().contains("win")
        }
    }
}
