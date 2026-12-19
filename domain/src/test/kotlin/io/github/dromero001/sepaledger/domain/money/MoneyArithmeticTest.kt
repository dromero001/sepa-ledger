package io.github.dromero001.sepaledger.domain.money

import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test
import java.util.Currency

class MoneyArithmeticTest {
    @Test
    fun `adds and subtracts amounts in the same currency`() {
        eur("10.25").plus(eur("0.80")).shouldSucceed() shouldBe eur("11.05")
        eur("10.25").minus(eur("12.00")).shouldSucceed() shouldBe eur("-1.75")
    }

    @Test
    fun `refuses to add or subtract amounts in different currencies`() {
        val dollars = Money.parse("1.00", Currency.getInstance("USD")).shouldSucceed()

        eur("1.00").plus(dollars).shouldFail() shouldBe MoneyError.CurrencyMismatch(EUR, dollars.currency)
        eur("1.00").minus(dollars).shouldFail() shouldBe MoneyError.CurrencyMismatch(EUR, dollars.currency)
    }

    @Test
    fun `negates an amount`() {
        -eur("4.20") shouldBe eur("-4.20")
    }

    @Test
    fun `tells the sign of an amount`() {
        Money.zero(EUR).isZero shouldBe true
        eur("0.01").isPositive shouldBe true
        eur("-0.01").isNegative shouldBe true
        eur("0.00").isPositive shouldBe false
    }

    @Test
    fun `converts to and from minor units, as it is stored`() {
        Money.ofMinorUnits(125_075, EUR) shouldBe eur("1250.75")
        eur("-0.07").toMinorUnits() shouldBe -7L
    }

    @Test
    fun `addition is commutative and associative`() =
        propertyTest {
            checkAll(Arb.eur(), Arb.eur(), Arb.eur()) { a, b, c ->
                a.plus(b) shouldBe b.plus(a)
                a.plus(b).shouldSucceed().plus(c) shouldBe a.plus(b.plus(c).shouldSucceed())
            }
        }

    @Test
    fun `an amount plus its negation is zero`() =
        propertyTest {
            checkAll(Arb.eur()) { a -> a.plus(-a).shouldSucceed() shouldBe Money.zero(EUR) }
        }

    @Test
    fun `survives the round trip through minor units and through text`() =
        propertyTest {
            checkAll(Arb.eur()) { a ->
                Money.ofMinorUnits(a.toMinorUnits(), EUR) shouldBe a
                Money.parse(a.amount.toPlainString(), EUR).shouldSucceed() shouldBe a
            }
        }
}
