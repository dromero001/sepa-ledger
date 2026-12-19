package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.map

/** Unstructured remittance information: the free text the creditor sees, such as an invoice number. */
@ConsistentCopyVisibility
data class RemittanceInformation private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 140

        fun parse(text: String): Outcome<TextError, RemittanceInformation> =
            sepaText("Remittance information", text, MAX_LENGTH).map(::RemittanceInformation)
    }
}
