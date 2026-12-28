package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome

/**
 * The language model behind the assistant: a cloud API or a local server, whichever the user configured, or none.
 * It receives only the text a use case chooses to send and returns only text; it never sees the ledger and cannot
 * change anything. What it returns is a suggestion, which the use cases validate like any other input.
 */
interface LanguageModel {
    /** Asks for an answer in plain text. */
    fun answer(prompt: Prompt): Outcome<ModelError, String>

    /**
     * Asks for the named [fields], each a piece of text. The answer is read strictly: anything but an object whose
     * values are texts is a [ModelError.MalformedAnswer]. A field the model left out or set to null is not in the map.
     */
    fun fill(
        prompt: Prompt,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>>
}

/** What is sent to the model: the [instructions] (the system prompt) and the [input] they apply to. */
data class Prompt(
    val instructions: String,
    val input: String,
)

/** Why the model gave no usable answer. None of these is a bug: providers time out, refuse keys and limit requests. */
sealed interface ModelError : DomainError {
    data object NotConfigured : ModelError {
        override val message = "No assistant is configured: choose a provider in the assistant settings"
    }

    data class Unreachable(
        val detail: String,
    ) : ModelError {
        override val message = "The assistant could not be reached: $detail"
        override val auditMessage = "The assistant could not be reached"
    }

    data class TimedOut(
        val seconds: Long,
    ) : ModelError {
        override val message = "The assistant did not answer within $seconds seconds"
    }

    data object Unauthorized : ModelError {
        override val message = "The provider refused the API key: check it in the assistant settings"
    }

    data class RateLimited(
        /** How long the provider asked to wait, when it said. */
        val retryAfterSeconds: Long?,
    ) : ModelError {
        override val message =
            "The provider is limiting requests: try again " +
                (retryAfterSeconds?.let { "in $it seconds" } ?: "later")
    }

    data class ProviderFailed(
        val status: Int,
        val detail: String,
    ) : ModelError {
        override val message = "The provider answered with HTTP $status: $detail"

        /** Without the provider's own words, which can repeat the request: the invoice, or even the key. */
        override val auditMessage = "The provider answered with HTTP $status"
    }

    data class MalformedAnswer(
        val detail: String,
    ) : ModelError {
        override val message = "The assistant's answer could not be read: $detail"
        override val auditMessage = "The assistant's answer could not be read"
    }
}
