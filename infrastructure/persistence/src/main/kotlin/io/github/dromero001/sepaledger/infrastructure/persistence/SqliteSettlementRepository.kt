package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.util.UUID

class SqliteSettlementRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : SettlementRepository {
    override fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        bankReference: String?,
    ) {
        transactions.connection().update(
            "INSERT INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number, bank_reference) " +
                "VALUES (?, ?, ?, ?, ?)",
            transferId.toString(),
            accountId.toString(),
            entry.statementId.value,
            entry.entryNumber,
            bankReference,
        )
    }

    override fun findBankReferences(): Map<TransferId, String> =
        transactions
            .connection()
            .query(
                "SELECT transfer_id, bank_reference FROM transfer_settlement WHERE bank_reference IS NOT NULL",
            ) { row ->
                TransferId(UUID.fromString(row.getString("transfer_id"))) to row.getString("bank_reference")
            }.toMap()

    override fun findAll(): Map<TransferId, BankEntryReference> =
        transactions
            .connection()
            .query("SELECT transfer_id, statement_id, entry_number FROM transfer_settlement ORDER BY rowid") { row ->
                TransferId(UUID.fromString(row.getString("transfer_id"))) to
                    BankEntryReference(
                        BankStatementId.parse(row.getString("statement_id")).orCorrupt("statement_id"),
                        row.getInt("entry_number"),
                    )
            }.toMap()

    override fun transferSettledFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId? =
        transactions.connection().queryOne(
            "SELECT transfer_id FROM transfer_settlement " +
                "WHERE account_id = ? AND statement_id = ? AND entry_number = ?",
            accountId.toString(),
            entry.statementId.value,
            entry.entryNumber,
        ) { row -> TransferId(UUID.fromString(row.getString("transfer_id"))) }
}
