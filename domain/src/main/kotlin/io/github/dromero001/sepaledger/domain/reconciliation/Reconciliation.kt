package io.github.dromero001.sepaledger.domain.reconciliation

import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadySettled
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Match
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Mismatch
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Unmatched
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import java.time.LocalDate

/** What reconciliation proposes for one bank entry. It only proposes: settling is a person's decision. */
sealed interface ReconciliationProposal {
    val entry: BankEntry

    /** The entry is the execution of a sent transfer, which can be settled. */
    data class Match(
        override val entry: BankEntry,
        val transfer: Transfer,
    ) : ReconciliationProposal

    /** The entry is the execution of a transfer that has already been settled: nothing to do. */
    data class AlreadySettled(
        override val entry: BankEntry,
        val transfer: Transfer,
    ) : ReconciliationProposal

    /** A transfer has the entry's end-to-end id, but they disagree: a person must look. */
    data class Mismatch(
        override val entry: BankEntry,
        val transfer: Transfer,
        val differences: List<Difference>,
    ) : ReconciliationProposal

    /** No transfer of ours explains the entry, for the [reason] given. */
    data class Unmatched(
        override val entry: BankEntry,
        val reason: UnmatchedReason,
    ) : ReconciliationProposal
}

/** How a bank entry and the transfer with its end-to-end id disagree. */
sealed interface Difference {
    val description: String

    /** A different amount or currency. */
    data class Amount(
        val booked: Money,
        val transfer: Money,
    ) : Difference {
        override val description = "The bank booked $booked; the transfer is for $transfer"
    }

    data class CreditorAccount(
        val booked: String,
        val transfer: Iban,
    ) : Difference {
        override val description = "The bank paid account $booked; the transfer is to ${transfer.formatted()}"
    }

    data class BookedBeforeExecutionDate(
        val booked: LocalDate,
        val requested: LocalDate,
    ) : Difference {
        override val description = "Booked on $booked, before the requested execution date $requested"
    }

    data class NotSent(
        val status: TransferStatus,
    ) : Difference {
        override val description = "The transfer is $status: it was never sent to the bank"
    }

    data object NoBookingDate : Difference {
        override val description = "The bank gave neither a booking date nor a value date"
    }

    data class SettledFromAnotherEntry(
        val reference: BankEntryReference,
    ) : Difference {
        override val description = "The transfer was already settled from $reference: the bank may have paid it twice"
    }

    data class Rejected(
        val reason: RejectReason,
    ) : Difference {
        override val description = "The transfer was rejected (${reason.code}), yet the bank booked it"
    }
}

/** Why a bank entry matches no transfer. */
enum class UnmatchedReason(
    val description: String,
) {
    NOT_BOOKED("Not booked yet"),
    CREDIT("Money in: only the transfers we send are reconciled"),
    NO_END_TO_END_ID("No end-to-end id to match"),
    NO_TRANSFER("No transfer of this account has this end-to-end id"),
    ALREADY_MATCHED("Its transfer is already matched by another entry of this statement"),
}

/** Matches the entries of a bank statement against our transfers. */
object Reconciliation {
    /**
     * One proposal for each entry of [statement], in its order, against the [transfers] of [account], the account
     * the statement reports on. [settledFrom] says which bank entry each settled transfer was settled from, when it
     * was settled from one.
     *
     * A transfer is matched by at most one entry, in three rounds, so that the result does not depend on the order of
     * the entries: first each entry gets back the transfer that was settled from it (*already settled*); then, in the
     * statement's order, an entry takes the oldest sent transfer that agrees in every respect (*match*), or else the
     * oldest that was settled by hand and agrees (*already settled*). A transfer settled from another entry is never
     * taken again: booking it a second time is a mismatch, as the bank may have paid twice. Last, every entry left
     * is compared with the oldest transfer with its end-to-end id that no entry took (*mismatch*, which takes
     * nothing), or is *unmatched*.
     */
    fun reconcile(
        statement: BankStatement,
        account: OwnAccount,
        transfers: List<Transfer>,
        counterparties: List<Counterparty>,
        settledFrom: Map<TransferId, BankEntryReference> = emptyMap(),
    ): List<ReconciliationProposal> {
        require(statement.accountIban == account.iban) { "Statement ${statement.id} is not of account ${account.iban}" }
        val ours = transfers.filter { it.details.debtorAccountId == account.id }.sortedBy { it.createdAt }
        val round = Round(statement, ours, counterparties.associate { it.id to it.iban }, settledFrom)
        round.alreadySettledFromTheirEntries()
        round.matches()
        return round.rest()
    }

