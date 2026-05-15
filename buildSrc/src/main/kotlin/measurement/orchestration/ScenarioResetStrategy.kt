package measurement.orchestration

import measurement.model.MeasurementConfig

interface ScenarioResetStrategy {
    fun reset(config: MeasurementConfig)

    object NoOp : ScenarioResetStrategy {
        override fun reset(config: MeasurementConfig) {
            // nothing to do
        }
    }

    companion object {
        fun fromId(id: String): ScenarioResetStrategy = when (id.trim().lowercase()) {
            "", "noop", "none" -> NoOp
            else -> error("Unknown ScenarioResetStrategy id '$id'")
        }
    }
}
