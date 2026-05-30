package measurement.util

import java.io.File
import kotlin.math.max
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object FileUtils {
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy-HH-mm-ss")

    /**
     * Return a compact timestamp suitable for filenames.
     * Format: dd-MM-yyyy-HH-mm-ss (second precision, human-readable).
     */
    fun timestampNow(): String = LocalDateTime.now().format(dateTimeFormatter)

    fun ensureDir(path: String): File {
        val dir = File(path)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun writeString(path: String, content: String) {
        val file = File(path)
        ensureDir(file.parent ?: "/tmp")
        file.writeText(content)
    }

    fun tail(file: File, maxLines: Int = 200): List<String> {
        if (!file.exists() || !file.isFile) {
            return emptyList()
        }
        val allLines = file.readLines()
        val fromIndex = max(0, allLines.size - maxLines)
        return allLines.subList(fromIndex, allLines.size)
    }

    fun readString(path: String): String {
        return File(path).readText()
    }

    /**
     * Helper to write a JSON string to disk.
     */
    fun writeJson(path: String, json: String) {
        writeString(path, json)
    }

    fun copy(from: String, to: String, replaceExisting: Boolean = true) {
        val src = File(from).toPath()
        val dst = File(to).toPath()
        Files.createDirectories(dst.parent)
        if (replaceExisting) {
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING)
        } else {
            Files.copy(src, dst)
        }
    }
}
