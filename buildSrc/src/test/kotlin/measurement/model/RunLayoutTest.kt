package measurement.model

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class RunLayoutTest {

    @Test
    fun `createScenarioDir and createRunLayoutUnder produce expected names and directories`() {
        val tmp = Files.createTempDirectory("runlayout-test").toFile()
        try {
            val scenarioName = "owners-list-20"
            val scenarioDir = RunLayout.createScenarioDir(tmp, scenarioName, repetitions = 3, iterations = 20)

            assertTrue(scenarioDir.exists() && scenarioDir.isDirectory)
            assertTrue(scenarioDir.name.contains("_n3_"))
            assertTrue(scenarioDir.name.contains("_i20__"))

            val runLayout = RunLayout.createRunLayoutUnder(scenarioDir, scenarioName, repetitions = 3, iterations = 20)
            assertTrue(runLayout.runDir.exists() && runLayout.runDir.isDirectory)
            assertEquals(scenarioDir.absolutePath, runLayout.runDir.parentFile.absolutePath)

            assertEquals(File(runLayout.runDir, "joularcore.csv").absolutePath, runLayout.joularCoreCsv.absolutePath)
            assertEquals(File(runLayout.runDir, "k6-summary.json").absolutePath, runLayout.k6SummaryJson.absolutePath)
            assertEquals(File(runLayout.runDir, "metadata.json").absolutePath, runLayout.metadataJson.absolutePath)

        } finally {
            tmp.deleteRecursively()
        }
    }
}

