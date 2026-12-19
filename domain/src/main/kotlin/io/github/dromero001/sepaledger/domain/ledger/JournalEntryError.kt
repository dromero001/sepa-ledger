package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.money.Money

sealed interface JournalEntryError : DomainError {
    data class TooFewPostings(
        val count: Int,
    ) : JournalEntryError {
        override val message = "A journal entry needs at least two postings, not $count"
    }

    data class ZeroPosting(
        val account: LedgerAccount,
    ) : JournalEntryError {
        override val message = "A posting of zero to $account moves nothing"
    }

    data object MixedCurrencies : JournalEntryError {
        override val message = "All the postings of a journal entry must be in the same currency"
    }

    data class Unbalanced(
        val total: Money,
    ) : JournalEntryError {
        override val message = "The postings of a journal entry must sum to zero, not to $total"
    }

    data class AmountNotPositive(
        val amount: Money,
    ) : JournalEntryError {
        override val message = "The amount to move must be positive, not $amount"
    }
}
