package measurement.orchestration

import measurement.components.ApplicationRunner
import measurement.components.IApplicationRunner
import measurement.components.IEnergyProfiler
import measurement.components.ILoadGenerator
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
class MeasurementRunner(
    private val config: MeasurementConfig,
    private val applicationRunnerFactory: (File, File) -> IApplicationRunner = { petclinicDir, log ->
        ApplicationRunner(
            petclinicDir,
            log
        )
    },
    private val energyProfilerFactory: () -> IEnergyProfiler = { measurement.components.EnergyProfiler() },
    private val loadGeneratorFactory: () -> ILoadGenerator = { measurement.components.LoadGenerator() }
) {

    fun run(): File? {
        val repetitions = if (config.testRepetitions > 0) config.testRepetitions else 1

        // Prepare a scenario-level directory (including repetitions/iterations in the name) and an application log
        val scenarioName = config.scenarioFile.nameWithoutExtension
        val scenarioDir =
            RunLayout.createScenarioDir(config.resultsRootDir, scenarioName, repetitions, config.iterations)
        val appLog = File(scenarioDir, "petclinic.log")

        var appRunner: IApplicationRunner? = null
        var appPid: Long? = null
        var profiler: IEnergyProfiler? = null

        // Start the application once and prewarm once to reduce repeated JVM startup overhead.
        try {
            appRunner = applicationRunnerFactory(config.petclinicDir, appLog)
            val preExisting = ApplicationRunner.findPidsListeningOnPort(config.appPort)
            appRunner.start(config.appPort)

            // wait for HTTP readiness first
            try {
                HttpUtils.waitForUrl("http://localhost:${config.appPort}", timeoutMillis = config.appStartupTimeoutMillis)
                appPid = appRunner.waitUntilReady(
                    config.appPort,
                    preExisting,
                    timeoutMillis = 15_000,
                    pollIntervalMillis = 500
                )
            } catch (e: Exception) {
                // Failed to start app — create a single metadata entry and abort
                val layout = RunLayout.createRunLayoutUnder(scenarioDir, scenarioName, repetitions, config.iterations)
                val metadata = buildString {
                    append("{\n")
                    append("  \"runId\": \"${layout.runDir.name}\",\n")
                    append("  \"scenarioName\": \"${config.scenarioFile.name}\",\n")
                    append("  \"scenarioFile\": \"${config.scenarioFile.absolutePath}\",\n")
                    append("  \"startedAt\": ${currentTimeMillis()},\n")
                    append("  \"finishedAt\": ${currentTimeMillis()},\n")
                    append("  \"appPort\": ${config.appPort},\n")
                    append("  \"appPid\": null,\n")
                    append("  \"joularCoreCsv\": \"${layout.joularCoreCsv.absolutePath}\",\n")
                    append("  \"k6SummaryJson\": \"${layout.k6SummaryJson.absolutePath}\",\n")
                    append("  \"k6StdoutLog\": \"${layout.k6StdoutLog.absolutePath}\",\n")
                    append("  \"error\": \"Failed to start application: ${e.message?.replace("\"", "\\\"")}\"\n")
                    append("}\n")
                }
                FileUtils.writeJson(layout.metadataJson.absolutePath, metadata)
                throw IllegalStateException("Failed to start application", e)
            }

            if (appPid == null) {
                val layout = RunLayout.createRunLayoutUnder(scenarioDir, scenarioName, repetitions, config.iterations)
                val metadata = buildString {
                    append("{\n")
                    append("  \"runId\": \"${layout.runDir.name}\",\n")
                    append("  \"scenarioName\": \"${config.scenarioFile.name}\",\n")
                    append("  \"scenarioFile\": \"${config.scenarioFile.absolutePath}\",\n")
                    append("  \"startedAt\": ${currentTimeMillis()},\n")
                    append("  \"finishedAt\": ${currentTimeMillis()},\n")
                    append("  \"appPort\": ${config.appPort},\n")
                    append("  \"appPid\": null,\n")
                    append("  \"joularCoreCsv\": \"${layout.joularCoreCsv.absolutePath}\",\n")
                    append("  \"k6SummaryJson\": \"${layout.k6SummaryJson.absolutePath}\",\n")
                    append("  \"k6StdoutLog\": \"${layout.k6StdoutLog.absolutePath}\",\n")
                    append("  \"error\": \"Unable to determine Petclinic PID listening on port ${config.appPort}\"\n")
                    append("}\n")
                }
                FileUtils.writeJson(layout.metadataJson.absolutePath, metadata)
                throw IllegalStateException("Unable to determine Petclinic PID listening on port ${config.appPort}")
            }

            appRunner.setDiscoveredPid(appPid)

            // Pre-warm once
            try {
                val prewarmLog = File(scenarioDir, "k6-prewarm-stdout.log")
                FileUtils.ensureDir(prewarmLog.parent ?: scenarioDir.absolutePath)
                val prewarmGen: ILoadGenerator = loadGeneratorFactory()
                prewarmGen.prewarmScenario(
                    config.scenarioFile,
                    config.appPort,
                    prewarmLog,
                    durationSeconds = config.prewarmDurationSeconds,
                    iterations = config.prewarmIterations
                )
            } catch (_: Exception) {
                // do not fail; continue with repetitions but record prewarm note per-run later if needed
            }

            // Run the repetitions; for each repetition start JoularCore, run k6, then stop JoularCore
            for (rep in 1..repetitions) {
                val startedAt = currentTimeMillis()
                val layout = RunLayout.createRunLayoutUnder(
                    scenarioDir,
                    scenarioName,
                    repetitions,
                    config.iterations,
                    repetitionOrdinal = rep
                )

                var finishedAt: Long = startedAt
                var errorNote: String? = null

                try {
                    // Start profiler for this repetition
                    try {
                        profiler = energyProfilerFactory()
                        profiler.start(config.joularCoreExecutablePath, appPid, layout.joularCoreCsv)
                    } catch (e: Exception) {
                        errorNote = errorNote?.let { "$it; Failed to start EnergyProfiler: ${e.message}" }
                            ?: "Failed to start EnergyProfiler: ${e.message}"
                    }

                    // Run the k6 scenario
                    try {
                        val loadGen = loadGeneratorFactory()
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

                    // Stop profiler for this repetition
                    try {
                        profiler?.stop()
                        profiler = null
                    } catch (_: Exception) {
                    }

                    finishedAt = currentTimeMillis()
                } finally {
                    // Best-effort cleanup
                    try {
                        profiler?.stop()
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
        } finally {
            // Best-effort cleanup of application/profiler
            try {
                profiler?.stop()
            } catch (_: Exception) {
            }
            try {
                appRunner?.stop()
            } catch (_: Exception) {
            }
        }
        // Return the scenario-level directory created for this run so callers can use it
        return scenarioDir
    }
}
