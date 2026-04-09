import org.gradle.internal.os.OperatingSystem

plugins {
    base
    java
    id("de.undercouch.download") version "5.6.0"
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

val joularCoreVersion = "0.0.1-beta-1"

val isWindows = OperatingSystem.current().isWindows
val exeName = if (isWindows) "joularcore.exe" else "joularcore"

// Downloaded source zip
val joularCoreRepoZip = layout.buildDirectory.file("tools/joularcore.zip")

// Unpacked source root
val joularCoreSourceRoot = layout.buildDirectory.dir("tools/joularcore-src")

// Actual source folder after unzip
val joularCoreProjectDir = layout.buildDirectory.dir("tools/joularcore-src/joularcore-$joularCoreVersion")

// Local executable built by cargo
val localJoularCoreExe = layout.buildDirectory.file(
    "tools/joularcore-src/joularcore-$joularCoreVersion/target/release/$exeName"
)

// Optional externally provided executable
val envJoularCorePath = providers.environmentVariable("JOULARCORE_PATH")

// Final resolved executable path
val resolvedJoularCoreExe = envJoularCorePath.orElse(
    localJoularCoreExe.map { it.asFile.absolutePath }
)

tasks.register<de.undercouch.gradle.tasks.download.Download>("downloadJoularCoreSource") {
    src("https://github.com/joular/joularcore/archive/refs/tags/$joularCoreVersion.zip")
    dest(joularCoreRepoZip)
    overwrite(false)
    onlyIfModified(true)
}

tasks.register<Copy>("unpackJoularCoreSource") {
    dependsOn("downloadJoularCoreSource")
    from(zipTree(joularCoreRepoZip))
    into(joularCoreSourceRoot)
}

val cargoCmd = providers.gradleProperty("cargo.path")
    .orElse(providers.environmentVariable("CARGO_PATH"))
    .orElse("cargo")

tasks.register("verifyCargo") {
    doLast {
        println("Using cargo command: ${cargoCmd.get()}")
        val p = ProcessBuilder(cargoCmd.get(), "--version")
            .redirectErrorStream(true)
            .start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        check(p.exitValue() == 0) { "Cargo check failed: $out" }
        println(out)
    }
}

tasks.register<Exec>("buildJoularCore") {
    dependsOn("verifyCargo")
    workingDir = joularCoreProjectDir.get().asFile
    commandLine(cargoCmd.get(), "build", "--release", "--no-default-features")
    doFirst {
        println("Using cargo command: ${cargoCmd.get()}")
    }
}

tasks.register("printJoularCorePath") {
    dependsOn("buildJoularCore")
    doLast {
        println("JoularCore executable: ${resolvedJoularCoreExe.get()}")
    }
}

// Example wiring into your custom orchestration task
tasks.register<RunPetclinicWithJoularCoreTask>("runPetclinicWithJoularCore") {
    dependsOn("buildJoularCore")

    group = "application"
    description = "Runs Spring Petclinic and measures it with JoularCore"

    petclinicDir.set(layout.projectDirectory.dir("spring-petclinic"))
    joularCoreExecutablePath.set(resolvedJoularCoreExe)
    csvOutput.set(layout.buildDirectory.file("reports/petclinic-power.csv"))
    appPort.set(8080)
}