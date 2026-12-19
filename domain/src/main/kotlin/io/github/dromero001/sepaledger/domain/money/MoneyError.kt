package io.github.dromero001.sepaledger.domain.money

import io.github.dromero001.sepaledger.domain.DomainError
import java.math.BigDecimal
import java.util.Currency

sealed interface MoneyError : DomainError {
    data class NotADecimalNumber(
        val text: String,
    ) : MoneyError {
        override val message = "'$text' is not an amount: use digits with an optional '.' and decimals, like 1250.75"
    }

    data class TooManyDecimals(
        val currency: Currency,
        val amount: BigDecimal,
    ) : MoneyError {
        override val message =
            "${amount.toPlainString()} has more decimals than ${currency.currencyCode} allows " +
                "(${currency.defaultFractionDigits})"
    }

    data class UnsupportedCurrency(
        val currency: Currency,
    ) : MoneyError {
        override val message = "${currency.currencyCode} has no minor units, so it cannot be used as money here"
    }

    data class CurrencyMismatch(
        val expected: Currency,
        val actual: Currency,
    ) : MoneyError {
        override val message = "Cannot combine ${expected.currencyCode} with ${actual.currencyCode}"
    }
}
