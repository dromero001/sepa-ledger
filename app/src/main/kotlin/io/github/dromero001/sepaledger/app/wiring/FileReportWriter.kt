package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.port.ReportWriter
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes

/** Writes reports to the file the user chose in the save dialog, which has already asked before replacing it. */
class FileReportWriter : ReportWriter {
    override fun write(
        content: ByteArray,
        destination: Path,
    ) {
        destination.toAbsolutePath().parent?.createDirectories()
        destination.writeBytes(content)
    }
}
