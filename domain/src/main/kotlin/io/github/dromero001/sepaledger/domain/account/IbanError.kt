package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.DomainError

sealed interface IbanError : DomainError {
    data object Empty : IbanError {
        override val message = "The IBAN is empty"
    }

    data class InvalidCharacters(
        val characters: Set<Char>,
    ) : IbanError {
        override val message = "An IBAN has only letters and digits, not ${characters.joinToString(" ") { "'$it'" }}"
    }

    data class InvalidCountryCode(
        val code: String,
    ) : IbanError {
        override val message = "An IBAN starts with a two-letter country code, not '$code'"
    }

    data class CountryNotInSepa(
        val countryCode: String,
    ) : IbanError {
        override val message = "$countryCode is not a SEPA country"
    }

    data class WrongLength(
        val countryCode: String,
        val expected: Int,
        val actual: Int,
    ) : IbanError {
        override val message = "An IBAN from $countryCode has $expected characters, not $actual"
    }

    data class InvalidCheckDigits(
        val checkDigits: String,
    ) : IbanError {
        override val message = "The check digits (third and fourth characters) must be two digits, not '$checkDigits'"
    }

    data object ChecksumMismatch : IbanError {
        override val message = "The check digits do not match: there is a typo in the IBAN"
    }
}
