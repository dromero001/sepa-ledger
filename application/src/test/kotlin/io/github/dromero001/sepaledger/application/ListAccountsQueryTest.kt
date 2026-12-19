package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ListAccountsQueryTest {
    private val app = TestApplication()

    @Test
    fun `lists the own accounts with the balance derived from their postings`() {
        val checking = app.givenAccount(openingBalance = eur("1000.00"))
        val savings = app.givenAccount(openingBalance = eur("250.00"))
        app.givenSubmittedTransfer(checking, app.givenCounterparty(), amount = eur("100.00"))

        app.listAccounts.execute() shouldBe
            listOf(
                AccountOverview(checking, balance = eur("900.00")),
                AccountOverview(savings, balance = eur("250.00")),
            )
    }

    @Test
    fun `lists nothing before the first account is opened`() {
        app.listAccounts.execute().shouldBeEmpty()
    }
}
