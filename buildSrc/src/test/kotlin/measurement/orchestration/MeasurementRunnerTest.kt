package measurement.orchestration

import com.sun.net.httpserver.HttpServer
import measurement.model.MeasurementConfig
import measurement.components.IApplicationRunner
import measurement.components.IEnergyProfiler
import measurement.components.ILoadGenerator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files

class MeasurementRunnerTest {

    private class FakeAppRunner : IApplicationRunner {
        var startCalled = 0
        var stopCalled = 0
        var discoveredPidSet: Long? = null
        private var scenarioDirName: String? = null

        override fun start(port: Int) { startCalled++ }
        override fun waitUntilReady(port: Int, preExisting: Set<Long>, timeoutMillis: Long, pollIntervalMillis: Long): Long? {
            // Return a deterministic fake PID
            return 12345L
        }

        override fun stop() { stopCalled++ }
        override fun setDiscoveredPid(pid: Long) { discoveredPidSet = pid }

        fun observeScenarioDir(dir: File) {
            scenarioDirName = dir.name
        }

        fun assertScenarioDirEncodesRepetitions(expectedRepetitions: Int) {
            val name = scenarioDirName ?: error("Scenario directory was not observed")
            assertTrue(
                name.contains("_n${expectedRepetitions}_"),
                "Scenario directory name should encode repetitions (expected _n${expectedRepetitions}_ but was $name)"
            )
        }
    }

    private class FakeProfiler : IEnergyProfiler {
        var startCount = 0
        var stopCount = 0
        var lastCsv: File? = null

        override fun start(joularExecutable: String, pid: Long, csvFile: File) {
            startCount++
            lastCsv = csvFile
            csvFile.parentFile?.mkdirs()
            csvFile.writeText("time,energy\n0,0\n")
        }

        override fun stop() {
            stopCount++
        }
    }

    private class FakeLoadGenerator : ILoadGenerator {
        var prewarmCalled = 0
        var runCalled = 0
        var lastPrewarmDurationSeconds: Int? = null

        override fun prewarmScenario(scenarioFile: File, targetPort: Int, stdoutLog: File, durationSeconds: Int, iterations: Int?) {
            prewarmCalled++
            lastPrewarmDurationSeconds = durationSeconds
            stdoutLog.parentFile?.mkdirs()
            stdoutLog.writeText("prewarm")
        }

        override fun runScenario(scenarioFile: File, targetPort: Int, summaryFile: File, stdoutLog: File, iterations: Int?) {
            runCalled++
            summaryFile.parentFile?.mkdirs()
            summaryFile.writeText("{\"summary\":true}")
            stdoutLog.parentFile?.mkdirs()
            stdoutLog.writeText("run")
        }
    }

