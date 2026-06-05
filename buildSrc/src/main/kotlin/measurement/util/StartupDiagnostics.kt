package measurement.util

import measurement.components.ApplicationRunner
import java.io.File

object StartupDiagnostics {

    fun buildStartupFailureMessage(
        port: Int,
        logFile: File,
        preExisting: Set<Long>,
        timeoutMillis: Long
    ): String {
        val post = ApplicationRunner.findPidsListeningOnPort(port)
        val newPids = (post - preExisting).toList()
        val tail = FileUtils.tail(logFile, maxLines = 200)
        return buildString {
            append("Petclinic failed to become reachable on port ")
            append(port)
            append(" within ")
            append(timeoutMillis)
            append(" ms.")
            if (newPids.isNotEmpty()) {
                append(" New PIDs observed on port: ")
                append(newPids.joinToString(","))
                append('.')
            }
            if (post.isNotEmpty()) {
                append(" Current listeners on port: ")
                append(post.joinToString(","))
                append('.')
            }
            if (tail.isNotEmpty()) {
                append("\n--- petclinic.log (last ")
                append(tail.size)
                append(" lines) ---\n")
                tail.forEach { line ->
                    append(line)
                    append('\n')
                }
                append("--- end of petclinic.log ---")
            } else {
                append("\npetclinic.log did not produce any output before timeout.")
            }
        }
    }
}
