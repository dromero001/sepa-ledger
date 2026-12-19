package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.account.address
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.Currency

class OpenAccountTest {
    private val app = TestApplication()

    @Test
    fun `opens an own account`() {
        val command =
            OpenAccount(
                name = partyName("Acme Industrial SL"),
                iban = iban("ES9121000418450200051332"),
                bic = bic("CAIXESBBXXX"),
                openingBalance = eur("0.00"),
            )

        val account = app.openAccount.execute(command).shouldSucceed()

        account.name shouldBe command.name
        account.iban shouldBe command.iban
        account.bic shouldBe command.bic
        app.accounts.findById(account.id) shouldBe account
    }

    @Test
    fun `keeps the postal address of the account holder`() {
        val command = openAccount(address = address("Madrid", "ES"))

        val account = app.openAccount.execute(command).shouldSucceed()

        account.address shouldBe address("Madrid", "ES")
    }

    @Test
    fun `books the opening balance against opening balance equity`() {
        val account = app.openAccount.execute(openAccount(openingBalance = eur("1500.00"))).shouldSucceed()

        app.ledger.balanceOf(LedgerAccount.Own(account.id), EUR) shouldBe eur("1500.00")
        app.ledger.balanceOf(LedgerAccount.Internal.OPENING_BALANCE_EQUITY, EUR) shouldBe eur("-1500.00")
    }

    @Test
    fun `books nothing for a zero opening balance`() {
        app.openAccount.execute(openAccount(openingBalance = eur("0.00"))).shouldSucceed()

        app.ledger.allEntries() shouldBe emptyList()
    }

    @Test
    fun `refuses a negative opening balance`() {
        app.openAccount.execute(openAccount(openingBalance = eur("-0.01"))).shouldFail() shouldBe
            OpenAccountError.NegativeOpeningBalance(eur("-0.01"))
    }

    @Test
    fun `refuses an opening balance above the maximum, which keeps every sum far from overflowing`() {
        app.openAccount.execute(openAccount(openingBalance = eur("999999999999.99"))).shouldSucceed()

        val tooLarge = openAccount(iban = iban("NL91ABNA0417164300"), openingBalance = eur("1000000000000.00"))

        app.openAccount.execute(tooLarge).shouldFail() shouldBe
            OpenAccountError.OpeningBalanceTooLarge(eur("999999999999.99"))
    }

    @Test
    fun `refuses an opening balance that is not in euros`() {
        val dollars = Money.parse("10.00", Currency.getInstance("USD")).shouldSucceed()

        app.openAccount.execute(openAccount(openingBalance = dollars)).shouldFail() shouldBe
            OpenAccountError.CurrencyNotSupported(dollars.currency)
    }

    @Test
    fun `refuses an IBAN that is already registered`() {
        app.openAccount.execute(openAccount(iban = iban("DE89370400440532013000"))).shouldSucceed()

        app.openAccount.execute(openAccount(iban = iban("DE89370400440532013000"))).shouldFail() shouldBe
            OpenAccountError.IbanAlreadyRegistered(iban("DE89370400440532013000"))
        app.accounts.findAll().size shouldBe 1
    }

    @Test
    fun `is recorded in the audit log`() {
        val account = app.openAccount.execute(openAccount(openingBalance = eur("1500.00"))).shouldSucceed()

        val record = app.auditLog.findAll().single()
        record.command shouldBe "OpenAccount"
        record.result shouldBe AuditResult.SUCCEEDED
        record.message shouldBe "Opened account ${account.id} (ES91 2100 0418 4502 0005 1332) with 1500.00 EUR"
    }
}
