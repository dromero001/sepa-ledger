package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.TransactionRunner

/** Lists the audit log, the newest record first. */
class ListAuditRecordsQuery(
    private val transactions: TransactionRunner,
    private val auditLog: AuditLog,
) {
    fun execute(): List<AuditRecord> = transactions.inTransaction { auditLog.findAll().asReversed() }
}
