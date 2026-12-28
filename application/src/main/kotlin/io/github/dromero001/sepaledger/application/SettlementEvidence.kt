package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId

/** The imported bank statements as evidence that the bank executed a transfer (ADR 13). */
class SettlementEvidence(
    private val transactions: TransactionRunner,
    private val transfers: TransferRepository,
    private val accounts: AccountRepository,
    private val statements: BankStatementRepository,
    private val reader: BankStatementReader,
    private val reconciler: StatementReconciler,
) {
    /**
     * The statement [entry] belongs to, or null if none was imported for the account that pays [transferId]. Called
     * before the settlement's transaction, so that reading the file never holds the ledger's write lock; a stored
     * statement never changes, so it is still true inside.
     */
    fun statementOf(
        transferId: TransferId,
        entry: BankEntryReference,
    ): BankStatement? =
        transactions
            .inTransaction {
                transfers.findById(transferId)?.let { statements.find(it.details.debtorAccountId, entry.statementId) }
            }?.let(reader::readStored)

    /** Whether reconciliation proposes [transfer] for [entry] now, inside the settlement's transaction. */
    fun supports(
        statement: BankStatement,
        entry: BankEntryReference,
        transfer: Transfer,
    ): Boolean {
        val account = checkNotNull(accounts.findById(transfer.details.debtorAccountId)) { "Unknown account" }
        val proposal = reconciler.proposals(statement, account)[entry.entryNumber - 1]
        return proposal is ReconciliationProposal.Match && proposal.transfer.id == transfer.id
    }
}
