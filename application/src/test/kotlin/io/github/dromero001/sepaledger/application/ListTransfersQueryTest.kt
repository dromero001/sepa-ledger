package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ListTransfersQueryTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `lists the transfers newest first, with their debtor account and counterparty`() {
        val first = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        val second = app.givenSubmittedTransfer(debtor, creditor)

        app.listTransfers.execute() shouldBe
            listOf(
                TransferOverview(second, debtor, creditor),
                TransferOverview(first, debtor, creditor),
            )
    }

    @Test
    fun `lists only the transfers in the requested statuses`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        val sent = app.givenSentTransfer(debtor, creditor)

        app.listTransfers.execute(setOf(TransferStatus.SUBMITTED, TransferStatus.SENT)).map { it.transfer } shouldBe
            listOf(sent, submitted)
    }
}
