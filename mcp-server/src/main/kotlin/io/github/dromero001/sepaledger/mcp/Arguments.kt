package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Why the arguments of a tool call cannot be used. Nothing is guessed: the client is told and can try again. */
sealed interface ArgumentError : DomainError {
    data class UnknownArgument(
        val argument: String,
    ) : ArgumentError {
        override val message = "There is no argument '$argument'"
    }

    data class MissingArgument(
        val argument: String,
    ) : ArgumentError {
        override val message = "The argument '$argument' is required"
    }

    data class WrongArgumentType(
        val argument: String,
        val expected: String,
    ) : ArgumentError {
        override val message = "The argument '$argument' must be $expected"
    }

    data class InvalidArgument(
        val argument: String,
        val reason: String,
    ) : ArgumentError {
        override val message = "Invalid $argument: $reason"
    }
}

/**
 * The arguments of one tool call, read through the domain's own parsers. The first problem stops the reading and
 * becomes the tool's error.
 */
class Arguments private constructor(
    private val values: JsonObject,
) {
    /** A required text argument. */
    fun text(name: String): String = optionalText(name) ?: stop(ArgumentError.MissingArgument(name))

    /** A text argument that may be absent, null or blank. */
    fun optionalText(name: String): String? =
        when (val value = values[name]) {
            null, JsonNull -> null
            is JsonPrimitive if value.isString -> value.content.takeIf { it.isNotBlank() }
            else -> stop(ArgumentError.WrongArgumentType(name, "a string"))
        }

    /** A whole number in [range], or [default] when absent. */
    fun integer(
        name: String,
        default: Int,
        range: IntRange,
    ): Int {
        val value = values[name]
        if (value == null || value == JsonNull) return default
        val number =
            (value as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()
                ?: stop(ArgumentError.WrongArgumentType(name, "a whole number"))
        return number.takeIf { it in range }
            ?: stop(ArgumentError.InvalidArgument(name, "$number is not between ${range.first} and ${range.last}"))
    }

    /** A required text argument, parsed by [parse]; its error becomes the reason the argument is invalid. */
    fun <T> parsed(
        name: String,
        parse: (String) -> Outcome<DomainError, T>,
    ): T = parse(text(name)).orStop(name)

    /** An optional text argument, parsed by [parse] when present. */
    fun <T> optionalParsed(
        name: String,
        parse: (String) -> Outcome<DomainError, T>,
    ): T? = optionalText(name)?.let { parse(it).orStop(name) }

    private fun <T> Outcome<DomainError, T>.orStop(name: String): T =
        getOrElse { stop(ArgumentError.InvalidArgument(name, it.message)) }

    private fun stop(error: ArgumentError): Nothing = throw ArgumentProblem(error)

    /** Thrown only to stop reading the arguments at the first problem; it never leaves [read]. */
    private class ArgumentProblem(
        val error: ArgumentError,
    ) : RuntimeException(null, null, false, false)

    companion object {
        /** Reads [values] for a tool with [parameters] and runs [block] with them, unless an argument is unknown. */
        fun <T> read(
            values: JsonObject,
            parameters: List<Parameter>,
            block: Arguments.() -> Outcome<DomainError, T>,
        ): Outcome<DomainError, T> {
            val unknown = values.keys.firstOrNull { key -> parameters.none { it.name == key } }
            if (unknown != null) return failure(ArgumentError.UnknownArgument(unknown))
            return try {
                Arguments(values).block()
            } catch (problem: ArgumentProblem) {
                failure(problem.error)
            }
        }
    }
}
