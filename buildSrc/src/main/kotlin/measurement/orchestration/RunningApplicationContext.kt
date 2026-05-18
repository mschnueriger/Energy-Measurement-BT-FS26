package measurement.orchestration

import measurement.components.IApplicationRunner
import java.io.File

internal data class RunningApplicationContext(
    val applicationRunner: IApplicationRunner,
    val pid: Long,
    val port: Int,
    val logFile: File
)
