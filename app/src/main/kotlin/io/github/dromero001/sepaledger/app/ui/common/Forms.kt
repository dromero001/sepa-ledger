package io.github.dromero001.sepaledger.app.ui.common

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.PostalAddressError
import io.github.dromero001.sepaledger.domain.success

/**
 * The message to show under a field, straight from the domain's validation: nothing while the field is empty and the
 * form has not been sent yet, so the user is not scolded before typing.
 */
fun fieldError(
    text: String,
    outcome: Outcome<DomainError, *>,
    submitted: Boolean,
): String? =
    when {
        text.isBlank() && !submitted -> null
        outcome is Outcome.Failure -> outcome.error.message
        else -> null
    }

/** Parses an optional field: blank means absent. */
fun <E, T> optional(
    text: String,
    parse: (String) -> Outcome<E, T>,
): Outcome<E, T?> = if (text.isBlank()) success(null) else parse(text)

/** The postal address fields of a form; all blank means no address. */
data class AddressForm(
    val streetName: String = "",
    val buildingNumber: String = "",
    val postCode: String = "",
    val townName: String = "",
    val country: String = "",
) {
    val isBlank: Boolean get() = listOf(streetName, buildingNumber, postCode, townName, country).all { it.isBlank() }

    fun parse(): Outcome<PostalAddressError, PostalAddress?> =
        if (isBlank) {
            success(null)
        } else {
            PostalAddress.of(streetName, buildingNumber, postCode, townName, country)
        }
}