    private class Round(
        private val statement: BankStatement,
        private val transfers: List<Transfer>,
        private val creditorIbans: Map<CounterpartyId, Iban>,
        private val settledFrom: Map<TransferId, BankEntryReference>,
    ) {
        private val proposals = arrayOfNulls<ReconciliationProposal>(statement.entries.size)
        private val taken = mutableSetOf<TransferId>()

        /** The transfers with the end-to-end id of the entry at [index], or null when it cannot be matched at all. */
        private fun candidates(index: Int): List<Transfer>? {
            val entry = statement.entries[index]
            val endToEndId = entry.endToEndId
            val matchable =
                entry.booked &&
                    entry.direction == EntryDirection.DEBIT &&
                    endToEndId != null &&
                    endToEndId != EndToEndId.NOT_PROVIDED.value
            return if (matchable) transfers.filter { it.details.endToEndId.value == endToEndId } else null
        }

        private fun differences(
            index: Int,
            transfer: Transfer,
        ) = differences(statement.entries[index], transfer, creditorIbans[transfer.details.creditorId])

        private fun take(
            index: Int,
            transfer: Transfer,
            proposal: ReconciliationProposal,
        ) {
            proposals[index] = proposal
            taken += transfer.id
        }

        fun alreadySettledFromTheirEntries() {
            statement.entries.indices.forEach { index ->
                val reference = BankEntryReference(statement.id, index + 1)
                candidates(index)
                    ?.firstOrNull { settledFrom[it.id] == reference && it.status == TransferStatus.SETTLED }
                    ?.let { take(index, it, AlreadySettled(statement.entries[index], it)) }
            }
        }

        fun matches() {
            statement.entries.indices.filter { proposals[it] == null }.forEach { index ->
                val free = candidates(index).orEmpty().filter { it.id !in taken && differences(index, it).isEmpty() }
                val entry = statement.entries[index]
                free.firstOrNull { it.status == TransferStatus.SENT }?.let { take(index, it, Match(entry, it)) }
                    ?: free
                        .firstOrNull { it.status == TransferStatus.SETTLED && it.id !in settledFrom }
                        ?.let { take(index, it, AlreadySettled(entry, it)) }
            }
        }

        fun rest(): List<ReconciliationProposal> =
            statement.entries.mapIndexed { index, entry ->
                proposals[index] ?: leftOver(index, entry)
            }

        private fun leftOver(
            index: Int,
            entry: BankEntry,
        ): ReconciliationProposal {
            val candidates = candidates(index) ?: return Unmatched(entry, unmatchableReason(entry))
            val free = candidates.filter { it.id !in taken }
            return when {
                candidates.isEmpty() -> Unmatched(entry, UnmatchedReason.NO_TRANSFER)
                free.isEmpty() -> Unmatched(entry, UnmatchedReason.ALREADY_MATCHED)
                else -> free.first().let { Mismatch(entry, it, differences(index, it)) }
            }
        }

        private fun unmatchableReason(entry: BankEntry) =
            when {
                !entry.booked -> UnmatchedReason.NOT_BOOKED
                entry.direction == EntryDirection.CREDIT -> UnmatchedReason.CREDIT
                else -> UnmatchedReason.NO_END_TO_END_ID
            }

        /**
         * How [entry] and [transfer] disagree; the creditor's account only counts when the bank reports it. A
         * transfer settled from another entry disagrees by that alone.
         */
        private fun differences(
            entry: BankEntry,
            transfer: Transfer,
            creditorIban: Iban?,
        ): List<Difference> =
            buildList {
                val details = transfer.details
                if (entry.amount != details.amount) add(Difference.Amount(entry.amount, details.amount))
                val reported = entry.creditorAccount
                if (reported != null && creditorIban != null && compact(reported) != creditorIban.value) {
                    add(Difference.CreditorAccount(reported, creditorIban))
                }
                val booked = entry.bookingDate
                when {
                    booked == null -> {
                        add(Difference.NoBookingDate)
                    }

                    booked < details.requestedExecutionDate -> {
                        add(Difference.BookedBeforeExecutionDate(booked, details.requestedExecutionDate))
                    }
                }
                when (transfer.status) {
                    TransferStatus.DRAFT, TransferStatus.SUBMITTED -> {
                        add(Difference.NotSent(transfer.status))
                    }

                    TransferStatus.REJECTED -> {
                        add(Difference.Rejected(checkNotNull(transfer.rejectReason)))
                    }

                    TransferStatus.SETTLED -> {
                        settledFrom[transfer.id]?.let {
                            add(
                                Difference.SettledFromAnotherEntry(it),
                            )
                        }
                    }

                    TransferStatus.SENT -> {}
                }
            }

        private fun compact(account: String) = account.filterNot(Char::isWhitespace).uppercase()
    }
}
