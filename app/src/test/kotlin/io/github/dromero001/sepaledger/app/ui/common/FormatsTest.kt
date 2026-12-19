package io.github.dromero001.sepaledger.app.ui.common

import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class FormatsTest {
    @Test
    fun `shows amounts with thousands separators, two decimals and the currency`() {
        eur("1250.5").display() shouldBe "1,250.50 EUR"
        eur("-100.00").display() shouldBe "-100.00 EUR"
        eur("0").display() shouldBe "0.00 EUR"
    }

    @Test
    fun `shows times in the given zone, to the minute`() {
        Instant.parse("2026-12-19T09:15:42Z").display(ZoneId.of("Europe/Madrid")) shouldBe "2026-12-19 10:15"
    }
}
