package measurement.model

/**
 * Result of a measurement run.
 */
data class MeasurementResult(
    val config: MeasurementConfig,
    val metadata: RunMetadata,
    val profileOutputPath: String,
    val success: Boolean = true,
    val notes: String? = null
)