package io.github.dromero001.sepaledger.app.wiring

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

class FileReportWriterTest {
    @TempDir
    lateinit var folder: Path

    @Test
    fun `writes the report, creating the folder if needed`() {
        val destination = folder.resolve("reports/audit.csv")

        FileReportWriter().write("a,b\r\n".toByteArray(), destination)

        destination.readText() shouldBe "a,b\r\n"
    }

    @Test
    fun `replaces a file the user chose to overwrite`() {
        val destination = folder.resolve("audit.csv").also { it.writeText("old content that is longer") }

        FileReportWriter().write("new".toByteArray(), destination)

        destination.readText() shouldBe "new"
    }
}
