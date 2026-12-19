package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditRecord

/**
 * The audit log as CSV (RFC 4180): a header, one line per record, CRLF line endings, and quotes around the fields
 * that need them. A field that a spreadsheet would run as a formula is prefixed with an apostrophe (OWASP's advice
 * against CSV injection), because audit details contain text typed by users.
 */
object AuditLogCsv {
    private const val HEADER = "occurred_at,user,command,result,message,details"
    private const val LINE_END = "\r\n"
    private val formulaStarts = setOf('=', '+', '-', '@', '\t', '\r')
    private const val QUOTE = "\""
    private val needQuotes = setOf(',', '"', '\r', '\n')

    fun render(records: List<AuditRecord>): String =
        buildString {
            append(HEADER).append(LINE_END)
            records.forEach { record ->
                listOf(
                    record.occurredAt.toString(),
                    record.user,
                    record.command,
                    record.result.name,
                    record.message,
                    record.details,
                ).joinTo(this, separator = ",", transform = ::field)
                append(LINE_END)
            }
        }

    private fun field(value: String): String {
        val safe = if (value.firstOrNull() in formulaStarts) "'$value" else value
        return if (safe.any { it in needQuotes }) QUOTE + safe.replace(QUOTE, QUOTE + QUOTE) + QUOTE else safe
    }
}
