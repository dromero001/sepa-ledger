package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class DiscardDraftTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val command = createTransfer(debtor.id, creditor.id)
    private val draft = app.createTransfer.execute(command).shouldSucceed()

    @Test
    fun `discards a draft, which books nothing and stays on record`() {
        val discarded = app.discardDraft.execute(DiscardDraft(draft.id)).shouldSucceed()

        discarded.status shouldBe TransferStatus.DISCARDED
        app.transfers.findById(draft.id) shouldBe discarded
        app.ledger.entriesFor(draft.id) shouldBe emptyList()
        app.auditLog
            .findAll()
            .last()
            .message shouldBe "Discarded draft ${draft.id} of ${draft.details.amount}"
    }

    @Test
    fun `a discarded draft can never be submitted, nor brought back by repeating its request`() {
        app.discardDraft.execute(DiscardDraft(draft.id)).shouldSucceed()

        app.submitTransfer.execute(SubmitTransfer(draft.id)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.DISCARDED, TransferStatus.SUBMITTED))
        app.createTransfer
            .execute(command)
            .shouldSucceed()
            .status shouldBe TransferStatus.DISCARDED
        app.transfers.findAll().size shouldBe 1
    }

    @Test
    fun `discards only drafts`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)

        app.discardDraft.execute(DiscardDraft(submitted.id)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SUBMITTED, TransferStatus.DISCARDED))
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID(9, 9))

        app.discardDraft.execute(DiscardDraft(unknown)).shouldFail() shouldBe TransferNotFound(unknown)
    }
}
