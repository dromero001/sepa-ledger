package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.map

/** The payer's reference for a transfer, passed unchanged along the whole chain up to the creditor. */
@ConsistentCopyVisibility
data class EndToEndId private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 35

        /** The value SEPA prescribes when the payer gives no reference. */
        val NOT_PROVIDED = EndToEndId("NOTPROVIDED")

        fun parse(text: String): Outcome<TextError, EndToEndId> =
            sepaIdentifier("End-to-end id", text, MAX_LENGTH).map(::EndToEndId)
    }
}
