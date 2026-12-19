package io.github.dromero001.sepaledger.domain.money

import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map

/** Euros from a literal such as `"12.50"`; for tests only, where an invalid literal is a bug in the test. */
fun eur(amount: String): Money = Money.parse(amount, EUR).shouldSucceed()

/** Euro amounts between minus and plus ten billion, including zero and the extremes of the range. */
fun Arb.Companion.eur(maxMinorUnits: Long = 1_000_000_000_000L): Arb<Money> =
    Arb.long(-maxMinorUnits..maxMinorUnits).map { Money.ofMinorUnits(it, EUR) }
