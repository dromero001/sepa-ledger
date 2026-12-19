package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.account.address
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class AddCounterpartyTest {
    private val app = TestApplication()

    @Test
    fun `adds a counterparty with a BIC`() {
        val command = AddCounterparty(partyName("Northwind Traders"), iban("DE89370400440532013000"), bic("DEUTDEFF"))

        val counterparty = app.addCounterparty.execute(command).shouldSucceed()

        counterparty.name shouldBe command.name
        counterparty.iban shouldBe command.iban
        counterparty.bic shouldBe command.bic
        app.counterparties.findById(counterparty.id) shouldBe counterparty
    }

    @Test
    fun `adds a counterparty with only an IBAN, which is enough within SEPA`() {
        val counterparty = app.addCounterparty.execute(addCounterparty(bic = null)).shouldSucceed()

        counterparty.bic.shouldBeNull()
    }

    @Test
    fun `keeps the postal address of the counterparty`() {
        val counterparty = app.addCounterparty.execute(addCounterparty(address = address("Berlin", "DE")))

        counterparty.shouldSucceed().address shouldBe address("Berlin", "DE")
    }

    @Test
    fun `refuses a second counterparty with the same IBAN`() {
        app.addCounterparty.execute(addCounterparty(iban = iban("NL91ABNA0417164300"))).shouldSucceed()

        app.addCounterparty.execute(addCounterparty(iban = iban("NL91ABNA0417164300"))).shouldFail() shouldBe
            AddCounterpartyError.IbanAlreadyRegistered(iban("NL91ABNA0417164300"))
    }

    @Test
    fun `is recorded in the audit log`() {
        app.addCounterparty.execute(addCounterparty(name = partyName("Northwind Traders"))).shouldSucceed()

        app.auditLog.findAll().single().let {
            it.command shouldBe "AddCounterparty"
            it.result shouldBe AuditResult.SUCCEEDED
        }
    }
}
