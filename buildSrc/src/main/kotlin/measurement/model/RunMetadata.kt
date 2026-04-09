package measurement.model

/**
 * Metadata for a measurement run.
 */
data class RunMetadata(
    val runName: String,
    val startedAtMillis: Long,
    val finishedAtMillis: Long? = null,
    val runnerHost: String? = null
)