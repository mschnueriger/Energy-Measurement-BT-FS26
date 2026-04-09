package measurement.components

import measurement.util.ProcessUtils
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
class LoadGenerator {

    /**
     * Run the given k6 scenario file.
     *
     * @param scenarioFile k6 JS file
     * @param targetPort port where the application is listening
     * @param summaryFile file to which k6 summary JSON will be written
     * @param stdoutLog file to capture k6 stdout/stderr
     */
    fun runScenario(scenarioFile: File, targetPort: Int, summaryFile: File, stdoutLog: File) {
        FileUtils.ensureDir(summaryFile.parent ?: "/tmp")
        FileUtils.ensureDir((stdoutLog.parentFile ?: File("/tmp")).absolutePath)

        val baseUrl = "http://localhost:$targetPort"
        val logFile = stdoutLog
        FileUtils.ensureDir(logFile.parent ?: "/tmp")

        val cmd = listOf("k6", "run", "--summary-export", summaryFile.absolutePath, scenarioFile.absolutePath)

        val pb = ProcessBuilder(cmd)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
            .redirectErrorStream(true)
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