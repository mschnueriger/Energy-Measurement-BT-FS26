package tasks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.tasks.TaskAction
import measurement.util.FileUtils
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

open class BuildJoularCoreTask : DefaultTask() {

    @get:org.gradle.api.tasks.Internal
    var sourceDir: String = "build/tools/joularcore-src/joularcore-0.0.1-beta-1"

    @get:org.gradle.api.tasks.Internal
    var outputZip: String = "build/tools/joularcore.zip"

    private fun unzip(zipFile: File, targetDir: File) {
        ZipInputStream(zipFile.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val out = File(targetDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fos ->
                        zip.copyTo(fos)
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private fun downloadZipIfMissing(zipFile: File, versionHint: String) {
        if (zipFile.exists()) return

        val version = versionHint
        val url = "https://github.com/joular/joularcore/archive/refs/tags/$version.zip"
        logger.lifecycle("Downloading $url -> ${zipFile.absolutePath}")
        Files.createDirectories(zipFile.parentFile.toPath())
        URL(url).openStream().use { input ->
            Files.copy(input, zipFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @TaskAction
    fun buildJoularCore() {
        logger.lifecycle("BuildJoularCoreTask: building JoularCore from $sourceDir")

        val srcFile = project.file(sourceDir)

        // If source dir missing, attempt to download the zip using version parsed from sourceDir and unpack it.
        if (!srcFile.exists()) {
            val zipFile = project.layout.buildDirectory.file("tools/joularcore.zip").get().asFile

            // try to extract version from sourceDir (expects pattern .../joularcore-<version>)
            val version = sourceDir.substringAfterLast("joularcore-", "").takeIf { it.isNotBlank() }
                ?: throw GradleException("Cannot determine joularcore version from sourceDir: $sourceDir")

            try {
                downloadZipIfMissing(zipFile, version)
            } catch (e: Exception) {
                throw GradleException("Failed to download joularcore zip from GitHub: ${e.message}")
            }

            if (zipFile.exists()) {
                logger.lifecycle("Unpacking ${zipFile.absolutePath} to build/tools/joularcore-src")
                val targetRoot = project.layout.buildDirectory.dir("tools/joularcore-src").get().asFile
                targetRoot.mkdirs()
                unzip(zipFile, targetRoot)
            } else {
                throw GradleException("Source directory not found: ${srcFile.absolutePath} and no ${zipFile.absolutePath} to unpack.")
            }
        }

        val src = project.file(sourceDir)
        if (!src.exists()) {
            throw GradleException("Source directory still not found after unpack: ${src.absolutePath}")
        }

        val cargoToml = File(src, "Cargo.toml")
        if (!cargoToml.exists()) {
            throw GradleException("No Cargo.toml found in source directory: ${src.absolutePath}")
        }

        // Resolve cargo command (project property or env)
        val cargoCmdProvider = project.providers.gradleProperty("cargo.path")
            .orElse(project.providers.environmentVariable("CARGO_PATH"))
            .orElse("cargo")

        val cargoCmd = try {
            cargoCmdProvider.get()
        } catch (e: Exception) {
            "cargo"
        }

        // Verify cargo exists
        try {
            val checkPb = ProcessBuilder(listOf(cargoCmd, "--version"))
                .redirectErrorStream(true)
                .start()
            val out = checkPb.inputStream.bufferedReader().readText()
            val code = checkPb.waitFor()
            if (code != 0) {
                throw GradleException("cargo not usable: exit $code. Output: $out")
            }
            logger.lifecycle("Using cargo command: ${out.trim()}")
        } catch (e: Exception) {
            throw GradleException("Failed to run cargo --version: ${e.message}")
        }

        // Run cargo build --release
        val cmd = listOf(cargoCmd, "build", "--release")
        logger.lifecycle("Running cargo build in ${src.absolutePath} using command: ${cmd.joinToString(" ")}")

        val pb = ProcessBuilder(cmd)
            .directory(src)
            .redirectErrorStream(true)
        val process = pb.start()

        val output = process.inputStream.bufferedReader().readText()
        val finished = process.waitFor()
        if (finished != 0) {
            logger.error(output)
            throw GradleException("cargo build failed with exit code $finished. See output above.")
        }

        logger.lifecycle("cargo build completed")

        // Attempt to locate the built executable and copy it to build/tools/joularcore so EnergyProfiler can find it.
        try {
            val isWindows = System.getProperty("os.name").lowercase().contains("win")
            val exeName = if (isWindows) "joularcore.exe" else "joularcore"
            val candidate = File(src, "target/release/$exeName")
                .takeIf { it.exists() && it.isFile }
                ?: run {
                    File(src, "target/release").takeIf { it.exists() }?.listFiles()?.firstOrNull { it.name == exeName || it.name.startsWith(exeName) }
                }

            if (candidate != null && candidate.exists()) {
                val dest = project.layout.buildDirectory.file("tools/joularcore").get().asFile
                FileUtils.ensureDir(dest.parent ?: "build/tools")
                logger.lifecycle("Copying built executable ${candidate.absolutePath} -> ${dest.absolutePath}")
                Files.copy(candidate.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
                try {
                    dest.setExecutable(true, false)
                } catch (_: Exception) {
                }
            } else {
                logger.lifecycle("Built executable not found under target/release; skipping copy.")
            }
        } catch (e: Exception) {
            logger.warn("Failed to copy built executable into build/tools: ${e.message}")
        }

        // Ensure output dir exists for packaging (placeholder)
        FileUtils.ensureDir(File(outputZip).parent ?: "build/tools")
        logger.lifecycle("Packaging artifacts to $outputZip (placeholder)")
    }
}