package measurement.orchestration

import measurement.components.IEnergyProfiler
import measurement.components.ILoadGenerator
import measurement.model.MeasurementConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class ScenarioExecutorTest {

    private class FakeProfiler : IEnergyProfiler {
        var startCount = 0
        var stopCount = 0

        override fun start(joularExecutable: String, pid: Long, csvFile: File) {
            startCount++
            csvFile.parentFile?.mkdirs()
            csvFile.writeText("time,energy\n0,0\n")
        }

        override fun stop() {
            stopCount++
        }
    }

    private class FakeLoadGenerator : ILoadGenerator {
        var prewarmCalls = 0
        var runCalls = 0
        val scenarioNames = mutableListOf<String>()

        override fun prewarmScenario(scenarioFile: File, targetPort: Int, stdoutLog: File, iterations: Int) {
            prewarmCalls++
            stdoutLog.parentFile?.mkdirs()
            stdoutLog.writeText("prewarm")
        }

        override fun runScenario(scenarioFile: File, targetPort: Int, summaryFile: File, stdoutLog: File, iterations: Int?) {
            runCalls++
            scenarioNames += scenarioFile.nameWithoutExtension
            summaryFile.parentFile?.mkdirs()
            summaryFile.writeText("{\"summary\":true}")
            stdoutLog.parentFile?.mkdirs()
            stdoutLog.writeText("run")
        }
    }

    @Test
    fun `scenario executor writes batch artifacts for shared scenario directory`() {
        val tmp = Files.createTempDirectory("scenario-executor-test").toFile()
        val resultsRoot = File(tmp, "results").apply { mkdirs() }
        val scenarioDir = File(resultsRoot, "shared-batch/test-scenario").apply { mkdirs() }
        val petclinicDir = File(tmp, "petclinic").apply { mkdirs() }
        val scenarioFile = File(tmp, "scenario.js").apply { writeText("// scenario") }

        val profiler = FakeProfiler()
        val loadGenerator = FakeLoadGenerator()
        val executor = ScenarioExecutor(
            energyProfilerFactory = { profiler },
            loadGeneratorFactory = { loadGenerator }
        )

        val config = MeasurementConfig(
            petclinicDir = petclinicDir,
            scenarioFile = scenarioFile,
            appPort = 8080,
            joularCoreExecutablePath = "",
            resultsRootDir = resultsRoot,
            iterations = 3,
            prewarmIterations = 1,
            testRepetitions = 2,
            sharedApplication = true,
            resetStrategyId = "noop"
        )

        val context = RunningApplicationContext(
            applicationRunner = object : measurement.components.IApplicationRunner {
                override fun start(port: Int) = Unit
                override fun waitUntilReady(port: Int, preExisting: Set<Long>, timeoutMillis: Long, pollIntervalMillis: Long): Long = 99L
                override fun stop() = Unit
                override fun setDiscoveredPid(pid: Long) = Unit
            },
            pid = 99L,
            port = 8080,
            logFile = File(scenarioDir, "petclinic.log")
        )

        executor.execute(config, context, scenarioDir)

        assertEquals(1, loadGenerator.prewarmCalls)
        assertEquals(2, loadGenerator.runCalls)
        assertEquals(2, profiler.startCount)
        assertEquals(2, profiler.stopCount)

        val runDirs = scenarioDir.listFiles { file -> file.isDirectory }?.sortedBy { it.name }.orEmpty()
        assertEquals(2, runDirs.size)
        runDirs.forEach { runDir ->
            assertTrue(File(runDir, "joularcore.csv").exists())
            assertTrue(File(runDir, "k6-summary.json").exists())
            assertTrue(File(runDir, "metadata.json").exists())
            assertTrue(File(runDir, "k6-stdout.log").exists())
        }
        assertTrue(File(scenarioDir, "k6-prewarm-stdout.log").exists())
    }
}
