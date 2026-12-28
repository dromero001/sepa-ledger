package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.IOException
import java.nio.file.Path

class DeliverPaymentFileTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val transfer = app.givenSubmittedTransfer(debtor, creditor)
    private val messageId =
        app.exportBatch
            .execute(ExportPain001Batch(listOf(transfer.id)))
            .shouldSucceed()
            .messageId
    private val destination = Path.of("payments", "$messageId.xml")
    private val document = checkNotNull(app.paymentMessages.findById(messageId)).document

    @Test
    fun `writes the stored message as a file and records where it was delivered`() {
        val delivered = app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldSucceed()

        delivered shouldBe DeliveredFile(messageId, destination)
        app.paymentFiles.files[destination] shouldBe document
        app.paymentMessages.findById(messageId)?.deliveredTo shouldBe destination.toString()
        app.paymentMessages.findById(messageId)?.deliveredAt shouldBe app.clock.instant()
    }

    @Test
    fun `can deliver the same message again, always with the same message id`() {
        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldSucceed()
        val copy = Path.of("backup", "$messageId.xml")

        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldSucceed()
        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, copy)).shouldSucceed()

        app.paymentFiles.files[copy] shouldBe document
        app.paymentFileRenderer.rendered.size shouldBe 1
    }

    @Test
    fun `never overwrites a different file`() {
        val taken = Path.of("payments", "taken.xml")
        app.paymentFiles.files[taken] = PaymentDocument("another batch".toByteArray())

        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, taken)).shouldFail() shouldBe
            DeliverPaymentFileError.DestinationTaken(taken)
        app.paymentFiles.files[taken] shouldBe PaymentDocument("another batch".toByteArray())
        app.paymentMessages
            .findById(messageId)
            ?.deliveredTo
            .shouldBeNull()
    }

    @Test
    fun `leaves the message undelivered when the file cannot be written, so that it can be delivered later`() {
        app.paymentFiles.failure = IOException("Disk full")

        shouldThrow<IOException> { app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)) }

        app.paymentMessages
            .findById(messageId)
            ?.deliveredTo
            .shouldBeNull()
        app.auditLog
            .findAll()
            .last()
            .result shouldBe AuditResult.FAILED
        app.paymentFiles.failure = null
        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldSucceed()
    }

    @Test
    fun `needs a message that was exported`() {
        val unknown = MessageId.parse("UNKNOWN").shouldSucceed()

        app.deliverPaymentFile.execute(DeliverPaymentFile(unknown, destination)).shouldFail() shouldBe
            DeliverPaymentFileError.MessageNotFound(unknown)
    }

    @Test
    fun `refuses to deliver a message with a rejected transfer, which the bank would pay all the same`() {
        app.rejectTransfer
            .execute(RejectTransfer(transfer.id, RejectReason.NOT_SPECIFIED_REASON_AGENT_GENERATED))
            .shouldSucceed()

        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldFail() shouldBe
            DeliverPaymentFileError.TransferRejected(messageId, transfer.id)
        app.paymentFiles.files[destination].shouldBeNull()
    }
}
