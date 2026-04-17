import tasks.BuildJoularCoreTask
import tasks.RunMeasuredScenarioTask

plugins {
    base
    id("de.undercouch.download") version "5.6.0"
}

// Avoid name collision inside the task registration lambda by using a different local name
val joularCoreExecutablePathProvider = providers.gradleProperty("joularcore.path")
    .orElse(layout.buildDirectory.file("tools/joularcore").map { it.asFile.absolutePath })

tasks.register<BuildJoularCoreTask>("buildJoularCore") {
    // config only
}

tasks.register<RunMeasuredScenarioTask>("runMeasuredScenario") {
    doNotTrackState("This task launches external processes and should not participate in incremental state tracking")

    dependsOn("buildJoularCore")

    petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
    scenarioFile.set(layout.projectDirectory.file(providers.gradleProperty("scenario").get()))
    appPort.set(8080)
    joularCoreExecutablePath.set(joularCoreExecutablePathProvider)
    resultsRootDir.set(layout.buildDirectory.dir("measurements"))
}