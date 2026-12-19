package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.sepa.sepaText

/** The name of an account holder, as it travels in a SEPA message (Debtor or Creditor name). */
@ConsistentCopyVisibility
data class PartyName private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        /** ISO 20022 allows 140 characters, but the SEPA rulebook limits names to 70. */
        const val MAX_LENGTH = 70

        fun parse(text: String): Outcome<TextError, PartyName> = sepaText("Name", text, MAX_LENGTH).map(::PartyName)
    }
}
