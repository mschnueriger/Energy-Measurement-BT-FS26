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
    val resultsRootDir: File,
    /** Number of iterations for the measured k6 run. If null or <=0 then iterations are not forced. */
    val iterations: Int? = null,
    /** Number of iterations for the prewarm k6 run. If null or <=0 then no explicit prewarm is performed. */
    val prewarmIterations: Int? = null,
    /** Number of times to repeat the whole measured scenario (per-run directories will be created). */
    val testRepetitions: Int = 1
)
