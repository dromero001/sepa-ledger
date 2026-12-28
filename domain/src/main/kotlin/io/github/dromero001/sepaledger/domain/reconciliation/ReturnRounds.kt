package io.github.dromero001.sepaledger.domain.reconciliation

import io.github.dromero001.sepaledger.domain.getOrNull
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadyReturned
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Mismatch
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.ReturnToRecord
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Unmatched
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus

/**
 * Matches the entries that give money back (credits with `RtrInf`) against our settled [transfers], oldest first, in
 * the same rounds as the payments: first the returns already recorded from this entry, or from the same booking in
 * another statement; then the settled transfers that agree; last, what is left disagrees or is unmatched. Each
 * transfer is returned by one entry at most.
 */
internal class ReturnRounds(
    private val statement: BankStatement,
    private val transfers: List<Transfer>,
    private val history: TransferHistory,
) {
    private val proposals = mutableMapOf<Int, ReconciliationProposal>()
    private val taken = mutableSetOf<TransferId>()
    private val returns =
        statement.entries.withIndex().filter { (_, entry) ->
            entry.booked && !entry.reversal && entry.direction == EntryDirection.CREDIT && entry.returned != null &&
                entry.endToEndId != null && entry.endToEndId != EndToEndId.NOT_PROVIDED.value
        }

    /** One proposal for each entry that is a return, by its position in the statement. */
    fun proposals(): Map<Int, ReconciliationProposal> {
        round { index, _, transfer -> history.returnedFrom[transfer.id] == BankEntryReference(statement.id, index + 1) }
        round { _, entry, transfer -> isTheSameBooking(entry, transfer) }
        round { _, entry, transfer ->
            differences(entry, transfer).isEmpty() &&
                transfer.status == TransferStatus.SETTLED
        }
        round { _, entry, transfer -> differences(entry, transfer).isEmpty() }
        returns.filter { it.index !in proposals }.forEach { (index, entry) -> proposals[index] = leftOver(entry) }
        return proposals
    }

    private fun round(matches: (Int, BankEntry, Transfer) -> Boolean) =
        returns.filter { it.index !in proposals }.forEach { (index, entry) ->
            candidates(entry).firstOrNull { it.id !in taken && matches(index, entry, it) }?.let { transfer ->
                taken += transfer.id
                proposals[index] =
                    if (transfer.status == TransferStatus.RETURNED) {
                        AlreadyReturned(entry, transfer)
                    } else {
                        ReturnToRecord(entry, transfer, reasonOf(entry))
                    }
            }
        }

    private fun candidates(entry: BankEntry) = transfers.filter { it.details.endToEndId.value == entry.endToEndId }

    private fun isTheSameBooking(
        entry: BankEntry,
        transfer: Transfer,
    ) = entry.servicerReference != null &&
        history.returnReferences[transfer.id] == entry.servicerReference &&
        history.returnedFrom[transfer.id]?.statementId != statement.id &&
        transfer.details.amount == entry.amount

    private fun leftOver(entry: BankEntry): ReconciliationProposal {
        val candidates = candidates(entry)
        val free = candidates.firstOrNull { it.id !in taken }
        return when {
            candidates.isEmpty() -> Unmatched(entry, UnmatchedReason.NO_TRANSFER)
            free == null -> Unmatched(entry, UnmatchedReason.ALREADY_MATCHED)
            else -> Mismatch(entry, free, differences(entry, free))
        }
    }

    private fun differences(
        entry: BankEntry,
        transfer: Transfer,
    ): List<Difference> =
        buildList {
            val amount = transfer.details.amount
            if (entry.amount != amount) add(Difference.Amount(entry.amount, amount))
            val booked = entry.bookingDate
            val sent = history.sentOn[transfer.id]
            if (booked == null) add(Difference.NoBookingDate)
            if (booked != null && sent != null && booked < sent) add(Difference.BookedBeforeSent(booked, sent))
            if (!transfer.status.wasSettled) add(Difference.NotSettled(transfer.status))
            history.returnedFrom[transfer.id]?.let { add(Difference.ReturnedFromAnotherEntry(it)) }
        }

    private fun reasonOf(entry: BankEntry): RejectReason? =
        entry.returned?.reasonCode?.let { RejectReason.fromCode(it).getOrNull() }
}
