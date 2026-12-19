package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import java.time.Instant

class SqliteAuditLog internal constructor(
    private val transactions: JdbcTransactionRunner,
) : AuditLog {
    override fun record(record: AuditRecord) {
        transactions.connection().update(
            """
            INSERT INTO audit_record (occurred_at, user_name, command, details, result, message)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            record.occurredAt.toString(),
            record.user,
            record.command,
            record.details,
            record.result.name,
            record.message,
        )
    }

    override fun findAll(): List<AuditRecord> =
        transactions.connection().query(
            "SELECT occurred_at, user_name, command, details, result, message FROM audit_record ORDER BY sequence",
        ) { row ->
            AuditRecord(
                occurredAt = Instant.parse(row.getString("occurred_at")),
                user = row.getString("user_name"),
                command = row.getString("command"),
                details = row.getString("details"),
                result = AuditResult.valueOf(row.getString("result")),
                message = row.getString("message"),
            )
        }
}
