package measurement.components

import measurement.util.FileUtils
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Minimal JoularCore wrapper that can start and stop a profiling process.
 *
 * Usage:
 *   val p = EnergyProfiler()
 *   p.start(pathToJoularCore, pid, csvFile)
 *   ...
 *   p.stop()
 */
class EnergyProfiler : IEnergyProfiler {

    private var process: Process? = null
    private var outputFile: File? = null

    /**
     * Start joularcore with arguments --pid <pid> --file <csvFile>
     * The [joularExecutable] may be an absolute path or a hint; when missing we try to locate a built binary.
     * This method redirects joularcore stdout/stderr to a companion .joular.log file next to the csvFile.
     *
     * If starting fails, the method logs and returns without throwing to keep orchestrator tolerant.
     */
    override fun start(joularExecutable: String, pid: Long, csvFile: File) {
        stop() // ensure no previous instance

        val parent = FileUtils.ensureDir(csvFile.parent ?: "/tmp")
        outputFile = csvFile

        val logFile = File(parent, "${csvFile.nameWithoutExtension}.joular.log")
        FileUtils.ensureDir(logFile.parent ?: "/tmp")

        val workspaceRoot = resolveWorkspaceRoot()

        fun resolveProvidedExecutable(): File? {
            if (joularExecutable.isBlank()) return null
            val provided = File(joularExecutable)
            val candidates = mutableListOf<File>()
            if (provided.isAbsolute) {
                candidates += provided
            } else {
                candidates += File(workspaceRoot, joularExecutable)
                candidates += provided
            }
            return candidates.firstOrNull { it.exists() && it.isFile }
        }

        // Resolve executable: prefer provided path if it exists, otherwise try to discover a built binary.
        var resolvedExec: File? = null
        try {
            resolvedExec = resolveProvidedExecutable()
            if (resolvedExec == null) {
                // Search common build output locations under ./build/tools and build/tools/joularcore-src
                val candidates = listOf("joularcore", "joularcore.exe")
                val found = workspaceRoot.walkTopDown()
                    .filter { it.isFile && candidates.contains(it.name) && it.absolutePath.contains("target${File.separator}release") }
                    .firstOrNull()
                if (found != null) {
                    resolvedExec = found
                } else {
                    // Fallback: any candidate under build/tools
                    val fallback = File(workspaceRoot, "build/tools").takeIf { it.exists() }?.walkTopDown()
                        ?.filter { it.isFile && candidates.contains(it.name) }
                        ?.firstOrNull()
                    if (fallback != null) resolvedExec = fallback
                }
            }
        } catch (_: Exception) {
        }

        if (resolvedExec == null) {
            // Do not throw — make profiler optional. Caller will receive that profiler wasn't started.
            println("EnergyProfiler: joularcore executable not found (tried '$joularExecutable'); skipping energy profiling")
            return
        }

        // Ensure executable bit on POSIX systems
        try {
            resolvedExec.setExecutable(true, false)
        } catch (_: Exception) {
        }

        val cmd = listOf(resolvedExec.absolutePath, "--pid", pid.toString(), "--file", csvFile.absolutePath)
        val pb = ProcessBuilder(cmd)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
            .redirectErrorStream(true)

        try {
            process = pb.start()
            println("EnergyProfiler: started joularcore (${resolvedExec.absolutePath}) pid=${process?.pid()}")
        } catch (e: Exception) {
            // Log and skip profiling instead of throwing
            println("EnergyProfiler: failed to start joularcore (${resolvedExec.absolutePath}): ${e.message}")
            process = null
        }
    }

    /**
     * Stop the running joularcore process if any. Attempts graceful stop then forcible kill.
     */
    override fun stop() {
        try {
            process?.destroy()
            if (process != null && process!!.isAlive) {
                process!!.waitFor(5, TimeUnit.SECONDS)
            }
            if (process != null && process!!.isAlive) {
                process!!.destroyForcibly()
            }
        } catch (_: Exception) {
        } finally {
            process = null
        }
    }
}

private fun resolveWorkspaceRoot(): File {
    val envCandidates = listOf("GITHUB_WORKSPACE", "RUNNER_WORKSPACE", "WORKSPACE")
    envCandidates.forEach { key ->
        val value = System.getenv(key)
        if (!value.isNullOrBlank()) {
            val candidate = File(value)
            if (candidate.exists()) {
                return candidate
            }
        }
    }
    return try {
        File(".").canonicalFile
    } catch (_: Exception) {
        File(".").absoluteFile
    }
}
