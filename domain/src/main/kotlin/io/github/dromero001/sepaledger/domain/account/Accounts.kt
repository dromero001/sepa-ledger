package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.money.EUR
import java.util.Currency
import java.util.UUID

@JvmInline
value class AccountId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

@JvmInline
value class CounterpartyId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

/** One of our own bank accounts: the debtor side of the transfers we send. */
data class OwnAccount(
    val id: AccountId,
    val name: PartyName,
    val iban: Iban,
    val bic: Bic,
    /** The account holder's address, required for transfers to banks outside the EEA. */
    val address: PostalAddress? = null,
) {
    /** SEPA credit transfers are in euros, so in v1 every account is. */
    val currency: Currency get() = EUR
}

/** A counterparty we send money to. The BIC is optional: within SEPA the IBAN alone is enough. */
data class Counterparty(
    val id: CounterpartyId,
    val name: PartyName,
    val iban: Iban,
    val bic: Bic?,
    /** The counterparty's address, required for transfers to or from banks outside the EEA. */
    val address: PostalAddress? = null,
)
