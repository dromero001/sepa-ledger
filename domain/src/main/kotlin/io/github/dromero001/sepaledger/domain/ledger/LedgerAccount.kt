package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.account.AccountId

/**
 * An account of the double-entry ledger. A posting with a positive amount is a debit and a negative one a credit, so
 * an own account's balance (an asset for us) is simply the sum of its postings.
 */
sealed interface LedgerAccount {
    /** The ledger side of one of our own bank accounts. */
    data class Own(
        val accountId: AccountId,
    ) : LedgerAccount

    /** The accounts the ledger itself needs so that every movement has a counterpart. */
    enum class Internal(
        val description: String,
    ) : LedgerAccount {
        OPENING_BALANCE_EQUITY("The other side of the opening balances of our accounts"),
        SEPA_CLEARING("Funds reserved for outgoing transfers that have not settled yet"),
        EXTERNAL("Funds that have left our books for the counterparties' banks"),
    }
}
