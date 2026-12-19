package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.ledger.Posting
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

class SubmitTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val checking = LedgerAccount.Own(debtor.id)

    private fun draft(amount: String) =
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = eur(amount))).shouldSucceed()

    @Test
    fun `reserves the funds by moving them from the account to SEPA clearing`() {
        val transfer = draft("250.00")

        val submitted = app.submitTransfer.execute(SubmitTransfer(transfer.id)).shouldSucceed()

        submitted.status shouldBe TransferStatus.SUBMITTED
        app.transfers.findById(transfer.id) shouldBe submitted
        app.ledger.balanceOf(checking, EUR) shouldBe eur("750.00")
        app.ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe eur("250.00")
        app.ledger
            .entriesFor(transfer.id)
            .single()
            .postings shouldBe
            listOf(Posting(checking, eur("-250.00")), Posting(SEPA_CLEARING, eur("250.00")))
    }

    @Test
    fun `can use the whole balance`() {
        app.submitTransfer.execute(SubmitTransfer(draft("1000.00").id)).shouldSucceed()

        app.ledger.balanceOf(checking, EUR) shouldBe eur("0.00")
    }

    @Test
    fun `refuses a transfer larger than the available balance and changes nothing`() {
        val transfer = draft("1000.01")

        app.submitTransfer.execute(SubmitTransfer(transfer.id)).shouldFail() shouldBe
            SubmitTransferError.InsufficientFunds(available = eur("1000.00"), requested = eur("1000.01"))
        app.transfers.findById(transfer.id)?.status shouldBe TransferStatus.DRAFT
        app.ledger.entriesFor(transfer.id) shouldBe emptyList()
    }

    @Test
    fun `counts the funds already reserved by other transfers as unavailable`() {
        val first = draft("600.00")
        val second = draft("600.00")
        app.submitTransfer.execute(SubmitTransfer(first.id)).shouldSucceed()

        app.submitTransfer.execute(SubmitTransfer(second.id)).shouldFail() shouldBe
            SubmitTransferError.InsufficientFunds(available = eur("400.00"), requested = eur("600.00"))
    }

    @Test
    fun `submits a transfer only once`() {
        val transfer = draft("10.00")
        app.submitTransfer.execute(SubmitTransfer(transfer.id)).shouldSucceed()

        app.submitTransfer.execute(SubmitTransfer(transfer.id)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SUBMITTED, TransferStatus.SUBMITTED))
        app.ledger.entriesFor(transfer.id).size shouldBe 1
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.submitTransfer.execute(SubmitTransfer(unknown)).shouldFail() shouldBe TransferNotFound(unknown)
    }
}
