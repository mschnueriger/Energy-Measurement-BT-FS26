package tasks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import measurement.model.MeasurementConfig
import measurement.orchestration.MeasurementRunner

/**
 * Task exposed to root build script as tasks.register<RunMeasuredScenarioTask>("runMeasuredScenario")
 *
 * Defines explicit Gradle properties that the root build script configures:
 *  - petclinicDir: DirectoryProperty
 *  - scenarioFile: RegularFileProperty
 *  - appPort: Property<Int>
 *  - joularCoreExecutablePath: Property<String>
 *  - resultsRootDir: DirectoryProperty
 *
 * Annotated so Gradle can understand inputs/outputs.
 */
open class RunMeasuredScenarioTask : DefaultTask() {

    @get:InputDirectory
    val petclinicDir: DirectoryProperty = project.objects.directoryProperty()

    @get:InputFile
    val scenarioFile: RegularFileProperty = project.objects.fileProperty()

    @get:Input
    val appPort: Property<Int> = project.objects.property(Int::class.java)

    @get:Input
    val joularCoreExecutablePath: Property<String> = project.objects.property(String::class.java)

    @get:OutputDirectory
    val resultsRootDir: DirectoryProperty = project.objects.directoryProperty()

    @get:Input
    val iterations: Property<Int> = project.objects.property(Int::class.java).convention(0)

    @get:Input
    val prewarmIterations: Property<Int> = project.objects.property(Int::class.java).convention(0)

    @get:Input
    val testRepetitions: Property<Int> = project.objects.property(Int::class.java).convention(1)

    @get:org.gradle.api.tasks.Internal
    val lastScenarioDir: Property<String> = project.objects.property(String::class.java)

    @TaskAction
    fun runMeasuredScenario() {
        val startupTimeoutMillis = project.findProperty("appStartupTimeoutMillis")?.toString()?.toLongOrNull()
            ?: 300_000L

        val config = MeasurementConfig(
            petclinicDir = petclinicDir.asFile.get(),
            scenarioFile = scenarioFile.asFile.get(),
            appPort = appPort.get(),
            joularCoreExecutablePath = joularCoreExecutablePath.get(),
            resultsRootDir = resultsRootDir.asFile.get(),
            appStartupTimeoutMillis = startupTimeoutMillis,
            iterations = iterations.get().let { if (it > 0) it else null },
            prewarmIterations = prewarmIterations.get().let { if (it > 0) it else null },
            testRepetitions = testRepetitions.get().let { if (it > 0) it else 1 }
        )

        // Delegate orchestration to the non-Gradle class
        val scenarioDir = MeasurementRunner(config).run()
        val recordedDir = scenarioDir ?: config.resultsRootDir
        lastScenarioDir.set(recordedDir.absolutePath)
        println("RunMeasuredScenarioTask: completed run for scenario ${config.scenarioFile.name}")
    }
}
