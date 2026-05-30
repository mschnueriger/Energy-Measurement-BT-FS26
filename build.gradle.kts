import org.gradle.api.Task
import org.gradle.api.tasks.Exec
import tasks.BuildJoularCoreTask
import tasks.RunMeasuredScenarioTask
import tasks.RunScenarioMatrixTask
import tasks.RunJoularCoreAnalyzerTask
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

plugins {
    java
    base
    id("de.undercouch.download") version "5.6.0"
}

repositories {
    mavenCentral()
}

// Avoid name collision inside the task registration lambda by using a different local name
val explicitJoularCorePath = providers.gradleProperty("joularcore.path")
    .orElse(providers.gradleProperty("joularCoreExecutablePath"))

val shouldBuildJoularCore = !explicitJoularCorePath.isPresent

val joularCoreExecutablePathProvider = explicitJoularCorePath
    .orElse(layout.buildDirectory.file("tools/joularcore").map { it.asFile.absolutePath })

tasks.register<BuildJoularCoreTask>("buildJoularCore") {
    // config only
}

val petclinicBootJar = tasks.register<Exec>("buildPetclinicBootJar") {
    group = "Energy Measurement"
    description = "Build the Spring Petclinic bootable jar required by measurement tasks."
    workingDir = file("spring-petclinic")
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    if (isWindows) {
        commandLine("cmd", "/c", "gradlew.bat", "bootJar")
    } else {
        commandLine("./gradlew", "bootJar")
    }
    val petclinicBuildGradle = file("spring-petclinic/build.gradle")
    if (petclinicBuildGradle.exists()) {
        inputs.file(petclinicBuildGradle)
    }
    val petclinicSettingsGradle = file("spring-petclinic/settings.gradle")
    if (petclinicSettingsGradle.exists()) {
        inputs.file(petclinicSettingsGradle)
    }
    val petclinicSrcDir = file("spring-petclinic/src")
    if (petclinicSrcDir.exists()) {
        inputs.dir(petclinicSrcDir)
    }
    val petclinicGradlew = file("spring-petclinic/gradlew")
    if (petclinicGradlew.exists()) {
        inputs.file(petclinicGradlew)
    }
    outputs.dir(file("spring-petclinic/build/libs"))
    onlyIf {
        val libsDir = file("spring-petclinic/build/libs")
        val jarExists = libsDir.exists() && libsDir.listFiles()?.any { it.extension == "jar" } == true
        !jarExists
    }
}

val baseRunMeasuredScenarioTask = tasks.register<RunMeasuredScenarioTask>("runMeasuredScenario") {
    if (shouldBuildJoularCore) {
            dependsOn("buildJoularCore")
        }
    group = "Energy Measurement"
    petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
    scenarioFile.set(layout.projectDirectory.file(providers.gradleProperty("scenario").get()))
    appPort.set(8080)
    joularCoreExecutablePath.set(joularCoreExecutablePathProvider)
    resultsRootDir.set(layout.buildDirectory.dir("measurements"))
    // Optional CLI properties (pass via -Piterations=100 -PprewarmIterations=5)
    project.findProperty("iterations")?.toString()?.toIntOrNull()?.let { iterations.set(it) }
    project.findProperty("prewarmIterations")?.toString()?.toIntOrNull()?.let { prewarmIterations.set(it) }
    project.findProperty("testRepetitions")?.toString()?.toIntOrNull()?.let { testRepetitions.set(it) }
}

baseRunMeasuredScenarioTask.configure {
    dependsOn(petclinicBootJar)
}

tasks.register<RunScenarioMatrixTask>("runScenarioMatrix") {
    if (shouldBuildJoularCore) {
        dependsOn("buildJoularCore")
    }
    group = "Energy Measurement"
    description = "Run every scenario described in a JSON matrix (one Gradle invocation)."
    dependsOn(petclinicBootJar)
    scenarioMatrixFile.set(layout.projectDirectory.file(providers.gradleProperty("scenarioMatrixFile").get()))
    petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
    resultsRootDir.set(layout.buildDirectory.dir("measurements"))
    joularCoreExecutablePath.set(joularCoreExecutablePathProvider)
    project.findProperty("scenarioBasePort")?.toString()?.toIntOrNull()?.let { scenarioBasePort.set(it) }
    project.findProperty("appStartupTimeoutMillis")?.toString()?.toLongOrNull()?.let { appStartupTimeoutMillis.set(it) }
    project.findProperty("prewarmIterations")?.toString()?.toIntOrNull()?.let { prewarmIterations.set(it) }
    project.findProperty("prewarmDurationSeconds")?.toString()?.toIntOrNull()?.let { prewarmDurationSeconds.set(it) }
    project.findProperty("sharedApp")?.toString()?.toBooleanStrictOrNull()?.let { sharedApplication.set(it) }
    project.findProperty("resetStrategy")?.toString()?.let { resetStrategyId.set(it) }
}

