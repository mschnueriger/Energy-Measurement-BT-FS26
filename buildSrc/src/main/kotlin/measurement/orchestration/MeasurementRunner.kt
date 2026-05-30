package measurement.orchestration

import measurement.components.ApplicationRunner
import measurement.components.IApplicationRunner
import measurement.components.IEnergyProfiler
import measurement.components.ILoadGenerator
import measurement.model.MeasurementConfig
import measurement.model.RunLayout
import measurement.util.FileUtils
import measurement.util.HttpUtils
import measurement.util.StartupDiagnostics
import java.io.File
import java.lang.System.currentTimeMillis

/**
 * Legacy single-scenario orchestrator used by runMeasuredScenario. Internally delegates
 * to ScenarioExecutor so shared batch mode and standalone mode produce identical artifacts.
 */
class MeasurementRunner(
    private val config: MeasurementConfig,
    private val applicationRunnerFactory: (File, File) -> IApplicationRunner = { petclinicDir, log ->
        ApplicationRunner(petclinicDir, log)
    },
    energyProfilerFactory: () -> IEnergyProfiler = { measurement.components.EnergyProfiler() },
    loadGeneratorFactory: () -> ILoadGenerator = { measurement.components.LoadGenerator() }
) {

    private val executor = ScenarioExecutor(energyProfilerFactory, loadGeneratorFactory)

    fun run(): File? {
        val repetitions = if (config.testRepetitions > 0) config.testRepetitions else 1
        val scenarioName = config.scenarioFile.nameWithoutExtension
        val scenarioDir =
            RunLayout.createScenarioDir(config.resultsRootDir, scenarioName, repetitions, config.iterations)
        val appLog = File(scenarioDir, "petclinic.log")

        var appRunner: IApplicationRunner? = null
        try {
            appRunner = applicationRunnerFactory(config.petclinicDir, appLog)
            val preExisting = ApplicationRunner.findPidsListeningOnPort(config.appPort)
            appRunner.start(config.appPort)

            val pid = try {
                HttpUtils.waitForUrl("http://localhost:${config.appPort}", timeoutMillis = config.appStartupTimeoutMillis)
                appRunner.waitUntilReady(
                    config.appPort,
                    preExisting,
                    timeoutMillis = 15_000,
                    pollIntervalMillis = 500
                ) ?: throw IllegalStateException("Unable to determine Petclinic PID listening on port ${config.appPort}")
            } catch (e: Exception) {
                val diagnostics = StartupDiagnostics.buildStartupFailureMessage(
                    port = config.appPort,
                    logFile = appLog,
                    preExisting = preExisting,
                    timeoutMillis = config.appStartupTimeoutMillis
                )
                writeStartupFailureMetadata(scenarioDir, scenarioName, repetitions, diagnostics)
                throw IllegalStateException(diagnostics, e)
            }

            appRunner.setDiscoveredPid(pid)
            val context = RunningApplicationContext(appRunner, pid, config.appPort, appLog)
            executor.execute(config, context, scenarioDir)
        } finally {
            try {
                appRunner?.stop()
            } catch (_: Exception) {
            }
        }

        return scenarioDir
    }

    private fun writeStartupFailureMetadata(
        scenarioDir: File,
        scenarioName: String,
        repetitions: Int,
        errorMessage: String?
    ) {
        val layout = RunLayout.createRunLayoutUnder(scenarioDir, scenarioName, repetitions, config.iterations)
        val sanitizedError = (errorMessage ?: "Failed to start application").replace("\"", "\\\"")
        val metadata = buildString {
            appendLine("{")
            appendLine("  \"runId\": \"${layout.runDir.name}\",")
            appendLine("  \"scenarioName\": \"${config.scenarioFile.name}\",")
            appendLine("  \"scenarioFile\": \"${config.scenarioFile.absolutePath}\",")
            appendLine("  \"startedAt\": ${currentTimeMillis()},")
            appendLine("  \"finishedAt\": ${currentTimeMillis()},")
            appendLine("  \"appPort\": ${config.appPort},")
            appendLine("  \"appPid\": null,")
            appendLine("  \"joularCoreCsv\": \"${layout.joularCoreCsv.absolutePath}\",")
            appendLine("  \"k6SummaryJson\": \"${layout.k6SummaryJson.absolutePath}\",")
            appendLine("  \"k6StdoutLog\": \"${layout.k6StdoutLog.absolutePath}\",")
            appendLine("  \"error\": \"$sanitizedError\"")
            appendLine("}")
        }
        FileUtils.writeJson(layout.metadataJson.absolutePath, metadata)
    }

}
