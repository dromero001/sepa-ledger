package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.success

/**
 * The Latin character set that every bank in SEPA must support (EPC217-08, "SEPA Requirements for an Extended
 * Character Set"). Text outside it may be rejected or garbled on its way, so the ledger refuses it up front.
 */
internal object SepaCharacterSet {
    private val symbols = "/-?:().,'+ ".toSet()

    operator fun contains(character: Char): Boolean =
        character in 'a'..'z' || character in 'A'..'Z' || character in '0'..'9' || character in symbols
}

/** Validates free text: trimmed, not blank, at most [maxLength] characters, all in the SEPA character set. */
internal fun sepaText(
    subject: String,
    text: String,
    maxLength: Int,
): Outcome<TextError, String> {
    val trimmed = text.trim()
    val unsupported = trimmed.filterNot { it in SepaCharacterSet }.toSet()
    return when {
        trimmed.isEmpty() -> failure(TextError.Blank(subject))
        trimmed.length > maxLength -> failure(TextError.TooLong(subject, maxLength, trimmed.length))
        unsupported.isNotEmpty() -> failure(TextError.UnsupportedCharacters(subject, unsupported))
        else -> success(trimmed)
    }
}

/** Validates a reference such as an end-to-end id: SEPA text that, per the EPC rulebooks, uses '/' only inside. */
internal fun sepaIdentifier(
    subject: String,
    text: String,
    maxLength: Int,
): Outcome<TextError, String> =
    sepaText(subject, text, maxLength).flatMap { identifier ->
        if (identifier.startsWith('/') || identifier.endsWith('/') || "//" in identifier) {
            failure(TextError.MisplacedSlash(subject))
        } else {
            success(identifier)
        }
    }
