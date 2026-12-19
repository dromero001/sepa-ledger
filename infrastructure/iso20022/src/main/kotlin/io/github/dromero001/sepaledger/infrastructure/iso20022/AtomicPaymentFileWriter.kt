package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.PaymentDocument
import io.github.dromero001.sepaledger.application.port.PaymentFileWriter
import io.github.dromero001.sepaledger.application.port.PaymentFileWriter.Result
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readBytes

/**
 * Writes payment files so that the destination only ever holds a complete file: the document goes to a temporary file
 * in the same folder, is forced to disk, and is then renamed to the destination. The rename never replaces an existing
 * file, so an earlier batch is never overwritten; writing the same document to the same place again is accepted.
 */
class AtomicPaymentFileWriter : PaymentFileWriter {
    override fun write(
        document: PaymentDocument,
        destination: Path,
    ): Result {
        val target = destination.toAbsolutePath()
        if (target.exists()) return existing(target, document)
        val temporary = Files.createTempFile(target.parent.createDirectories(), ".${target.fileName}", ".tmp")
        try {
            FileChannel.open(temporary, WRITE).use { channel ->
                val buffer = ByteBuffer.wrap(document.bytes)
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
            Files.move(temporary, target)
            return Result.WRITTEN
        } catch (_: FileAlreadyExistsException) {
            // Another file appeared at the destination while this one was being written.
            return existing(target, document)
        } finally {
            temporary.deleteIfExists()
        }
    }

    private fun existing(
        target: Path,
        document: PaymentDocument,
    ): Result =
        if (PaymentDocument(target.readBytes()) == document) Result.ALREADY_WRITTEN else Result.DESTINATION_TAKEN
}
