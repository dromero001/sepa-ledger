package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.sepa.sepaText
import io.github.dromero001.sepaledger.domain.success

/**
 * A structured postal address, as the EPC rulebooks require it since November 2025: at least the town and the country,
 * with the lengths of the ISO 20022 PostalAddress24 elements.
 */
@ConsistentCopyVisibility
data class PostalAddress private constructor(
    val streetName: String?,
    val buildingNumber: String?,
    val postCode: String?,
    val townName: String,
    /** ISO 3166 alpha-2 country code. */
    val country: String,
) {
    companion object {
        private const val STREET_NAME_LENGTH = 70
        private const val BUILDING_NUMBER_LENGTH = 16
        private const val POST_CODE_LENGTH = 16
        private const val TOWN_NAME_LENGTH = 35

        fun of(
            streetName: String? = null,
            buildingNumber: String? = null,
            postCode: String? = null,
            townName: String,
            country: String,
        ): Outcome<PostalAddressError, PostalAddress> {
            val street = optional("Street name", streetName, STREET_NAME_LENGTH).getOrElse { return failure(it) }
            val building =
                optional("Building number", buildingNumber, BUILDING_NUMBER_LENGTH).getOrElse { return failure(it) }
            val post = optional("Post code", postCode, POST_CODE_LENGTH).getOrElse { return failure(it) }
            val town = required("Town name", townName, TOWN_NAME_LENGTH).getOrElse { return failure(it) }
            val countryCode = country.trim().uppercase()
            if (!countryCode.isCountryCode()) return failure(PostalAddressError.InvalidCountryCode(countryCode))
            return success(PostalAddress(street, building, post, town, countryCode))
        }

        private fun required(
            subject: String,
            text: String,
            maxLength: Int,
        ): Outcome<PostalAddressError, String> =
            when (val outcome = sepaText(subject, text, maxLength)) {
                is Outcome.Success -> outcome
                is Outcome.Failure -> failure(PostalAddressError.InvalidText(outcome.error))
            }

        private fun optional(
            subject: String,
            text: String?,
            maxLength: Int,
        ): Outcome<PostalAddressError, String?> =
            if (text.isNullOrBlank()) success(null) else required(subject, text, maxLength)
    }
}

sealed interface PostalAddressError : DomainError {
    data class InvalidText(
        val cause: TextError,
    ) : PostalAddressError {
        override val message = cause.message
    }

    data class InvalidCountryCode(
        val code: String,
    ) : PostalAddressError {
        override val message = "The country of an address is a two-letter ISO code, such as ES, not '$code'"
    }
}
