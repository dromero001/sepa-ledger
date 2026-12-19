package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.ReportWriter
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.success
import java.nio.file.Path

data class ExportAuditLog(
    val destination: Path,
)

data class ExportedAuditLog(
    val destination: Path,
    val records: Int,
)

/** Exporting the audit log has no business rule that can refuse it; only the file system can fail. */
sealed interface ExportAuditLogError : DomainError

/**
 * Writes the audit log as CSV to a file the user chose. The export is a command like any other, so it is audited
 * too: the log shows who took a copy of it and when.
 */
class ExportAuditLogUseCase(
    private val auditLog: AuditLog,
    private val reports: ReportWriter,
    private val commands: CommandExecutor,
) {
    fun execute(command: ExportAuditLog): Outcome<ExportAuditLogError, ExportedAuditLog> =
        commands.execute(command, describe = { "Exported ${it.records} audit records to ${it.destination}" }) {
            val records = auditLog.findAll()
            reports.write(AuditLogCsv.render(records).toByteArray(Charsets.UTF_8), command.destination)
            success(ExportedAuditLog(command.destination, records.size))
        }
}