tasks.register<RunJoularCoreAnalyzerTask>("runJoularCoreAnalyzer") {
    // Instantiates the buildSrc-provided Gradle task class which calls the analyzer's main method.
    // Additional configuration can be added here if the analyzer accepts arguments or needs environment setup.
}

val analyzeManualMeasuredScenarioTask = tasks.register<RunJoularCoreAnalyzerTask>("analyzeRunMeasuredScenario") {
    group = "Energy Measurement"
    description = "Analyze the results produced by the runMeasuredScenario task."
    dependsOn(baseRunMeasuredScenarioTask)
    analyzerRoot.set(baseRunMeasuredScenarioTask.flatMap { it.lastScenarioDir })
}

dependencies {
    implementation("org.json:json:20240303")
    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
}

tasks.test {
    useJUnitPlatform()
}

// --- Dynamically register a measured-scenario task for every .js file under scenarios/
//     and create directory-level aggregator tasks so the tasks are organized by folder structure.
// Strategy:
//  - Per-file tasks use short names (runMeasuredScenario_<basename>) and are grouped by a hierarchical group string:
//      "Energy Measurement/Unit Test Scenarios/Component Tests"
//  - Directory aggregator tasks have simple names (runScenarios_<sanitized_dir>) and are placed in the same hierarchical group.
//  - Top-level runAllScenarios depends on all directory aggregator tasks.

val scenariosDirFile = file("scenarios")
val scenarioFiles = fileTree(scenariosDirFile).matching { include("**/*.js") }.files.sortedBy { it.path }

val sweepTimestampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss")
val measurementSweepId = LocalDateTime.now().format(sweepTimestampFormat)
val measurementSweepDir = layout.buildDirectory.dir("measurements/$measurementSweepId")

// Keep a list of (relativePath -> taskProvider) pairs for later aggregation
val scenarioPairs = mutableListOf<Pair<String, TaskProvider<RunMeasuredScenarioTask>>>()
val runAndAnalyzePairs = mutableListOf<Pair<String, TaskProvider<Task>>>()

scenarioFiles.forEach { scFile ->
    val relPath = scenariosDirFile.toPath().relativize(scFile.toPath()).toString().replace("\\", "/")
    val baseName = scFile.nameWithoutExtension
    // Short, readable task names: basename only (sanitized), lowercase.
    val sanitizedBase = baseName.replace(Regex("[^A-Za-z0-9_-]"), "_").lowercase()
    // avoid collisions when same basename exists in multiple folders by appending a small numeric suffix
    var fileTaskName = "runMeasuredScenario_$sanitizedBase"
    var collisionIndex = 1
    while (tasks.names.contains(fileTaskName)) {
        collisionIndex++
        fileTaskName = "runMeasuredScenario_${sanitizedBase}_$collisionIndex"
    }

    // Build a hierarchical, snake_case group name from the file's parent directories so tooling shows nested folders.
    val parentParts = relPath.split("/").dropLast(1) // parent directories (may be empty)
    val groupSuffix = if (parentParts.isEmpty()) "" else parentParts.joinToString(".") {
        it.replace(Regex("[^A-Za-z0-9]"), "_").lowercase()
    }
    val groupName = if (groupSuffix.isEmpty()) "Energy Measurement" else "Energy Measurement." + groupSuffix

    val provider = tasks.register<RunMeasuredScenarioTask>(fileTaskName) {
        if (shouldBuildJoularCore) {
            dependsOn("buildJoularCore")
        }
        dependsOn(petclinicBootJar)
        // Group places the task under e.g. "Energy Measurement/unit_test_scenarios/component_tests"
        group = groupName
        description = "Run scenario $relPath"
        petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
        scenarioFile.set(layout.projectDirectory.file("scenarios/$relPath"))
        appPort.set(8080)
        joularCoreExecutablePath.set(joularCoreExecutablePathProvider)
        resultsRootDir.set(measurementSweepDir)
        project.findProperty("iterations")?.toString()?.toIntOrNull()?.let { iterations.set(it) }
        project.findProperty("prewarmIterations")?.toString()?.toIntOrNull()?.let { prewarmIterations.set(it) }
        project.findProperty("testRepetitions")?.toString()?.toIntOrNull()?.let { testRepetitions.set(it) }
    }
    scenarioPairs.add(relPath to provider)

    val analyzerTaskNameBase = "analyzeMeasuredScenario_$sanitizedBase"
    var analyzerTaskName = analyzerTaskNameBase
    var analyzerCollisionIndex = 1
    while (tasks.names.contains(analyzerTaskName)) {
        analyzerCollisionIndex++
        analyzerTaskName = "${analyzerTaskNameBase}_$analyzerCollisionIndex"
    }

    val analyzerTask = tasks.register<RunJoularCoreAnalyzerTask>(analyzerTaskName) {
        group = groupName
        description = "Analyze results for scenario $relPath."
        dependsOn(provider)
        analyzerRoot.set(provider.flatMap { it.lastScenarioDir })
    }

    var runAndAnalyzeTaskName = "runAndAnalyzeMeasuredScenario_$sanitizedBase"
    var analyzeCollisionIndex = 1
    while (tasks.names.contains(runAndAnalyzeTaskName)) {
        analyzeCollisionIndex++
        runAndAnalyzeTaskName = "runAndAnalyzeMeasuredScenario_${sanitizedBase}_$analyzeCollisionIndex"
    }

    val composite = tasks.register(runAndAnalyzeTaskName) {
        group = groupName
        description = "Run scenario $relPath and then analyze the results."
        dependsOn(analyzerTask)
    }
    runAndAnalyzePairs.add(relPath to composite)
}

