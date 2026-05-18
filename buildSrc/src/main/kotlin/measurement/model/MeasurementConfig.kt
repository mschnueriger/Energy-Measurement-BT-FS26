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
    /** Max time allowed for Petclinic to become HTTP-ready before failing the run. */
    val appStartupTimeoutMillis: Long = 300_000,
    /** Number of iterations for the measured k6 run. If null or <=0 then iterations are not forced. */
    val iterations: Int? = null,
    /** Number of iterations for the prewarm k6 run. If null or <=0 then duration-based prewarm is used. */
    val prewarmIterations: Int? = null,
    /** Duration for the prewarm run when iteration-based mode is not used. */
    val prewarmDurationSeconds: Int = 5,
    /** Number of times to repeat the whole measured scenario (per-run directories will be created). */
    val testRepetitions: Int = 1,
    /** When true, assume Petclinic is started externally and reused across scenarios. */
    val sharedApplication: Boolean = false,
    /** Identify the reset strategy between scenarios when sharedApplication is true. */
    val resetStrategyId: String = "noop"
)
