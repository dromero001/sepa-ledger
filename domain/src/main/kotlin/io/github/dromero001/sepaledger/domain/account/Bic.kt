package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success

/**
 * A Business Identifier Code (ISO 9362) identifying a bank: institution code, country code, location code and an
 * optional branch code. The format follows the `BICFIDec2014Identifier` type of ISO 20022 messages.
 */
@ConsistentCopyVisibility
data class Bic private constructor(
    val value: String,
) {
    val institutionCode: String get() = value.substring(0, COUNTRY_START)
    val countryCode: String get() = value.substring(COUNTRY_START, LOCATION_START)
    val locationCode: String get() = value.substring(LOCATION_START, BRANCH_START)
    val branchCode: String? get() = value.substring(BRANCH_START).ifEmpty { null }

    override fun toString(): String = value

    companion object {
        private const val COUNTRY_START = 4
        private const val LOCATION_START = 6
        private const val BRANCH_START = 8
        private val validLengths = setOf(8, 11)

        fun parse(text: String): Outcome<BicError, Bic> {
            val compact = text.filterNot { it.isWhitespace() }
            // Checked before upper-casing, which would turn 'ß' into "SS" and change the length.
            val invalidCharacters = compact.filterNot { it.isAsciiLetterOrDigit() }.toSet()
            val bic = compact.uppercase()
            val countryCode = bic.drop(COUNTRY_START).take(2)
            return when {
                bic.isEmpty() -> failure(BicError.Empty)
                invalidCharacters.isNotEmpty() -> failure(BicError.InvalidCharacters(invalidCharacters))
                bic.length !in validLengths -> failure(BicError.WrongLength(bic.length))
                !countryCode.isCountryCode() -> failure(BicError.InvalidCountryCode(countryCode))
                else -> success(Bic(bic))
            }
        }
    }
}
