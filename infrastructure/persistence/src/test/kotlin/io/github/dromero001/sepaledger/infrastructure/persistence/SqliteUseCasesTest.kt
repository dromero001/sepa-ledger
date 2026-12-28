package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.application.Persistence
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.application.SubmitTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.createTransfer
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/** The use cases on a real SQLite file, where each one commits or rolls back as a whole. */
class SqliteUseCasesTest {
    private val directory = Files.createTempDirectory("sepa-ledger-test")
    private val sqlite = SqlitePersistence.open(directory.resolve("ledger.db"))
    private val app =
        TestApplication(
            persistence =
                object : Persistence {
                    override val transactions = sqlite.transactions
                    override val accounts = sqlite.accounts
                    override val counterparties = sqlite.counterparties
                    override val transfers = sqlite.transfers
                    override val ledger = sqlite.ledger
                    override val auditLog = sqlite.auditLog
                    override val paymentMessages = sqlite.paymentMessages
                    override val bankStatements = sqlite.bankStatements
                    override val settlements = sqlite.settlements
                    override val returns = sqlite.returns
                },
        )
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val checking = LedgerAccount.Own(debtor.id)

    private fun <T> read(block: () -> T): T = app.transactions.inTransaction(block)

    @OptIn(ExperimentalPathApi::class)
    @AfterEach
    fun deleteDatabase() {
        directory.deleteRecursively()
    }

    @Test
    fun `runs a transfer through its whole life cycle`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("120.50"))

        app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()

        read { app.transfers.findById(sent.id)?.status } shouldBe TransferStatus.SETTLED
        read { app.ledger.balanceOf(checking, EUR) } shouldBe eur("879.50")
        read { app.ledger.balanceOf(SEPA_CLEARING, EUR) } shouldBe eur("0.00")
        read { app.ledger.balanceOf(EXTERNAL, EUR) } shouldBe eur("120.50")
    }

    @Test
    fun `creates one transfer and reserves its funds once when a request is repeated`() {
        val command = createTransfer(debtor.id, creditor.id, amount = eur("75.00"), idempotencyKey = "retry")

        val first = app.createTransfer.execute(command).shouldSucceed()
        val second = app.createTransfer.execute(command).shouldSucceed()
        app.submitTransfer.execute(SubmitTransfer(first.id)).shouldSucceed()

        second shouldBe first
        read { app.transfers.findAll() } shouldBe listOf(read { app.transfers.findById(first.id) })
        read { app.ledger.entriesFor(first.id) }.size shouldBe 1
    }

    @Test
    fun `rolls back the whole export when the message cannot be rendered, and audits the failure`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        app.paymentFileRenderer.failure = IllegalStateException("Not valid against the schema")

        shouldThrow<IllegalStateException> { app.exportBatch.execute(ExportPain001Batch(listOf(submitted.id))) }

        read { app.transfers.findById(submitted.id)?.status } shouldBe TransferStatus.SUBMITTED
        val lastRecord = read { app.auditLog.findAll() }.last()
        lastRecord.command shouldBe "ExportPain001Batch"
        lastRecord.result shouldBe AuditResult.FAILED
    }

    @Test
    fun `keeps an exported message whose file cannot be written, to deliver it later instead of paying twice`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        val messageId =
            app.exportBatch
                .execute(ExportPain001Batch(listOf(submitted.id)))
                .shouldSucceed()
                .messageId
        app.paymentFiles.failure = IOException("Disk full")
        val destination = Path.of("$messageId.xml")

        shouldThrow<IOException> { app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)) }
        app.paymentFiles.failure = null
        app.deliverPaymentFile.execute(DeliverPaymentFile(messageId, destination)).shouldSucceed()

        read { app.transfers.findById(submitted.id)?.status } shouldBe TransferStatus.SENT
        read { app.paymentMessages.findById(messageId)?.deliveredTo } shouldBe destination.toString()
        app.paymentFileRenderer.rendered
            .single()
            .messageId shouldBe messageId
    }
}
