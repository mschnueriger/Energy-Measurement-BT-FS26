package measurement.orchestration

import measurement.components.ApplicationRunner
import measurement.components.EnergyProfiler
import measurement.components.LoadGenerator
import measurement.model.MeasurementConfig
import measurement.model.RunLayout
import measurement.util.FileUtils
import measurement.util.HttpUtils
import java.io.File
import java.lang.System.currentTimeMillis

/**
 * Orchestration class that executes a measurement run.
 *
 * Usage:
 *   MeasurementRunner(config).run()
 */
class MeasurementRunner(private val config: MeasurementConfig) {

    fun run() {
        val startedAt = currentTimeMillis()
        val layout = RunLayout.create(config.resultsRootDir, config.scenarioFile.nameWithoutExtension)

        var prewarmStartedAt: Long? = null
        var prewarmFinishedAt: Long? = null

        var appRunner: ApplicationRunner? = null
        var profiler: EnergyProfiler? = null
        var appPid: Long? = null
        var finishedAt: Long = startedAt
        var errorNote: String? = null

        try {
            // 1) start application
            appRunner = ApplicationRunner(config.petclinicDir, layout.petclinicLog)

            // record any pre-existing PIDs on the port so we can identify the newly started process
            val preExisting = ApplicationRunner.findPidsListeningOnPort(config.appPort)

            // start the application passing the desired port
            appRunner.start(config.appPort)
 
            // 2) wait until app reachable and detect the new PID (be tolerant: on timeout produce metadata)
            var detectedPid: Long? = null
            try {
                // wait for HTTP readiness first
                HttpUtils.waitForUrl("http://localhost:${config.appPort}", timeoutMillis = 60_000)
                // then wait for a new PID on the port, giving the wrapper time to spawn the JVM
                detectedPid = appRunner.waitUntilReady(config.appPort, preExisting, timeoutMillis = 15_000)
            } catch (e: Exception) {
                errorNote = e.message ?: "Timeout waiting for http://localhost:${config.appPort}"
                finishedAt = currentTimeMillis()
                return
            }
 
            if (detectedPid == null) {
                errorNote = "Unable to determine Petclinic PID listening on port ${config.appPort}"
                finishedAt = currentTimeMillis()
                return
            }
 
            appPid = detectedPid

            // record it on the runner for best-effort shutdown
            appRunner.setDiscoveredPid(appPid)

            // Pre-warm the scenario to allow caches/JIT optimizations before measuring
            try {
                prewarmStartedAt = currentTimeMillis()
                val prewarmLog = File(layout.runDir, "k6-prewarm-stdout.log")
                FileUtils.ensureDir(prewarmLog.parent ?: layout.runDir.absolutePath)
                val prewarmGen = LoadGenerator()
                // run a short prewarm — if prewarmIterations is provided use iteration-based prewarm,
                // otherwise fall back to duration-based (20s) for backwards compatibility
                prewarmGen.prewarmScenario(
                    config.scenarioFile,
                    config.appPort,
                    prewarmLog,
                    durationSeconds = 20,
                    iterations = config.prewarmIterations
                )
                prewarmFinishedAt = currentTimeMillis()
            } catch (e: Exception) {
                prewarmFinishedAt = currentTimeMillis()
                // do not fail; record note and continue to measurement
                errorNote = errorNote?.let { "$it; prewarm failed: ${e.message}" } ?: "prewarm failed: ${e.message}"
            }

            // 4) start JoularCore profiling
            try {
                profiler = EnergyProfiler()
                profiler.start(config.joularCoreExecutablePath, appPid, layout.joularCoreCsv)
            } catch (e: Exception) {
                errorNote = errorNote?.let { "$it; Failed to start EnergyProfiler: ${e.message}" } ?: "Failed to start EnergyProfiler: ${e.message}"
            }

            // 5) run the k6 scenario (if profiler start failed we still attempt load)
            try {
                val loadGen = LoadGenerator()
                loadGen.runScenario(
                    config.scenarioFile,
                    config.appPort,
                    layout.k6SummaryJson,
                    layout.k6StdoutLog,
                    iterations = config.iterations
                )
            } catch (e: Exception) {
                errorNote = errorNote?.let { "$it; k6 failed: ${e.message}" } ?: "k6 failed: ${e.message}"
            }

            // 6) stop profiling
            try {
                profiler?.stop()
                profiler = null
            } catch (_: Exception) {
            }

            // 7) stop application
            try {
                appRunner.stop()
                appRunner = null
            } catch (_: Exception) {
            }

            finishedAt = currentTimeMillis()
        } finally {
            // Best-effort cleanup
            try {
                profiler?.stop()
            } catch (_: Exception) {
            }
            try {
                appRunner?.stop()
            } catch (_: Exception) {
            }

            // Prepare safe JSON values
            val appPidJson = appPid?.toString() ?: "null"

            // Normalize error message to avoid accidental duplication like "X: X"
            val normalizedError = errorNote?.let { original ->
                val idx = original.indexOf(": ")
                if (idx > 0) {
                    val prefix = original.substring(0, idx)
                    val suffix = original.substring(idx + 2)
                    if (suffix.contains(prefix)) suffix else original
                } else {
                    original
                }
            }

            val errorJson = normalizedError?.let { "\"${it.replace("\"", "\\\"")}\"" } ?: "null"

            // Always write metadata even on early exit
            val metadata = buildString {
                append("{\n")
                append("  \"runId\": \"${layout.runDir.name}\",\n")
                append("  \"scenarioName\": \"${config.scenarioFile.name}\",\n")
                append("  \"scenarioFile\": \"${config.scenarioFile.absolutePath}\",\n")
                append("  \"startedAt\": $startedAt,\n")
                append("  \"prewarmStartedAt\": ${prewarmStartedAt ?: "null"},\n")
                append("  \"prewarmFinishedAt\": ${prewarmFinishedAt ?: "null"},\n")
                append("  \"finishedAt\": $finishedAt,\n")
                append("  \"appPort\": ${config.appPort},\n")
                append("  \"appPid\": $appPidJson,\n")
                append("  \"joularCoreCsv\": \"${layout.joularCoreCsv.absolutePath}\",\n")
                append("  \"k6SummaryJson\": \"${layout.k6SummaryJson.absolutePath}\",\n")
                append("  \"k6StdoutLog\": \"${layout.k6StdoutLog.absolutePath}\",\n")
                append("  \"error\": $errorJson\n")
                append("}\n")
            }

            FileUtils.writeJson(layout.metadataJson.absolutePath, metadata)
        }
    }
}
