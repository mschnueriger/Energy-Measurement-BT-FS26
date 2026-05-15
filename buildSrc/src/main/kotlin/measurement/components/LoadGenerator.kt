package measurement.components

import measurement.util.FileUtils
import java.io.File

/**
 * Runs a k6 scenario file against the target application.
 *
 * This minimal implementation invokes k6 on PATH and writes:
 *  - a summary JSON to [summaryFile] (via --summary-export)
 *  - full stdout/stderr to [stdoutLog]
 *
 * Environment variable BASE_URL is provided as http://localhost:<targetPort>
 */
class LoadGenerator : ILoadGenerator {

    /**
     * Run the given k6 scenario file.
     *
     * @param scenarioFile k6 JS file
     * @param targetPort port where the application is listening
     * @param summaryFile file to which k6 summary JSON will be written
     * @param stdoutLog file to capture k6 stdout/stderr
     */
    /**
     * Run a short prewarm of the scenario to populate caches / JIT.
     *
     * @param durationSeconds duration of the prewarm run in seconds
     */
    override fun prewarmScenario(scenarioFile: File, targetPort: Int, stdoutLog: File, durationSeconds: Int, iterations: Int?) {
        FileUtils.ensureDir((stdoutLog.parentFile ?: File("/tmp")).absolutePath)
        val logFile = stdoutLog
        FileUtils.ensureDir(logFile.parent ?: "/tmp")

        val cmd = if (iterations != null && iterations > 0) {
            listOf("k6", "run", "--iterations", iterations.toString(), "--summary-export", "/dev/null", scenarioFile.absolutePath)
        } else {
            listOf("k6", "run", "-d", "${durationSeconds}s", "--summary-export", "/dev/null", scenarioFile.absolutePath)
        }

        val pb = ProcessBuilder(cmd)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
            .redirectErrorStream(true)
            .withBaseUrlEnv(targetPort)

        val process = try {
            pb.start()
        } catch (e: Exception) {
            println("k6 prewarm failed to start: ${e.message}")
            return
        }

        try {
            process.waitFor(1, java.util.concurrent.TimeUnit.MINUTES)
        } catch (_: Exception) {
        }
    }

    /**
     * Run the full measurement scenario, writing summary and stdout artifacts.
     */
    override fun runScenario(scenarioFile: File, targetPort: Int, summaryFile: File, stdoutLog: File, iterations: Int?) {
        FileUtils.ensureDir(summaryFile.parent ?: "/tmp")
        FileUtils.ensureDir((stdoutLog.parentFile ?: File("/tmp")).absolutePath)

        val logFile = stdoutLog
        FileUtils.ensureDir(logFile.parent ?: "/tmp")

        val cmd = if (iterations != null && iterations > 0) {
            listOf("k6", "run", "--iterations", iterations.toString(), "--summary-export", summaryFile.absolutePath, scenarioFile.absolutePath)
        } else {
            listOf("k6", "run", "--summary-export", summaryFile.absolutePath, scenarioFile.absolutePath)
        }

        val pb = ProcessBuilder(cmd)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
            .redirectErrorStream(true)
            .withBaseUrlEnv(targetPort)
        val process = pb.start()

        val exit = try {
            process.waitFor(10, java.util.concurrent.TimeUnit.MINUTES)
            process.exitValue()
        } catch (_: Exception) {
            -1
        }

        if (exit != 0) {
            println("k6 exited with code $exit (scenario=${scenarioFile.absolutePath})")
        }
    }
}

private fun ProcessBuilder.withBaseUrlEnv(targetPort: Int): ProcessBuilder {
    this.environment()["BASE_URL"] = "http://localhost:$targetPort"
    return this
}
