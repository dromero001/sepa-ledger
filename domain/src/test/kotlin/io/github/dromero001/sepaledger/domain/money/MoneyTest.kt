package io.github.dromero001.sepaledger.domain.money

import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Currency

class MoneyTest {
    @Test
    fun `parses a decimal amount in euros`() {
        val money = Money.parse("12.50", EUR).shouldSucceed()

        money.amount shouldBe BigDecimal("12.50")
        money.currency shouldBe EUR
    }

    @Test
    fun `holds the amount with the scale of the currency`() {
        Money.parse("7", EUR).shouldSucceed().amount shouldBe BigDecimal("7.00")
        Money.parse("12.5", EUR).shouldSucceed().amount shouldBe BigDecimal("12.50")
        Money.parse("12.500", EUR).shouldSucceed().amount shouldBe BigDecimal("12.50")
        Money.parse("1500", JPY).shouldSucceed().amount shouldBe BigDecimal("1500")
    }

    @Test
    fun `rejects more decimals than the currency has instead of rounding`() {
        Money.parse("12.345", EUR).shouldFail() shouldBe MoneyError.TooManyDecimals(EUR, BigDecimal("12.345"))
    }

    @Test
    fun `rejects text that is not a plain decimal number`() {
        listOf("", " ", "abc", "12,50", "1e3", "12.", ".5", "+5", "1 000").forEach { text ->
            Money.parse(text, EUR).shouldFail() shouldBe MoneyError.NotADecimalNumber(text)
        }
    }

    @Test
    fun `accepts negative amounts, which balances and postings need`() {
        Money.parse("-3.10", EUR).shouldSucceed().amount shouldBe BigDecimal("-3.10")
    }

    @Test
    fun `rejects currencies without minor units, such as gold`() {
        Money.parse("1", XAU).shouldFail() shouldBe MoneyError.UnsupportedCurrency(XAU)
    }

    private companion object {
        val JPY: Currency = Currency.getInstance("JPY")
        val XAU: Currency = Currency.getInstance("XAU")
    }
}
