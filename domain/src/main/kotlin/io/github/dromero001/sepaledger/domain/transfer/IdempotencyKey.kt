package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success

/**
 * The key a client sends with a request to create a transfer. Sending the same key again returns the transfer created
 * the first time instead of creating a second one, so retrying after a timeout never pays twice.
 */
@ConsistentCopyVisibility
data class IdempotencyKey private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 100
        private val visibleAscii = '!'..'~'

        fun parse(text: String): Outcome<IdempotencyKeyError, IdempotencyKey> =
            when {
                text.isEmpty() -> failure(IdempotencyKeyError.Blank)
                text.length > MAX_LENGTH -> failure(IdempotencyKeyError.TooLong(text.length))
                !text.all { it in visibleAscii } -> failure(IdempotencyKeyError.InvalidCharacters)
                else -> success(IdempotencyKey(text))
            }
    }
}

sealed interface IdempotencyKeyError : DomainError {
    data object Blank : IdempotencyKeyError {
        override val message = "The idempotency key is empty"
    }

    data class TooLong(
        val length: Int,
    ) : IdempotencyKeyError {
        override val message = "The idempotency key has $length characters; the maximum is ${IdempotencyKey.MAX_LENGTH}"
    }

    data object InvalidCharacters : IdempotencyKeyError {
        override val message = "The idempotency key can only contain visible ASCII characters, without spaces"
    }
}
