package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class SettleTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `settles a sent transfer, moving its funds from SEPA clearing out of our books`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))

        val settled = app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()

        settled.status shouldBe TransferStatus.SETTLED
        app.transfers.findById(sent.id) shouldBe settled
        app.ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe eur("0.00")
        app.ledger.balanceOf(EXTERNAL, EUR) shouldBe eur("300.00")
        app.ledger.balanceOf(LedgerAccount.Own(debtor.id), EUR) shouldBe eur("700.00")
        app.ledger.entriesFor(sent.id).size shouldBe 2
    }

    @Test
    fun `settles only transfers that were sent`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)

        app.settleTransfer.execute(SettleTransfer(submitted.id)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SUBMITTED, TransferStatus.SETTLED))
        app.ledger.entriesFor(submitted.id).size shouldBe 1
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.settleTransfer.execute(SettleTransfer(unknown)).shouldFail() shouldBe TransferNotFound(unknown)
    }
}
