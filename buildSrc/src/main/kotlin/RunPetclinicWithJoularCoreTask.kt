import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.util.concurrent.TimeUnit

abstract class RunPetclinicWithJoularCoreTask : DefaultTask() {

    @get:InputDirectory
    abstract val petclinicDir: DirectoryProperty

    @get:Input
    abstract val joularCoreExecutablePath: Property<String>

    @get:OutputFile
    abstract val csvOutput: RegularFileProperty

    @get:Input
    abstract val appPort: Property<Int>

    @TaskAction
    fun runMeasured() {
        val gradlew = if (isWindows()) "gradlew.bat" else "./gradlew"
        val port = appPort.orNull ?: 8080
        val existingPids = findPidsListeningOnPort(port)

        if (existingPids.isNotEmpty()) {
            throw GradleException("Port $port is already in use by PID(s): $existingPids")
        }

        val bootRun = ProcessBuilder(
            gradlew,
            "bootRun",
            "--args=--spring.devtools.restart.enabled=false --server.port=$port"
        )
            .directory(petclinicDir.get().asFile)
            .redirectOutput(ProcessBuilder.Redirect.INHERIT)
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()

        logger.lifecycle("Started bootRun, Gradle PID = ${bootRun.pid()}")

        var appHandle: ProcessHandle? = null
        var joular: Process? = null

        try {
            waitForHttpReady("http://localhost:$port", Duration.ofSeconds(60))
            logger.lifecycle("Petclinic is reachable at http://localhost:$port")

            val appPid = waitForNewPidOnPort(
                port = port,
                existingPids = existingPids,
                timeout = Duration.ofSeconds(15)
            ) ?: throw GradleException("Could not find new process listening on port $port")

            logger.lifecycle("Detected Petclinic PID via port $port: $appPid")

            val currentPid = ProcessHandle.current().pid()
            if (appPid == currentPid) {
                throw GradleException("Refusing to attach to current Gradle process PID $appPid")
            }

            appHandle = ProcessHandle.of(appPid)
                .orElseThrow { GradleException("Could not access Petclinic JVM process $appPid") }

            joular = ProcessBuilder(
                joularCoreExecutablePath.get(),
                "--pid", appPid.toString(),
                "--file", csvOutput.get().asFile.absolutePath
            )
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()

            logger.lifecycle("Started JoularCore PID = ${joular.pid()}")

            appHandle.onExit().get()
            logger.lifecycle("Petclinic JVM exited")
        } finally {
            joular?.let {
                it.destroy()
                if (it.isAlive) {
                    it.waitFor(5, TimeUnit.SECONDS)
                }
                if (it.isAlive) {
                    it.destroyForcibly()
                }
            }

            appHandle?.let { handle ->
                val currentPid = ProcessHandle.current().pid()
                if (handle.pid() != currentPid && handle.isAlive) {
                    handle.destroy()
                    Thread.sleep(2000)
                }
                if (handle.pid() != currentPid && handle.isAlive) {
                    handle.destroyForcibly()
                }
            }

            if (bootRun.isAlive) {
                bootRun.destroy()
                bootRun.waitFor(5, TimeUnit.SECONDS)
            }
            if (bootRun.isAlive) {
                bootRun.destroyForcibly()
            }
        }
    }

    private fun waitForHttpReady(url: String, timeout: Duration) {
        val deadline = System.nanoTime() + timeout.toNanos()

        while (System.nanoTime() < deadline) {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 1000
                connection.readTimeout = 1000
                connection.instanceFollowRedirects = true

                val code = try {
                    connection.inputStream.use { }
                    connection.responseCode
                } finally {
                    connection.disconnect()
                }

                if (code in 200..499) {
                    return
                }
            } catch (_: Exception) {
            }

            Thread.sleep(1000)
        }

        throw GradleException("Petclinic did not become reachable at $url within ${timeout.seconds} seconds.")
    }

    private fun waitForNewPidOnPort(
        port: Int,
        existingPids: Set<Long>,
        timeout: Duration
    ): Long? {
        val deadline = System.nanoTime() + timeout.toNanos()

        while (System.nanoTime() < deadline) {
            val current = findPidsListeningOnPort(port)
            val newPids = current - existingPids
            if (newPids.isNotEmpty()) {
                return newPids.first()
            }
            Thread.sleep(500)
        }

        return null
    }

    private fun findPidsListeningOnPort(port: Int): Set<Long> {
        val command = if (isWindows()) {
            listOf("cmd", "/c", "netstat -ano | findstr :$port")
        } else {
            listOf("lsof", "-ti", "tcp:$port")
        }

        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()

        if (output.isBlank()) {
            return emptySet()
        }

        return if (isWindows()) {
            output.lineSequence()
                .mapNotNull { line ->
                    line.trim().split(Regex("\\s+")).lastOrNull()?.toLongOrNull()
                }
                .toSet()
        } else {
            output.lineSequence()
                .mapNotNull { it.trim().toLongOrNull() }
                .toSet()
        }
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
}