package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class ExportPain001BatchTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    private fun submitted(amount: String): Transfer {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = eur(amount)))
        return app.submitTransfer.execute(SubmitTransfer(draft.shouldSucceed().id)).shouldSucceed()
    }

    @Test
    fun `records the submitted transfers of an account as one pain-001 message and marks them sent`() {
        val first = submitted("100.00")
        val second = submitted("50.25")

        val exported = app.exportBatch.execute(ExportPain001Batch(listOf(first.id, second.id))).shouldSucceed()

        val batch = app.paymentFileRenderer.rendered.single()
        exported shouldBe ExportedBatch(batch.messageId, 2, eur("150.25"))
        batch.instructions.single().debtor shouldBe debtor
        batch.instructions
            .single()
            .transactions
            .map { it.amount } shouldBe listOf(eur("100.00"), eur("50.25"))
        listOf(first, second).forEach { transfer ->
            app.transfers.findById(transfer.id)?.status shouldBe TransferStatus.SENT
            app.transfers.findById(transfer.id)?.messageId shouldBe batch.messageId
        }
    }

    @Test
    fun `stores the rendered message, to be delivered as a file once the transaction has committed`() {
        val exported = app.exportBatch.execute(ExportPain001Batch(listOf(submitted("100.00").id))).shouldSucceed()

        val message = app.paymentMessages.findById(exported.messageId)
        val rendered = app.paymentFileRenderer.render(app.paymentFileRenderer.rendered.single())
        message?.document shouldBe PaymentDocument(rendered)
        message?.numberOfTransactions shouldBe 1
        message?.controlSum shouldBe eur("100.00")
        message?.deliveredTo.shouldBeNull()
        app.paymentFiles.files.keys
            .shouldBeEmpty()
    }

    @Test
    fun `summarises the export in the audit log, in singular or plural`() {
        app.exportBatch.execute(ExportPain001Batch(listOf(submitted("10.00").id))).shouldSucceed()
        app.exportBatch.execute(ExportPain001Batch(listOf(submitted("20.00").id, submitted("5.50").id))).shouldSucceed()

        app.auditLog
            .findAll()
            .filter { it.command == "ExportPain001Batch" }
            .map { it.message } shouldBe
            listOf(
                "Exported message MSG-1 with 1 transfer for 10.00 EUR",
                "Exported message MSG-2 with 2 transfers for 25.50 EUR",
            )
    }

    @Test
    fun `executes today a transfer whose requested date has passed, and says so in the audit log`() {
        val transfer = submitted("100.00")
        app.clock.now = Instant.parse("2026-12-23T09:00:00Z")

        app.exportBatch.execute(ExportPain001Batch(listOf(transfer.id))).shouldSucceed()

        val batch = app.paymentFileRenderer.rendered.single()
        batch.instructions.single().requestedExecutionDate shouldBe LocalDate.parse("2026-12-23")
        app.auditLog
            .findAll()
            .last()
            .message shouldContain "1 transfer whose requested date had passed executes today"
    }

    @Test
    fun `gives each batch a new message id`() {
        val first = app.exportBatch.execute(ExportPain001Batch(listOf(submitted("1.00").id))).shouldSucceed()
        val second = app.exportBatch.execute(ExportPain001Batch(listOf(submitted("2.00").id))).shouldSucceed()

        (first.messageId == second.messageId) shouldBe false
    }

    @Test
    fun `moves no money, which stays in SEPA clearing until the transfer settles`() {
        val transfer = submitted("100.00")
        val entriesBefore = app.ledger.allEntries()

        app.exportBatch.execute(ExportPain001Batch(listOf(transfer.id))).shouldSucceed()

        app.ledger.allEntries() shouldBe entriesBefore
    }

    @Test
    fun `exports a transfer selected twice only once`() {
        val transfer = submitted("100.00")

        val exported = app.exportBatch.execute(ExportPain001Batch(listOf(transfer.id, transfer.id)))

        exported.shouldSucceed().numberOfTransactions shouldBe 1
        exported.shouldSucceed().controlSum shouldBe eur("100.00")
    }

    @Test
    fun `fails as a whole when the message cannot be rendered`() {
        val transfer = submitted("100.00")
        app.paymentFileRenderer.failure = IllegalStateException("Invalid against the schema")

        shouldThrow<IllegalStateException> { app.exportBatch.execute(ExportPain001Batch(listOf(transfer.id))) }

        app.transfers.findById(transfer.id)?.status shouldBe TransferStatus.SUBMITTED
        app.auditLog
            .findAll()
            .last()
            .result shouldBe AuditResult.FAILED
    }

    @Test
    fun `needs at least one transfer`() {
        app.exportBatch.execute(ExportPain001Batch(emptyList())).shouldFail() shouldBe ExportBatchError.NothingToExport
    }

    @Test
    fun `exports only submitted transfers`() {
        val submitted = submitted("10.00")
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        app.exportBatch.execute(ExportPain001Batch(listOf(submitted.id, draft.id))).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.DRAFT, TransferStatus.SENT))
        app.paymentFileRenderer.rendered.shouldBeEmpty()
    }

    @Test
    fun `exports the transfers of one debtor account per batch`() {
        val otherDebtor = app.givenAccount()
        val fromOther = app.givenSubmittedTransfer(otherDebtor, creditor)

        app.exportBatch.execute(ExportPain001Batch(listOf(submitted("10.00").id, fromOther.id))).shouldFail() shouldBe
            ExportBatchError.MixedDebtorAccounts
    }

    @Test
    fun `needs existing transfers`() {
        val unknown = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.exportBatch.execute(ExportPain001Batch(listOf(unknown))).shouldFail() shouldBe TransferNotFound(unknown)
    }
}
