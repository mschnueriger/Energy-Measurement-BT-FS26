package measurement.orchestration

import measurement.components.ApplicationRunner
import measurement.components.IApplicationRunner
import measurement.model.MeasurementConfig
import measurement.model.RunLayout
import measurement.util.FileUtils
import measurement.util.HttpUtils
import measurement.util.StartupDiagnostics
import java.io.File

internal class ScenarioBatchRunner(
    private val scenarioExecutor: ScenarioExecutor,
    private val applicationRunnerFactory: (File, File) -> IApplicationRunner = { petclinicDir, log ->
        ApplicationRunner(petclinicDir, log)
    },
    private val resetStrategyFactory: (String) -> ScenarioResetStrategy = { ScenarioResetStrategy.fromId(it) }
) {

    fun runBatch(configs: List<MeasurementConfig>) {
        if (configs.isEmpty()) return

        val (shared, legacy) = configs.partition { it.sharedApplication }
        if (shared.isEmpty()) {
            legacy.forEach { ScenarioRunnerSingle(scenarioExecutor).runSingle(it) }
            return
        }

        ScenarioRunnerSingle(scenarioExecutor).also { runner ->
            legacy.forEach { runner.runSingle(it) }
        }

        runShared(shared.sortedBy { it.scenarioFile.name })
    }

    private fun runShared(configs: List<MeasurementConfig>) {
        val first = configs.first()
        val scenarioDir = RunLayout.createScenarioDir(
            first.resultsRootDir,
            "shared-batch",
            1,
            null
        )
        val appLog = File(scenarioDir, "petclinic.log")
        val appRunner = applicationRunnerFactory(first.petclinicDir, appLog)
        val resetStrategy = resetStrategyFactory(first.resetStrategyId)
        val basePort = first.appPort

        var context: RunningApplicationContext? = null
        try {
            try {
                context = startApplication(first, appRunner, appLog, basePort)
            } catch (e: Exception) {
                val failureFile = File(scenarioDir, "startup-failure.txt")
                FileUtils.writeString(failureFile.absolutePath, e.message ?: e.toString())
                throw e
            }
            for (config in configs) {
                val adjusted = config.copy(appPort = context.port)
                val scenarioSubDir = File(scenarioDir, config.scenarioFile.nameWithoutExtension)
                FileUtils.ensureDir(scenarioSubDir.absolutePath)
                scenarioExecutor.execute(adjusted, context, scenarioSubDir)
                resetStrategy.reset(adjusted)
            }
        } finally {
            try {
                appRunner.stop()
            } catch (_: Exception) {
            }
        }
    }

    private fun startApplication(
        config: MeasurementConfig,
        appRunner: IApplicationRunner,
        appLog: File,
        port: Int
    ): RunningApplicationContext {
        val preExisting = ApplicationRunner.findPidsListeningOnPort(port)
        appRunner.start(port)
        val pid = try {
            HttpUtils.waitForUrl("http://localhost:$port", timeoutMillis = config.appStartupTimeoutMillis)
            appRunner.waitUntilReady(port, preExisting, timeoutMillis = 15_000, pollIntervalMillis = 500)
                ?: throw IllegalStateException("Unable to determine Petclinic PID on port $port")
        } catch (e: Exception) {
            val diagnostics = StartupDiagnostics.buildStartupFailureMessage(
                port = port,
                logFile = appLog,
                preExisting = preExisting,
                timeoutMillis = config.appStartupTimeoutMillis
            )
            try {
                appRunner.stop()
            } catch (_: Exception) {
            }
            throw IllegalStateException(diagnostics, e)
        }
        appRunner.setDiscoveredPid(pid)
        return RunningApplicationContext(appRunner, pid, port, appLog)
    }

    private class ScenarioRunnerSingle(
        private val executor: ScenarioExecutor
    ) {
        fun runSingle(config: MeasurementConfig) {
            val appLogDir = RunLayout.createScenarioDir(config.resultsRootDir, config.scenarioFile.nameWithoutExtension, config.testRepetitions, config.iterations)
            val appLog = File(appLogDir, "petclinic.log")
            val appRunner = ApplicationRunner(config.petclinicDir, appLog)
            val preExisting = ApplicationRunner.findPidsListeningOnPort(config.appPort)
            try {
                appRunner.start(config.appPort)
                val pid = try {
                    HttpUtils.waitForUrl("http://localhost:${config.appPort}", timeoutMillis = config.appStartupTimeoutMillis)
                    appRunner.waitUntilReady(config.appPort, preExisting, timeoutMillis = 15_000, pollIntervalMillis = 500)
                        ?: throw IllegalStateException("Unable to determine Petclinic PID listening on port ${config.appPort}")
                } catch (e: Exception) {
                    val diagnostics = StartupDiagnostics.buildStartupFailureMessage(
                        port = config.appPort,
                        logFile = appLog,
                        preExisting = preExisting,
                        timeoutMillis = config.appStartupTimeoutMillis
                    )
                    FileUtils.writeString(File(appLogDir, "startup-failure.txt").absolutePath, diagnostics)
                    throw IllegalStateException(diagnostics, e)
                }
                appRunner.setDiscoveredPid(pid)
                val context = RunningApplicationContext(appRunner, pid, config.appPort, appLog)
                executor.execute(config, context, appLogDir)
            } finally {
                try {
                    appRunner.stop()
                } catch (_: Exception) {
                }
            }
        }
    }
}
