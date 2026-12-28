package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.util.UUID

/** A table that says which bank entry a transfer was settled, or returned, from. [name] is one of ours, never input. */
internal class BankEntryTable(
    private val transactions: JdbcTransactionRunner,
    private val name: String,
) {
    fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        bankReference: String?,
    ) {
        transactions.connection().update(
            "INSERT INTO $name (transfer_id, account_id, statement_id, entry_number, bank_reference) " +
                "VALUES (?, ?, ?, ?, ?)",
            transferId.toString(),
            accountId.toString(),
            entry.statementId.value,
            entry.entryNumber,
            bankReference,
        )
    }

    fun findBankReferences(): Map<TransferId, String> =
        transactions
            .connection()
            .query(
                "SELECT transfer_id, bank_reference FROM $name WHERE bank_reference IS NOT NULL",
            ) { row ->
                TransferId(UUID.fromString(row.getString("transfer_id"))) to row.getString("bank_reference")
            }.toMap()

    fun findAll(): Map<TransferId, BankEntryReference> =
        transactions
            .connection()
            .query("SELECT transfer_id, statement_id, entry_number FROM $name ORDER BY rowid") { row ->
                TransferId(UUID.fromString(row.getString("transfer_id"))) to
                    BankEntryReference(
                        BankStatementId.parse(row.getString("statement_id")).orCorrupt("statement_id"),
                        row.getInt("entry_number"),
                    )
            }.toMap()

    fun transferOf(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId? =
        transactions.connection().queryOne(
            "SELECT transfer_id FROM $name " +
                "WHERE account_id = ? AND statement_id = ? AND entry_number = ?",
            accountId.toString(),
            entry.statementId.value,
            entry.entryNumber,
        ) { row -> TransferId(UUID.fromString(row.getString("transfer_id"))) }
}
