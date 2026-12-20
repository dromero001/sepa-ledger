package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class FindTransferQueryTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `finds a transfer with its debtor account, its counterparty and the journal entries it booked`() {
        val transfer = app.givenSubmittedTransfer(debtor, creditor, amount = eur("100.00"))
        val rejected =
            app.rejectTransfer.execute(RejectTransfer(transfer.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        val found = app.findTransfer.execute(transfer.id).shouldSucceed()

        found.overview shouldBe TransferOverview(rejected, debtor, creditor)
        found.entries shouldBe app.transactions.inTransaction { app.ledger.entriesFor(transfer.id) }
        found.entries.map { it.description } shouldBe
            listOf(
                "Funds reserved for transfer INV-2026-0042",
                "Transfer INV-2026-0042 rejected: AC04 Account closed",
            )
    }

    @Test
    fun `finds a draft, which has booked nothing`() {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        app.findTransfer
            .execute(draft.id)
            .shouldSucceed()
            .entries
            .shouldBeEmpty()
    }

    @Test
    fun `reports a transfer that does not exist`() {
        val unknown = TransferId(UUID(9, 9))

        app.findTransfer.execute(unknown).shouldFail() shouldBe TransferNotFound(unknown)
    }
}
