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
            main.invoke(null, arrayOf<String>())
        } catch (e: Exception) {
            logger.error("Failed to run JoularCoreAnalyzer from buildSrc: ${'$'}e")
            throw e
        }
    }
}

