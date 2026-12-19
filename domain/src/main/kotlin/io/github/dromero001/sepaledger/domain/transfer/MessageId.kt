package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.sepa.sepaIdentifier

/** The identifier of a pain.001 message (its Group Header MsgId), unique for every file sent to the bank. */
@ConsistentCopyVisibility
data class MessageId private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 35

        fun parse(text: String): Outcome<TextError, MessageId> =
            sepaIdentifier("Message id", text, MAX_LENGTH).map(::MessageId)
    }
}
