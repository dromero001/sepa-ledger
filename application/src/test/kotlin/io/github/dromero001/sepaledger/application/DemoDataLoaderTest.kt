package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.balanceOf
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DemoDataLoaderTest {
    private val app = TestApplication()

    @Test
    fun `fills an empty ledger with accounts, counterparties and transfers in every status`() {
        val loaded = app.demoData.load().shouldSucceed()

        app.listAccounts.execute() shouldHaveSize loaded.accounts
        app.listCounterparties.execute() shouldHaveSize loaded.counterparties
        app.listTransfers
            .execute()
            .map { it.transfer.status }
            .toSet() shouldContainExactlyInAnyOrder
            TransferStatus.entries
        loaded.transfers shouldBe app.listTransfers.execute().size
    }

    @Test
    fun `includes a counterparty outside the EEA, with the postal address such transfers need`() {
        app.demoData.load().shouldSucceed()

        val outsideEea = app.listCounterparties.execute().single { !it.iban.isInEea }
        outsideEea.address.shouldNotBeNull()
        outsideEea.bic.shouldNotBeNull()
        app.listTransfers.execute().any { it.creditor == outsideEea } shouldBe true
    }

    @Test
    fun `goes through the audited commands, which all succeed`() {
        app.demoData.load().shouldSucceed()

        val results =
            app.auditLog
                .findAll()
                .map { it.result }
                .toSet()
        results shouldBe setOf(AuditResult.SUCCEEDED)
    }

    @Test
    fun `leaves the ledger balanced and every account in credit`() {
        app.demoData.load().shouldSucceed()

        val entries = app.ledger.allEntries()
        val internal = LedgerAccount.Internal.entries.map { entries.balanceOf(it, EUR).amount }
        val own = app.listAccounts.execute().map { it.balance.amount }
        (internal + own).reduce { total, amount -> total + amount }.signum() shouldBe 0
        own.all { it.signum() > 0 } shouldBe true
    }

    @Test
    fun `refuses to load into a ledger that already has data`() {
        app.givenAccount(openingBalance = eur("1.00"))

        app.demoData.load().shouldFail() shouldBe DemoDataError.LedgerNotEmpty
        app.listAccounts.execute() shouldHaveSize 1
    }

    @Test
    fun `refuses to load when only counterparties exist`() {
        app.givenCounterparty()

        app.demoData.load().shouldFail() shouldBe DemoDataError.LedgerNotEmpty
    }
}