// Build a set of all directory prefixes (every intermediate folder up to the file)
val allDirs = mutableSetOf<String>()
scenarioPairs.forEach { (rel, _) ->
    val parts = rel.split("/").dropLast(1) // remove the filename
    var acc = ""
    parts.forEach { part ->
        acc = if (acc.isEmpty()) part else "$acc/$part"
        allDirs.add(acc)
    }
}
// Also include the root (empty) if there are scenarios directly under scenarios/
if (scenarioPairs.any { it.first.indexOf('/') < 0 }) {
    allDirs.add("") // root-level scenarios
}

// Create a directory-level aggregator task for each directory prefix.
// Aggregator task names are short (based on leaf) and each aggregator is placed in a hierarchical group
// so IDEs and Gradle tooling that render group paths as folders will show the desired nesting.
// Example group: "Energy Measurement/unit_test_scenarios/component_tests"
val dirTaskProviders = allDirs.sorted().map { dir ->
    val leaf = dir.substringAfterLast('/').takeIf { it.isNotEmpty() } ?: "root"
    val sanitizedLeaf = leaf.replace(Regex("[^A-Za-z0-9]"), "_").lowercase()
    var taskName = "runScenarios_$sanitizedLeaf"
    var idx = 1
    while (tasks.names.contains(taskName)) {
        idx++
        taskName = "runScenarios_${sanitizedLeaf}_$idx"
    }

    val groupSuffix = if (dir.isEmpty()) "" else dir.split("/").joinToString(".") {
        it.replace(Regex("[^A-Za-z0-9]"), "_").lowercase()
    }
    val groupName = if (groupSuffix.isEmpty()) "Energy Measurement" else "Energy Measurement." + groupSuffix

    tasks.register(taskName) {
        group = groupName
        description = "Run all scenarios under '${if (dir.isEmpty()) "scenarios/" else "scenarios/$dir/"}'"
        // Collect all scenario tasks whose relative path starts with this directory prefix
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val deps = scenarioPairs.filter { it.first.startsWith(prefix) }.map { it.second }
        dependsOn(deps)
    }
}

val dirRunAndAnalyzeTaskProviders = allDirs.sorted().map { dir ->
    val leaf = dir.substringAfterLast('/').takeIf { it.isNotEmpty() } ?: "root"
    val sanitizedLeaf = leaf.replace(Regex("[^A-Za-z0-9]"), "_").lowercase()
    var taskName = "runAndAnalyzeScenarios_$sanitizedLeaf"
    var idx = 1
    while (tasks.names.contains(taskName)) {
        idx++
        taskName = "runAndAnalyzeScenarios_${sanitizedLeaf}_$idx"
    }

    val groupSuffix = if (dir.isEmpty()) "" else dir.split("/").joinToString(".") {
        it.replace(Regex("[^A-Za-z0-9]"), "_").lowercase()
    }
    val groupName = if (groupSuffix.isEmpty()) "Energy Measurement" else "Energy Measurement." + groupSuffix

    tasks.register(taskName) {
        group = groupName
        description = "Run and analyze all scenarios under '${if (dir.isEmpty()) "scenarios/" else "scenarios/$dir/"}'"
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val deps = runAndAnalyzePairs.filter { it.first.startsWith(prefix) }.map { it.second }
        dependsOn(deps)
    }
}

// Top-level convenience task to run all directory aggregator tasks
tasks.register("runAllScenarios") {
    group = "Energy Measurement"
    description = "Run all scenarios recursively under the scenarios/ directory (organized by folder tasks)."
    dependsOn(dirTaskProviders)
}

// Convenience supertask: run a measured scenario (or one of the generated per-file tasks)
// and then automatically run the JoularCore analyzer on the newly produced scenario-batch directory.
tasks.register("runAndAnalyzeScenario") {
    group = "Energy Measurement"
    description = "Run a measured scenario and then analyze the produced results (auto-detect newest scenario directory)."
    dependsOn(analyzeManualMeasuredScenarioTask)
}

// Convenience supertask: run every measured scenario (via runAllScenarios) and then analyze all produced batches.
tasks.register("runAndAnalyzeAllScenarios") {
    group = "Energy Measurement"
    description = "Run every scenario defined under the scenarios/ directory and then analyze the aggregate measurements."
    dependsOn(dirRunAndAnalyzeTaskProviders)
}
