package measurement.model

import measurement.util.FileUtils
import java.io.File

/**
 * Describes the filesystem layout for a single measurement run.
 *
 * Use [create] to make a unique run directory under resultsRootDir.
 */
data class RunLayout(
    val runDir: File,
    val petclinicLog: File,
    val joularCoreCsv: File,
    val k6SummaryJson: File,
    val k6StdoutLog: File,
    val metadataJson: File
) {
    companion object {
        /**
         * Create a RunLayout under [resultsRootDir] for [scenarioName].
         * Uses a deterministic scheme: "<scenario-name>__<timestamp>".
         */
        fun create(resultsRootDir: File, scenarioName: String): RunLayout {
            val timestamp = FileUtils.timestampNow()
            val safeScenario = scenarioName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val runId = "${safeScenario}__${timestamp}"
            val runDir = File(resultsRootDir, runId)
            FileUtils.ensureDir(runDir.absolutePath)

            val petclinicLog = File(runDir, "petclinic.log")
            val joularCoreCsv = File(runDir, "joularcore.csv")
            val k6SummaryJson = File(runDir, "k6-summary.json")
            val k6StdoutLog = File(runDir, "k6-stdout.log")
            val metadataJson = File(runDir, "metadata.json")

            return RunLayout(
                runDir = runDir,
                petclinicLog = petclinicLog,
                joularCoreCsv = joularCoreCsv,
                k6SummaryJson = k6SummaryJson,
                k6StdoutLog = k6StdoutLog,
                metadataJson = metadataJson
            )
        }
    }
}