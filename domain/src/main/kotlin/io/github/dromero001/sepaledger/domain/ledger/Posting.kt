package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.money.Money

/** One line of a journal entry: a debit (positive amount) or a credit (negative amount) to one ledger account. */
data class Posting(
    val account: LedgerAccount,
    val amount: Money,
)
