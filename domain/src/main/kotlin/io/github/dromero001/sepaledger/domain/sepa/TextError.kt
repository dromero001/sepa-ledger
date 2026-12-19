package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.DomainError

/** Why a piece of free text (a name, a reference, remittance information) cannot travel in a SEPA message. */
sealed interface TextError : DomainError {
    /** What the text is, as it reads at the start of a sentence: "Remittance information", "Name"... */
    val subject: String

    data class Blank(
        override val subject: String,
    ) : TextError {
        override val message = "$subject is empty"
    }

    data class TooLong(
        override val subject: String,
        val maxLength: Int,
        val actualLength: Int,
    ) : TextError {
        override val message = "$subject has $actualLength characters; the maximum is $maxLength"
    }

    data class UnsupportedCharacters(
        override val subject: String,
        val characters: Set<Char>,
    ) : TextError {
        override val message =
            "$subject can only use the SEPA character set " +
                "(letters a-z and A-Z, digits and / - ? : ( ) . , ' + space), " +
                "not ${characters.joinToString(" ") { "'$it'" }}"
    }

    data class MisplacedSlash(
        override val subject: String,
    ) : TextError {
        override val message = "$subject cannot start or end with '/' or contain '//'"
    }
}
