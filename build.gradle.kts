import tasks.BuildJoularCoreTask
import tasks.RunMeasuredScenarioTask

plugins {
    java
    base
    id("de.undercouch.download") version "5.6.0"
}

repositories {
    mavenCentral()
}

// Avoid name collision inside the task registration lambda by using a different local name
val joularCoreExecutablePathProvider = providers.gradleProperty("joularcore.path")
    .orElse(layout.buildDirectory.file("tools/joularcore").map { it.asFile.absolutePath })

tasks.register<BuildJoularCoreTask>("buildJoularCore") {
    // config only
}

tasks.register<RunMeasuredScenarioTask>("runMeasuredScenario") {
    dependsOn("buildJoularCore")
    group = "Energy Measurement"
    petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
    scenarioFile.set(layout.projectDirectory.file(providers.gradleProperty("scenario").get()))
    appPort.set(8080)
    joularCoreExecutablePath.set(joularCoreExecutablePathProvider)
    resultsRootDir.set(layout.buildDirectory.dir("measurements"))
}

tasks.register<JavaExec>("runJoularCoreAnalyzer") {
    group = "Energy Measurement"
    description = "Runs the JoularCoreAnalyzer over measurement CSV files."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("analysis.JoularCoreAnalyzer")
    workingDir = projectDir
}

dependencies {
    implementation("org.json:json:20240303")
}