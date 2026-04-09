package measurement.model

import java.io.File

/**
 * Runtime configuration for a single measurement run.
 *
 * Fields must match the orchestration and task contracts.
 */
data class MeasurementConfig(
    val petclinicDir: File,
    val scenarioFile: File,
    val appPort: Int,
    val joularCoreExecutablePath: String,
    val resultsRootDir: File
)