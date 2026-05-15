package tasks

import measurement.model.MeasurementConfig
import measurement.orchestration.MeasurementRunner
import measurement.orchestration.ScenarioBatchRunner
import measurement.orchestration.ScenarioExecutor
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.json.JSONArray
import java.io.File

abstract class RunScenarioMatrixTask : DefaultTask() {

    @get:InputFile
    val scenarioMatrixFile: RegularFileProperty = project.objects.fileProperty()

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
    val prewarmDurationSeconds: Property<Int> = project.objects.property(Int::class.java).convention(5)

    @get:Input
    val sharedApplication: Property<Boolean> = project.objects.property(Boolean::class.java).convention(false)

    @get:Input
    val resetStrategyId: Property<String> = project.objects.property(String::class.java).convention("noop")

    @TaskAction
    fun runMatrix() {
        val matrixText = scenarioMatrixFile.asFile.get().readText()
        val matrix = JSONArray(matrixText)

        if (matrix.length() == 0) {
            logger.lifecycle("Scenario matrix empty; nothing to run.")
            return
        }

        val petclinicDirFile = petclinicDir.asFile.get()
        val resultsDir = resultsRootDir.asFile.get()
        val joularPath = File(joularCoreExecutablePath.get()).absolutePath
        val basePort = scenarioBasePort.get()
        val startupTimeout = appStartupTimeoutMillis.get()
        val configuredPrewarmIterations = prewarmIterations.get()
        val configuredPrewarmDuration = prewarmDurationSeconds.get()
        val normalizedPrewarmDuration = if (configuredPrewarmDuration > 0) configuredPrewarmDuration else 1

        val configs = mutableListOf<MeasurementConfig>()
        for (index in 0 until matrix.length()) {
            val scenarioObj = matrix.getJSONObject(index)
            val scenarioPath = scenarioObj.getString("path")
            val scenarioFile = project.layout.projectDirectory.file(scenarioPath).asFile
            val iterations = scenarioObj.optInt("iterations", 0)
            val repetitions = scenarioObj.optInt("repetitions", 1).coerceAtLeast(1)
            val slug = scenarioObj.optString("slug", scenarioFile.nameWithoutExtension)
            val appPort = basePort + index

            logger.lifecycle("Running scenario $slug on port $appPort (repetitions=$repetitions, iterations=$iterations)")
            val config = MeasurementConfig(
                petclinicDir = petclinicDirFile,
                scenarioFile = scenarioFile,
                appPort = appPort,
                joularCoreExecutablePath = joularPath,
                resultsRootDir = resultsDir,
                appStartupTimeoutMillis = startupTimeout,
                iterations = iterations.takeIf { it > 0 },
                prewarmIterations = configuredPrewarmIterations.takeIf { it > 0 },
                prewarmDurationSeconds = normalizedPrewarmDuration,
                testRepetitions = repetitions,
                sharedApplication = sharedApplication.get(),
                resetStrategyId = resetStrategyId.get()
            )
            configs.add(config)
        }

        val shared = sharedApplication.get()
        if (shared) {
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
}
