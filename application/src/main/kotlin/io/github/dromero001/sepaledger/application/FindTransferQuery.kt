package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferId

/** A transfer with its parties and the journal entries it has booked (reservation, settlement, reversal). */
data class TransferWithEntries(
    val overview: TransferOverview,
    /** Oldest first; empty for a draft, which moves no money. */
    val entries: List<JournalEntry>,
)

/** Finds one transfer by its id, with the journal entries it booked. */
class FindTransferQuery(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
) {
    fun execute(id: TransferId): Outcome<TransferNotFound, TransferWithEntries> =
        transactions.inTransaction {
            val transfer = transfers.findById(id) ?: return@inTransaction failure(TransferNotFound(id))
            val debtor = checkNotNull(accounts.findById(transfer.details.debtorAccountId)) { "Unknown debtor" }
            val creditor = checkNotNull(counterparties.findById(transfer.details.creditorId)) { "Unknown creditor" }
            success(TransferWithEntries(TransferOverview(transfer, debtor, creditor), ledger.entriesFor(id)))
        }
}
