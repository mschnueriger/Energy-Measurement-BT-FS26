package tasks

import measurement.model.MeasurementConfig
import measurement.orchestration.MeasurementRunner
import measurement.orchestration.ScenarioBatchRunner
import measurement.orchestration.ScenarioExecutor
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class RunAllScenariosTask : DefaultTask() {

    @get:InputDirectory
    val scenariosDir: DirectoryProperty = project.objects.directoryProperty()

    @get:InputDirectory
    val petclinicDir: DirectoryProperty = project.objects.directoryProperty()

    @get:OutputDirectory
    val resultsRootDir: DirectoryProperty = project.objects.directoryProperty()

    @get:Input
    val joularCoreExecutablePath: Property<String> = project.objects.property(String::class.java)

    @get:Input
    val scenarioBasePort: Property<Int> = project.objects.property(Int::class.java).convention(8000)

    @get:Input
    val appStartupTimeoutMillis: Property<Long> = project.objects.property(Long::class.java).convention(300_000L)

    @get:Input
    val prewarmIterations: Property<Int> = project.objects.property(Int::class.java).convention(0)

    @get:Input
    val sharedApplication: Property<Boolean> = project.objects.property(Boolean::class.java).convention(false)

    @get:Input
    val resetStrategyId: Property<String> = project.objects.property(String::class.java).convention("noop")

    @get:Input
    val scenarioLimit: Property<Int> = project.objects.property(Int::class.java).convention(0)

    @TaskAction
    fun runAllScenarios() {
        val discoveredScenarioFiles = project.fileTree(scenariosDir).matching {
            include("**/*.js")
            exclude("**/archive/**")
        }.files.sortedBy { it.relativeTo(project.projectDir).invariantSeparatorsPath }

        val configuredLimit = scenarioLimit.get().coerceAtLeast(0)
        val scenarioFiles = if (configuredLimit > 0) discoveredScenarioFiles.take(configuredLimit) else discoveredScenarioFiles

        if (scenarioFiles.isEmpty()) {
            logger.lifecycle("No scenario files found under ${scenariosDir.asFile.get().relativeTo(project.projectDir)}")
            return
        }

        if (configuredLimit > 0 && scenarioFiles.size < discoveredScenarioFiles.size) {
            logger.lifecycle("Scenario limit active: running ${scenarioFiles.size} of ${discoveredScenarioFiles.size} discovered scenarios")
        }

        val petclinicDirFile = petclinicDir.asFile.get()
        val resultsDir = resultsRootDir.asFile.get()
        val joularPath = File(joularCoreExecutablePath.get()).absolutePath
        val basePort = scenarioBasePort.get()
        val startupTimeout = appStartupTimeoutMillis.get()
        val configuredPrewarmIterations = prewarmIterations.get()

        val configs = scenarioFiles.mapIndexed { index, scenarioFile ->
            val relativePath = scenarioFile.relativeTo(project.projectDir).invariantSeparatorsPath
            val defaults = classify(relativePath)
            val appPort = basePort + index

            logger.lifecycle(
                "Running scenario ${scenarioFile.nameWithoutExtension} on port $appPort " +
                    "(repetitions=${defaults.repetitions}, iterations=${defaults.iterations})"
            )

            MeasurementConfig(
                petclinicDir = petclinicDirFile,
                scenarioFile = scenarioFile,
                appPort = appPort,
                joularCoreExecutablePath = joularPath,
                resultsRootDir = resultsDir,
                appStartupTimeoutMillis = startupTimeout,
                iterations = defaults.iterations.takeIf { it > 0 },
                prewarmIterations = configuredPrewarmIterations.takeIf { it > 0 },
                testRepetitions = defaults.repetitions,
                sharedApplication = sharedApplication.get(),
                resetStrategyId = resetStrategyId.get()
            )
        }

        if (sharedApplication.get()) {
            val scenarioExecutor = ScenarioExecutor(
                energyProfilerFactory = { measurement.components.EnergyProfiler() },
                loadGeneratorFactory = { measurement.components.LoadGenerator() }
            )
            logger.lifecycle("Shared application mode enabled; running ${configs.size} scenarios in a single JVM")
            ScenarioBatchRunner(scenarioExecutor).runBatch(configs)
        } else {
            configs.forEach { MeasurementRunner(it).run() }
        }
    }

    private data class ScenarioDefaults(val iterations: Int, val repetitions: Int)

    private fun classify(path: String): ScenarioDefaults {
        val normalized = path.replace('\\', '/')
        return when {
            normalized.contains("scenarios/Unit Test Scenarios/Method Tests/") -> ScenarioDefaults(iterations = 50, repetitions = 3)
            normalized.contains("scenarios/Unit Test Scenarios/Component Tests/") -> ScenarioDefaults(iterations = 20, repetitions = 3)
            else -> ScenarioDefaults(iterations = 0, repetitions = 2)
        }
    }
}
