package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import java.time.Instant

/**
 * A bank statement as it was imported: the bank's file, kept unchanged as the record of what the bank reported, with
 * what identifies it. Its reconciliation is never stored; it is derived again each time it is shown.
 */
data class StoredBankStatement(
    val accountId: AccountId,
    val statementId: BankStatementId,
    /** The identification of the bank's message (`GrpHdr/MsgId`). */
    val messageId: String,
    /** When the bank created the statement. */
    val createdAt: Instant,
    val importedAt: Instant,
    /** The name of the file it was imported from, without its folder. */
    val fileName: String,
    val numberOfEntries: Int,
    val document: BankStatementDocument,
) {
    /** What identifies the statement, without its document. */
    val summary: BankStatementSummary
        get() =
            BankStatementSummary(accountId, statementId, messageId, createdAt, importedAt, fileName, numberOfEntries)
}

/** An imported bank statement without its document: what the lists and the reconciliation show. */
data class BankStatementSummary(
    val accountId: AccountId,
    val statementId: BankStatementId,
    val messageId: String,
    val createdAt: Instant,
    val importedAt: Instant,
    val fileName: String,
    val numberOfEntries: Int,
)

/** The bytes of a bank statement file, compared by content. */
class BankStatementDocument(
    bytes: ByteArray,
) {
    private val content = bytes.copyOf()

    val bytes: ByteArray get() = content.copyOf()

    val size: Int get() = content.size

    override fun equals(other: Any?): Boolean = other is BankStatementDocument && content.contentEquals(other.content)

    override fun hashCode(): Int = content.contentHashCode()

    override fun toString(): String = "BankStatementDocument(${content.size} bytes)"
}
