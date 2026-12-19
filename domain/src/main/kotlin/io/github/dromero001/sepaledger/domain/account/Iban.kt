package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success

/**
 * An International Bank Account Number (ISO 13616) from a SEPA country, held in its electronic format: upper case,
 * without spaces. It can only be obtained through [parse], so every instance has the right length for its country
 * and valid check digits (ISO 7064 MOD 97-10).
 */
@ConsistentCopyVisibility
data class Iban private constructor(
    val value: String,
) {
    val countryCode: String get() = value.substring(0, 2)

    /** Whether the account's bank is in the European Economic Area, which decides whether addresses are required. */
    val isInEea: Boolean get() = countryCode in eeaCountries

    /** The paper format, in groups of four characters: `DE89 3704 0044 0532 0130 00`. */
    fun formatted(): String = value.chunked(GROUP_SIZE).joinToString(" ")

    override fun toString(): String = value

    companion object {
        private const val GROUP_SIZE = 4
        private const val CHECK_DIGITS_END = 4
        private const val MOD_97 = 97
        private const val DECIMAL = 10

        fun parse(text: String): Outcome<IbanError, Iban> {
            val compact = text.filterNot { it.isWhitespace() }
            // Checked before upper-casing, which would turn 'ß' into "SS" and change the length.
            val invalidCharacters = compact.filterNot { it.isAsciiLetterOrDigit() }.toSet()
            val iban = compact.uppercase()
            val length = iban.length
            val countryCode = iban.take(2)
            val checkDigits = iban.drop(2).take(2)
            val expectedLength = sepaIbanLengths[countryCode]
            return when {
                iban.isEmpty() -> failure(IbanError.Empty)
                invalidCharacters.isNotEmpty() -> failure(IbanError.InvalidCharacters(invalidCharacters))
                !countryCode.isCountryCode() -> failure(IbanError.InvalidCountryCode(countryCode))
                expectedLength == null -> failure(IbanError.CountryNotInSepa(countryCode))
                length != expectedLength -> failure(IbanError.WrongLength(countryCode, expectedLength, length))
                !checkDigits.all { it.isDigit() } -> failure(IbanError.InvalidCheckDigits(checkDigits))
                mod97(iban) != 1 -> failure(IbanError.ChecksumMismatch)
                else -> success(Iban(iban))
            }
        }

        /**
         * ISO 7064 MOD 97-10 over the IBAN with its first four characters moved to the end and every letter replaced
         * by two digits (A = 10 ... Z = 35); computed digit by digit so that no big integer is needed.
         */
        private fun mod97(iban: String): Int =
            (iban.substring(CHECK_DIGITS_END) + iban.substring(0, CHECK_DIGITS_END))
                .flatMap { Character.getNumericValue(it).toString().toList() }
                .fold(0) { remainder, digit -> (remainder * DECIMAL + digit.digitToInt()) % MOD_97 }
    }
}
