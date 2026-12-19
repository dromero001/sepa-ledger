package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.bic
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ListCounterpartiesQueryTest {
    private val app = TestApplication()

    @Test
    fun `lists the counterparties in the order they were added`() {
        val first = app.givenCounterparty()
        val second = app.givenCounterparty(bic = null)
        val third = app.givenCounterparty(bic = bic("ABNANL2A"))

        app.listCounterparties.execute() shouldBe listOf(first, second, third)
    }
}
