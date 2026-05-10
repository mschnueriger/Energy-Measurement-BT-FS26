package measurement.util

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class FileUtilsTest {

    @Test
    fun `timestampNow produces expected format`() {
        val ts = FileUtils.timestampNow()
        assertTrue(ts.matches(Regex("\\d{2}-\\d{2}-\\d{4}-\\d{2}-\\d{2}-\\d{2}(-\\d+)?")), "timestamp format unexpected: $ts")
    }

    @Test
    fun `ensureDir and writeJson create files and directories`() {
        val tmp = Files.createTempDirectory("fileutils-test").toFile()
        try {
            val nested = File(tmp, "nested/dir")
            val out = File(nested, "foo.json")
            FileUtils.writeJson(out.absolutePath, "{\"ok\":true}")

            assertTrue(nested.exists() && nested.isDirectory)
            assertTrue(out.exists())
            val content = FileUtils.readString(out.absolutePath)
            assertEquals("{\"ok\":true}", content)
        } finally {
            tmp.deleteRecursively()
        }
    }
}

