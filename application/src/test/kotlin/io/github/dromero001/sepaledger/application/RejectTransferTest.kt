package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class RejectTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val checking = LedgerAccount.Own(debtor.id)

    @Test
    fun `rejects a submitted transfer and returns its funds with a reversal of the reservation`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor, amount = eur("400.00"))

        val rejected = app.rejectTransfer.execute(RejectTransfer(submitted.id, RejectReason.CLOSED_ACCOUNT_NUMBER))

        rejected.shouldSucceed().status shouldBe TransferStatus.REJECTED
        rejected.shouldSucceed().rejectReason shouldBe RejectReason.CLOSED_ACCOUNT_NUMBER
        app.ledger.balanceOf(checking, EUR) shouldBe eur("1000.00")
        app.ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe eur("0.00")
        val (reservation, reversal) = app.ledger.entriesFor(submitted.id)
        reversal.reverses shouldBe reservation.id
        reversal.postings shouldBe reservation.postings.map { it.copy(amount = -it.amount) }
    }

    @Test
    fun `rejects a sent transfer, as the bank may do after receiving the file`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("400.00"))

        app.rejectTransfer.execute(RejectTransfer(sent.id, RejectReason.INCORRECT_ACCOUNT_NUMBER)).shouldSucceed()

        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.REJECTED
        app.ledger.balanceOf(checking, EUR) shouldBe eur("1000.00")
    }

    @Test
    fun `cannot reject a draft, which has reserved nothing, nor a settled transfer`() {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        val settled = app.givenSentTransfer(debtor, creditor)
        app.settleTransfer.execute(SettleTransfer(settled.id)).shouldSucceed()

        app.rejectTransfer.execute(RejectTransfer(draft.id, RejectReason.DUPLICATION)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.DRAFT, TransferStatus.REJECTED))
        app.rejectTransfer.execute(RejectTransfer(settled.id, RejectReason.DUPLICATION)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SETTLED, TransferStatus.REJECTED))
    }

    @Test
    fun `records the reason code in the audit log`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)

        app.rejectTransfer.execute(RejectTransfer(submitted.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        app.auditLog
            .findAll()
            .last()
            .message shouldBe "Rejected transfer ${submitted.id} (AC04 Account closed)"
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.rejectTransfer.execute(RejectTransfer(unknown, RejectReason.DUPLICATION)).shouldFail() shouldBe
            TransferNotFound(unknown)
    }
}
