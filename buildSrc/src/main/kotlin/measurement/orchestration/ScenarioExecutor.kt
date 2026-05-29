package measurement.orchestration

import measurement.components.IEnergyProfiler
import measurement.components.ILoadGenerator
import measurement.model.MeasurementConfig
import measurement.model.RunLayout
import measurement.util.FileUtils
import java.io.File
import java.lang.System.currentTimeMillis

internal class ScenarioExecutor(
    private val energyProfilerFactory: () -> IEnergyProfiler,
    private val loadGeneratorFactory: () -> ILoadGenerator
) {

    fun execute(config: MeasurementConfig, runningContext: RunningApplicationContext, customScenarioDir: File? = null) {
        val repetitions = if (config.testRepetitions > 0) config.testRepetitions else 1
        val scenarioName = config.scenarioFile.nameWithoutExtension
        val scenarioDir = customScenarioDir ?: RunLayout.createScenarioDir(
            config.resultsRootDir,
            scenarioName,
            repetitions,
            config.iterations
        )

        val appPid = runningContext.pid
        val appPort = runningContext.port

        val prewarmLog = File(scenarioDir, "k6-prewarm-stdout.log")
        FileUtils.ensureDir(prewarmLog.parent ?: scenarioDir.absolutePath)

        if ((config.prewarmIterations ?: 0) > 0 || config.prewarmDurationSeconds > 0) {
            try {
                val prewarmGen = loadGeneratorFactory()
                prewarmGen.prewarmScenario(
                    config.scenarioFile,
                    appPort,
                    prewarmLog,
                    durationSeconds = config.prewarmDurationSeconds,
                    iterations = config.prewarmIterations
                )
            } catch (_: Exception) {
                // log but continue
            }
        }

        var profiler: IEnergyProfiler? = null
        try {
            for (rep in 1..repetitions) {
                val startedAt = currentTimeMillis()
                val layout = RunLayout.createRunLayoutUnder(
                    scenarioDir,
                    scenarioName,
                    repetitions,
                    config.iterations,
                    repetitionOrdinal = rep
                )

                var finishedAt = startedAt
                var errorNote: String? = null

                try {
                    try {
                        profiler = energyProfilerFactory()
                        profiler.start(config.joularCoreExecutablePath, appPid, layout.joularCoreCsv)
                    } catch (e: Exception) {
                        errorNote = errorNote?.let { "$it; Failed to start EnergyProfiler: ${e.message}" }
                            ?: "Failed to start EnergyProfiler: ${e.message}"
                    }

                    try {
                        val loadGen = loadGeneratorFactory()
                        loadGen.runScenario(
                            config.scenarioFile,
                            appPort,
                            layout.k6SummaryJson,
                            layout.k6StdoutLog,
                            iterations = config.iterations
                        )
                    } catch (e: Exception) {
                        errorNote = errorNote?.let { "$it; k6 failed: ${e.message}" } ?: "k6 failed: ${e.message}"
                    }

                    finishedAt = currentTimeMillis()
                } finally {
                    try {
                        profiler?.stop()
                    } catch (_: Exception) {
                    }
                    profiler = null

                    val metadata = buildMetadata(
                        layout,
                        config,
                        startedAt,
                        finishedAt,
                        runningContext,
                        errorNote
                    )
                    FileUtils.writeJson(layout.metadataJson.absolutePath, metadata)
                }
            }
        } finally {
            try {
                profiler?.stop()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildMetadata(
        layout: RunLayout,
        config: MeasurementConfig,
        startedAt: Long,
        finishedAt: Long,
        runningContext: RunningApplicationContext,
        errorNote: String?
    ): String {
        val errorJson = errorNote?.let { "\"${it.replace("\"", "\\\"")}\"" } ?: "null"
        return buildString {
            append("{\n")
            append("  \"runId\": \"${layout.runDir.name}\",\n")
            append("  \"scenarioName\": \"${config.scenarioFile.name}\",\n")
            append("  \"scenarioFile\": \"${config.scenarioFile.absolutePath}\",\n")
            append("  \"startedAt\": $startedAt,\n")
            append("  \"finishedAt\": $finishedAt,\n")
            append("  \"appPort\": ${runningContext.port},\n")
            append("  \"appPid\": ${runningContext.pid},\n")
            append("  \"joularCoreCsv\": \"${layout.joularCoreCsv.absolutePath}\",\n")
            append("  \"k6SummaryJson\": \"${layout.k6SummaryJson.absolutePath}\",\n")
            append("  \"k6StdoutLog\": \"${layout.k6StdoutLog.absolutePath}\",\n")
            append("  \"error\": $errorJson\n")
            append("}\n")
        }
    }
}
