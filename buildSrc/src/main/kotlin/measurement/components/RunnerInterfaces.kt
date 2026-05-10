package measurement.components

import java.io.File

/**
 * Interfaces to allow injecting test doubles for orchestration tests.
 */
interface IApplicationRunner {
    fun start(port: Int)
    fun waitUntilReady(port: Int, preExisting: Set<Long>, timeoutMillis: Long, pollIntervalMillis: Long): Long?
    fun stop()
    fun setDiscoveredPid(pid: Long)

    companion object {
        // Keep static helpers on the concrete ApplicationRunner class for now (tests can call them directly)
    }
}

interface IEnergyProfiler {
    fun start(joularExecutable: String, pid: Long, csvFile: File)
    fun stop()
}

interface ILoadGenerator {
    fun prewarmScenario(scenarioFile: File, targetPort: Int, stdoutLog: File, durationSeconds: Int = 20, iterations: Int? = null)
    fun runScenario(scenarioFile: File, targetPort: Int, summaryFile: File, stdoutLog: File, iterations: Int? = null)
}
