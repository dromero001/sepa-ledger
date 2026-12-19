package io.github.dromero001.sepaledger.application.port

import java.time.Instant

/** The append-only record of every command: who ran it, when, with which details and how it went. */
interface AuditLog {
    fun record(record: AuditRecord)

    /** Every record, oldest first. */
    fun findAll(): List<AuditRecord>
}

data class AuditRecord(
    val occurredAt: Instant,
    val user: String,
    val command: String,
    val details: String,
    val result: AuditResult,
    /** What happened, in words: a summary of the result, the broken rule or the error. */
    val message: String,
)

enum class AuditResult {
    /** The command did what it was asked. */
    SUCCEEDED,

    /** A business rule refused the command; nothing changed. */
    REJECTED,

    /** The command crashed; its changes were rolled back. */
    FAILED,
}
