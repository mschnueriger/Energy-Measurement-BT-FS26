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
         * Create a scenario-level directory under [resultsRootDir].
         * The directory name encodes scenario name, repetition count and iteration setting plus a timestamp:
         *   <safeScenario>_n<repetitions>_i<iterationsLabel>__<timestamp>
         * [iterationsLabel] is the configured iteration count or 0 when duration-based.
         */
        fun createScenarioDir(resultsRootDir: File, scenarioName: String, repetitions: Int, iterations: Int?): File {
            val timestamp = FileUtils.timestampNow()
            val safeScenario = scenarioName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val iterationsLabel = iterations ?: 0
            val scenarioDirName = "${safeScenario}_n${repetitions}_i${iterationsLabel}__${timestamp}"
            val scenarioDir = File(resultsRootDir, scenarioDirName)
            FileUtils.ensureDir(scenarioDir.absolutePath)
            return scenarioDir
        }

        /**
         * Create a RunLayout (per-repetition) inside an existing scenario directory.
         * Uses the scheme: "<safeScenario>__<timestamp>" for the run subdirectory.
         */
        fun createRunLayoutUnder(
            scenarioDir: File,
            scenarioName: String,
            repetitions: Int,
            iterations: Int?
        ): RunLayout = createRunLayoutUnder(scenarioDir, scenarioName, repetitions, iterations, null)

        fun createRunLayoutUnder(
            scenarioDir: File,
            scenarioName: String,
            repetitions: Int,
            iterations: Int?,
            repetitionOrdinal: Int? = null
        ): RunLayout {
            val timestamp = FileUtils.timestampNow()
            val safeScenario = scenarioName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val iterationsLabel = iterations ?: 0
            val ordinalSuffix = repetitionOrdinal?.let { "-$it" } ?: ""
            val runId = "${safeScenario}_n${repetitions}_i${iterationsLabel}__${timestamp}${ordinalSuffix}"
            val runDir = File(scenarioDir, runId)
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
