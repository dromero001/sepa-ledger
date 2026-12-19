package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class AccountStatementQueryTest {
    private val app = TestApplication()
    private val creditor = app.givenCounterparty()

    @Test
    fun `lists the postings of an account in booking order, each with the running balance`() {
        val account = app.givenAccount(openingBalance = eur("1000.00"))
        val transfer = app.givenSubmittedTransfer(account, creditor, amount = eur("100.00"))
        app.rejectTransfer.execute(RejectTransfer(transfer.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        val statement = app.accountStatement.execute(account.id).shouldSucceed()

        statement.account shouldBe account
        statement.lines.map { Triple(it.description, it.amount, it.runningBalance) } shouldBe
            listOf(
                Triple("Opening balance", eur("1000.00"), eur("1000.00")),
                Triple("Funds reserved for transfer INV-2026-0042", eur("-100.00"), eur("900.00")),
                Triple(
                    "Transfer INV-2026-0042 rejected: AC04 Account closed",
                    eur("100.00"),
                    eur("1000.00"),
                ),
            )
        statement.lines.map { it.transferId } shouldBe listOf(null, transfer.id, transfer.id)
        statement.lines.first().bookedAt shouldBe app.clock.now
        statement.closingBalance shouldBe eur("1000.00")
    }

    @Test
    fun `leaves out the postings of other accounts`() {
        val account = app.givenAccount(openingBalance = eur("500.00"))
        val other = app.givenAccount(openingBalance = eur("800.00"))
        app.givenSubmittedTransfer(other, creditor, amount = eur("30.00"))

        app.accountStatement
            .execute(account.id)
            .shouldSucceed()
            .lines
            .map { it.amount } shouldBe
            listOf(eur("500.00"))
    }

    @Test
    fun `is empty, with a zero balance, for an account opened without money`() {
        val account = app.givenAccount(openingBalance = eur("0.00"))

        val statement = app.accountStatement.execute(account.id).shouldSucceed()

        statement.lines.shouldBeEmpty()
        statement.closingBalance shouldBe eur("0.00")
    }

    @Test
    fun `needs an existing account`() {
        val unknown = AccountId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.accountStatement.execute(unknown).shouldFail() shouldBe AccountNotFound(unknown)
    }
}