    @Test
    fun `measurement runner creates per-run directories and artifacts`() {
        val tmp = Files.createTempDirectory("mrtest").toFile()
        val resultsRoot = File(tmp, "results")
        resultsRoot.mkdirs()

        val scenarioFile = File(tmp, "scenario.js").apply { writeText("// scenario") }
        val petclinicDir = File(tmp, "petclinic").apply { mkdirs() }

        val repetitions = 3
        val appPort = findFreePort()
        val stubServer = startStubServer(appPort)

        val config = MeasurementConfig(
            petclinicDir = petclinicDir,
            scenarioFile = scenarioFile,
            appPort = appPort,
            joularCoreExecutablePath = "",
            resultsRootDir = resultsRoot,
            iterations = 1,
            prewarmIterations = 1,
            prewarmDurationSeconds = 1,
            testRepetitions = repetitions
        )

        val appFake = FakeAppRunner()
        val profilerFake = FakeProfiler()
        val loadFake = FakeLoadGenerator()

        val runner = MeasurementRunner(
            config,
            applicationRunnerFactory = { _, _ -> appFake },
            energyProfilerFactory = { profilerFake },
            loadGeneratorFactory = { loadFake }
        )

        try {
            val scenarioDir = runner.run()
            assertTrue(scenarioDir != null && scenarioDir.exists())
            appFake.observeScenarioDir(scenarioDir!!)
            appFake.assertScenarioDirEncodesRepetitions(repetitions)

            val runDirs = scenarioDir.listFiles { file -> file.isDirectory } ?: arrayOf()
            // Expect exactly 'repetitions' run directories
            assertEquals(repetitions, runDirs.size)

            runDirs.forEach { runDir ->
                assertTrue(File(runDir, "joularcore.csv").exists(), "joularcore.csv missing in ${runDir.name}")
                assertTrue(File(runDir, "k6-summary.json").exists(), "k6-summary.json missing in ${runDir.name}")
                assertTrue(File(runDir, "metadata.json").exists(), "metadata.json missing in ${runDir.name}")
            }
        } finally {
            stubServer.stop(0)
        }

        // Orchestrator expectations
        assertEquals(1, appFake.startCalled, "Application should be started once per scenario batch")
        assertEquals(1, loadFake.prewarmCalled, "Prewarm should be called once")
        assertEquals(1, loadFake.lastPrewarmDurationSeconds, "Prewarm duration should be shortened for tests")
        assertEquals(repetitions, loadFake.runCalled, "Load generator should run once per repetition")
        assertEquals(repetitions, profilerFake.startCount, "Profiler should be started once per repetition")
        assertEquals(repetitions, profilerFake.stopCount, "Profiler should be stopped once per repetition")
    }

    @Test
    fun `measurement runner encodes iterations and repetitions in scenario metadata`() {
        val tmp = Files.createTempDirectory("mrtest-iter").toFile()
        val resultsRoot = File(tmp, "results")
        resultsRoot.mkdirs()

        val scenarioFile = File(tmp, "scenario.js").apply { writeText("// scenario") }
        val petclinicDir = File(tmp, "petclinic").apply { mkdirs() }

        val iterations = 20
        val repetitions = 4
        val appPort = findFreePort()
        val stubServer = startStubServer(appPort)

        val config = MeasurementConfig(
            petclinicDir = petclinicDir,
            scenarioFile = scenarioFile,
            appPort = appPort,
            joularCoreExecutablePath = "",
            resultsRootDir = resultsRoot,
            iterations = iterations,
            prewarmIterations = 1,
            prewarmDurationSeconds = 1,
            testRepetitions = repetitions
        )

        val appFake = FakeAppRunner()
        val profilerFake = FakeProfiler()
        val loadFake = FakeLoadGenerator()
        val runner = MeasurementRunner(
            config,
            applicationRunnerFactory = { _, _ -> appFake },
            energyProfilerFactory = { profilerFake },
            loadGeneratorFactory = { loadFake }
        )

        try {
            val scenarioDir = runner.run()
            assertTrue(scenarioDir != null && scenarioDir.exists())
            appFake.observeScenarioDir(scenarioDir!!)
            assertTrue(
                scenarioDir.name.contains("_n${repetitions}_i${iterations}"),
                "Scenario directory should encode repetitions and iterations"
            )

            val runDirs = scenarioDir.listFiles { file -> file.isDirectory } ?: arrayOf()
            assertEquals(repetitions, runDirs.size)
        } finally {
            stubServer.stop(0)
        }

        assertEquals(repetitions, loadFake.runCalled, "Load generator should run once per repetition")
        assertEquals(repetitions, profilerFake.startCount, "Profiler should be started once per repetition")
        assertEquals(repetitions, profilerFake.stopCount, "Profiler should be stopped once per repetition")
        assertEquals(1, loadFake.prewarmCalled, "Prewarm should still run once")
    }

    companion object {
        private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }

        private fun startStubServer(port: Int): HttpServer {
            val server = HttpServer.create(InetSocketAddress(port), 0)
            server.createContext("/") { exchange ->
                val response = byteArrayOf()
                exchange.sendResponseHeaders(200, response.size.toLong())
                exchange.responseBody.use { it.write(response) }
            }
            server.executor = null
            server.start()
            return server
        }
    }
}

