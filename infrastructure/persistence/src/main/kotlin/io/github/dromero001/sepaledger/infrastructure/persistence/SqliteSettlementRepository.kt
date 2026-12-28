package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.transfer.TransferId

class SqliteSettlementRepository internal constructor(
    transactions: JdbcTransactionRunner,
) : SettlementRepository {
    private val table = BankEntryTable(transactions, "transfer_settlement")

    override fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        bankReference: String?,
    ) = table.add(transferId, accountId, entry, bankReference)

    override fun findAll(): Map<TransferId, BankEntryReference> = table.findAll()

    override fun findBankReferences(): Map<TransferId, String> = table.findBankReferences()

    override fun transferSettledFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId? = table.transferOf(accountId, entry)
}
