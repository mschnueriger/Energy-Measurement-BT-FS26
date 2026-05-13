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
    val prewarmDurationSeconds: Property<Int> = project.objects.property(Int::class.java).convention(20)

    @get:Input
    val testRepetitions: Property<Int> = project.objects.property(Int::class.java).convention(1)

    @get:Input
    val appStartupTimeoutMillis: Property<Long> = project.objects.property(Long::class.javaObjectType).convention(300_000L)

    @TaskAction
    fun runMeasuredScenario() {
        project.findProperty("appStartupTimeoutMillis")?.toString()?.toLongOrNull()?.let { appStartupTimeoutMillis.set(it) }

        val config = MeasurementConfig(
            petclinicDir = petclinicDir.asFile.get(),
            scenarioFile = scenarioFile.asFile.get(),
            appPort = appPort.get(),
            joularCoreExecutablePath = joularCoreExecutablePath.get(),
            resultsRootDir = resultsRootDir.asFile.get(),
            appStartupTimeoutMillis = appStartupTimeoutMillis.get(),
            iterations = iterations.get().let { if (it > 0) it else null },
            prewarmIterations = prewarmIterations.get().let { if (it > 0) it else null },
            prewarmDurationSeconds = prewarmDurationSeconds.get().let { if (it > 0) it else 1 },
            testRepetitions = testRepetitions.get().let { if (it > 0) it else 1 }
        )

        // Delegate orchestration to the non-Gradle class
        MeasurementRunner(config).run()
        println("RunMeasuredScenarioTask: completed run for scenario ${config.scenarioFile.name}")
    }
}
