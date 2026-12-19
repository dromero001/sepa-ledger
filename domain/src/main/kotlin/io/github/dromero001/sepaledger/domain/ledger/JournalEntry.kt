package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.mapError
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.MoneyError
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Instant
import java.util.UUID

@JvmInline
value class JournalEntryId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

/**
 * A balanced set of postings booked together: the only way money moves in the ledger.
 *
 * An entry whose postings do not sum to zero cannot exist, because the only ways to obtain one are [create] and
 * [move], which check it. Entries are never changed or deleted: a mistake is corrected with a [reversal].
 */
@ConsistentCopyVisibility
data class JournalEntry private constructor(
    val id: JournalEntryId,
    val bookedAt: Instant,
    val description: String,
    val postings: List<Posting>,
    /** The transfer that caused this entry, if any. */
    val transferId: TransferId?,
    /** The entry this one reverses, if it is a reversal. */
    val reverses: JournalEntryId?,
) {
    /** A new entry with every posting negated, which cancels this one out while keeping both on record. */
    fun reversal(
        id: JournalEntryId,
        bookedAt: Instant,
        description: String,
    ): JournalEntry =
        JournalEntry(
            id = id,
            bookedAt = bookedAt,
            description = description,
            postings = postings.map { it.copy(amount = -it.amount) },
            transferId = transferId,
            reverses = this.id,
        )

    companion object {
        private const val MIN_POSTINGS = 2

        fun create(
            id: JournalEntryId,
            bookedAt: Instant,
            description: String,
            postings: List<Posting>,
            transferId: TransferId? = null,
            reverses: JournalEntryId? = null,
        ): Outcome<JournalEntryError, JournalEntry> {
            val zeroPosting = postings.firstOrNull { it.amount.isZero }
            return when {
                postings.size < MIN_POSTINGS -> failure(JournalEntryError.TooFewPostings(postings.size))
                zeroPosting != null -> failure(JournalEntryError.ZeroPosting(zeroPosting.account))
                else -> balanced(postings) { JournalEntry(id, bookedAt, description, it, transferId, reverses) }
            }
        }

        /** An entry of two postings that takes [amount] out of [from] and puts it into [to]. */
        fun move(
            id: JournalEntryId,
            bookedAt: Instant,
            description: String,
            from: LedgerAccount,
            to: LedgerAccount,
            amount: Money,
            transferId: TransferId? = null,
        ): Outcome<JournalEntryError, JournalEntry> =
            if (amount.isPositive) {
                create(id, bookedAt, description, listOf(Posting(from, -amount), Posting(to, amount)), transferId)
            } else {
                failure(JournalEntryError.AmountNotPositive(amount))
            }

        private fun balanced(
            postings: List<Posting>,
            entry: (List<Posting>) -> JournalEntry,
        ): Outcome<JournalEntryError, JournalEntry> {
            val total: Outcome<JournalEntryError, Money> =
                totalOf(postings).mapError { JournalEntryError.MixedCurrencies }
            return total.flatMap { sum ->
                if (sum.isZero) success(entry(postings.toList())) else failure(JournalEntryError.Unbalanced(sum))
            }
        }

        private fun totalOf(postings: List<Posting>): Outcome<MoneyError.CurrencyMismatch, Money> {
            val currency = postings.first().amount.currency
            val zero: Outcome<MoneyError.CurrencyMismatch, Money> = success(Money.zero(currency))
            return postings.fold(zero) { total, posting -> total.flatMap { it plus posting.amount } }
        }
    }
}
