package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.DomainError

sealed interface BicError : DomainError {
    data object Empty : BicError {
        override val message = "The BIC is empty"
    }

    data class InvalidCharacters(
        val characters: Set<Char>,
    ) : BicError {
        override val message = "A BIC has only letters and digits, not ${characters.joinToString(" ") { "'$it'" }}"
    }

    data class WrongLength(
        val actual: Int,
    ) : BicError {
        override val message = "A BIC has 8 or 11 characters, not $actual"
    }

    data class InvalidCountryCode(
        val code: String,
    ) : BicError {
        override val message = "The fifth and sixth characters of a BIC are a country code, not '$code'"
    }
}
