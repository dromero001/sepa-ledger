package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.PaymentDocument
import io.github.dromero001.sepaledger.application.port.PaymentFileWriter.Result
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText

class AtomicPaymentFileWriterTest {
    @TempDir
    lateinit var directory: Path

    private val writer = AtomicPaymentFileWriter()
    private val document = PaymentDocument("<Document>batch 1</Document>".toByteArray())

    @Test
    fun `writes the document, creating the destination folder`() {
        val destination = directory.resolve("exports").resolve("MSG-1.xml")

        writer.write(document, destination) shouldBe Result.WRITTEN

        destination.readText() shouldBe "<Document>batch 1</Document>"
    }

    @Test
    fun `accepts writing the same document to the same place again`() {
        val destination = directory.resolve("MSG-1.xml")
        writer.write(document, destination)

        writer.write(document, destination) shouldBe Result.ALREADY_WRITTEN
    }

    @Test
    fun `never overwrites a different file`() {
        val destination = directory.resolve("MSG-1.xml")
        destination.writeText("an earlier batch")

        writer.write(document, destination) shouldBe Result.DESTINATION_TAKEN

        destination.readText() shouldBe "an earlier batch"
    }

    @Test
    fun `leaves no temporary file behind`() {
        writer.write(document, directory.resolve("MSG-1.xml"))
        writer.write(document, directory.resolve("MSG-1.xml"))
        directory.resolve("MSG-2.xml").writeText("other")
        writer.write(document, directory.resolve("MSG-2.xml"))

        val names = directory.listDirectoryEntries().map { it.fileName.toString() }

        names.sorted() shouldBe listOf("MSG-1.xml", "MSG-2.xml")
    }
}
