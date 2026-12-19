package io.github.dromero001.sepaledger.application.port

import java.nio.file.Path

/** Writes a report the user asked for (such as the audit log as CSV) to the file they chose, replacing it. */
fun interface ReportWriter {
    fun write(
        content: ByteArray,
        destination: Path,
    )
}
