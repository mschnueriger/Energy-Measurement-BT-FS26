package tasks

import org.gradle.api.DefaultTask
import org.gradle.api.tasks.TaskAction

@Suppress("unused")
open class RunJoularCoreAnalyzerTask : DefaultTask() {

    init {
        group = "Energy Measurement"
        description = "Runs the JoularCoreAnalyzer located in buildSrc"
    }

    @TaskAction
    fun runAnalyzer() {
        // Call the analyzer class directly since it's in buildSrc
        try {
            val clazz = Class.forName("analysis.JoularCoreAnalyzer")
            val main = clazz.getMethod("main", Array<String>::class.java)
            // Allow passing a custom root path via Gradle property -PanalyzerRoot=/path/to/dir
            val supplied = project.findProperty("analyzerRoot")?.toString()
            val rootToUse = supplied ?: run {
                // If not supplied, attempt to use the most-recent scenario-batch directory under build/measurements
                try {
                    val measurementsDir = project.layout.buildDirectory.dir("measurements").get().asFile
                    if (measurementsDir.exists()) {
                        val dirs = measurementsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
                        val newest = dirs.maxByOrNull { it.lastModified() }
                        newest?.absolutePath
                    } else null
                } catch (e: Exception) {
                    null
                }
            }

            if (rootToUse != null) {
                main.invoke(null, arrayOf(rootToUse))
            } else {
                // no override and no detected directory — call analyzer with no args (it will use its internal default)
                main.invoke(null, arrayOf<String>())
            }
        } catch (e: Exception) {
            logger.error("Failed to run JoularCoreAnalyzer from buildSrc: ${'$'}e")
            throw e
        }
    }
}
