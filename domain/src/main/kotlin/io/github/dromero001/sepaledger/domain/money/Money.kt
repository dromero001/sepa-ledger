package io.github.dromero001.sepaledger.domain.money

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success
import java.math.BigDecimal
import java.util.Currency

/**
 * An amount of money in one currency, always held with the currency's scale (two decimals for EUR).
 *
 * Amounts are [BigDecimal] and never floating-point numbers. Nothing is rounded: an amount with more decimals than its
 * currency allows is rejected, because silently rounding a payment amount is a bug.
 */
class Money private constructor(
    val amount: BigDecimal,
    val currency: Currency,
) {
    val isZero: Boolean get() = amount.signum() == 0
    val isPositive: Boolean get() = amount.signum() > 0
    val isNegative: Boolean get() = amount.signum() < 0

    infix fun plus(other: Money): Outcome<MoneyError.CurrencyMismatch, Money> =
        sameCurrencyAs(other) { Money(amount + other.amount, currency) }

    infix fun minus(other: Money): Outcome<MoneyError.CurrencyMismatch, Money> =
        sameCurrencyAs(other) { Money(amount - other.amount, currency) }

    /** Addition for callers that have already made sure both amounts are in the same currency. */
    internal fun plusSameCurrency(other: Money): Money {
        require(currency == other.currency) { "Cannot add $other to $this" }
        return Money(amount + other.amount, currency)
    }

    operator fun unaryMinus(): Money = Money(amount.negate(), currency)

    /** The amount in the currency's minor units (cents for EUR), which is how it is stored. */
    fun toMinorUnits(): Long = amount.movePointRight(currency.defaultFractionDigits).longValueExact()

    private inline fun sameCurrencyAs(
        other: Money,
        result: () -> Money,
    ): Outcome<MoneyError.CurrencyMismatch, Money> =
        if (currency == other.currency) {
            success(result())
        } else {
            failure(MoneyError.CurrencyMismatch(currency, other.currency))
        }

    override fun equals(other: Any?): Boolean = other is Money && amount == other.amount && currency == other.currency

    override fun hashCode(): Int = 31 * amount.hashCode() + currency.hashCode()

    override fun toString(): String = "${amount.toPlainString()} ${currency.currencyCode}"

    companion object {
        private val plainDecimal = Regex("""-?\d+(\.\d+)?""")

        fun zero(currency: Currency): Money = Money(BigDecimal.ZERO.setScale(currency.defaultFractionDigits), currency)

        fun ofMinorUnits(
            minorUnits: Long,
            currency: Currency,
        ): Money = Money(BigDecimal.valueOf(minorUnits, currency.defaultFractionDigits), currency)

        fun of(
            amount: BigDecimal,
            currency: Currency,
        ): Outcome<MoneyError, Money> {
            val scale = currency.defaultFractionDigits
            return when {
                scale < 0 -> failure(MoneyError.UnsupportedCurrency(currency))
                amount.stripTrailingZeros().scale() > scale -> failure(MoneyError.TooManyDecimals(currency, amount))
                else -> success(Money(amount.setScale(scale), currency))
            }
        }

        /** Parses a plain decimal such as `1250.75` or `-3`; no grouping separators, exponents or decimal commas. */
        fun parse(
            text: String,
            currency: Currency,
        ): Outcome<MoneyError, Money> =
            if (plainDecimal.matches(text)) {
                of(BigDecimal(text), currency)
            } else {
                failure(MoneyError.NotADecimalNumber(text))
            }
    }
}
