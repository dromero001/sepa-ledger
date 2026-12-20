package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Match
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class ImportBankStatementTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("5000.00"))
    private val creditor = app.givenCounterparty()
    private val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
    private val document = "<Document>statement 1</Document>".toByteArray()
    private val statement =
        bankStatement(
            id = "STMT-1",
            account = debtor.iban,
            entries = listOf(bankEntry(sent, creditor)),
        )

    init {
        app.bankStatementReader.willRead(document, statement)
    }

    private fun import(
        bytes: ByteArray = document,
        fileName: String = "statement-1.xml",
    ) = app.importBankStatement.execute(ImportBankStatement(fileName, bytes))

    @Test
    fun `stores the statement of one of our accounts and proposes to settle the transfer it confirms`() {
        app.clock.now = Instant.parse("2026-12-22T08:00:00Z")

        val imported = import().shouldSucceed()

        imported.proposals shouldBe listOf(Match(statement.entries.single(), sent))
        imported.account shouldBe debtor
        imported.alreadyImported shouldBe false
        val stored =
            StoredBankStatement(
                accountId = debtor.id,
                statementId = statement.id,
                messageId = statement.messageId,
                createdAt = statement.createdAt,
                importedAt = Instant.parse("2026-12-22T08:00:00Z"),
                fileName = "statement-1.xml",
                numberOfEntries = 1,
                document = BankStatementDocument(document),
            )
        imported.statement shouldBe stored.summary
        app.bankStatements.find(debtor.id, statement.id) shouldBe stored
        app.bankStatements.findAll() shouldBe listOf(imported.statement)
    }

    @Test
    fun `only proposes, so no transfer changes and nothing is booked`() {
        val entriesBefore = app.ledger.allEntries()

        import().shouldSucceed()

        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SENT
        app.ledger.allEntries() shouldBe entriesBefore
    }

    @Test
    fun `does not keep the ledger waiting, as the file is read and validated outside any database transaction`() {
        val transactions = app.transactions as DirectTransactionRunner
        var readInTransaction: Boolean? = null
        app.bankStatementReader.onRead = { readInTransaction = transactions.isActive }

        import().shouldSucceed()

        readInTransaction shouldBe false
    }

    @Test
    fun `still records a reader that crashes in the audit log, as a failed command`() {
        app.bankStatementReader.onRead = { throw IllegalStateException("parser broke") }

        shouldThrow<IllegalStateException> { import() }.message shouldBe "parser broke"
        app.auditLog
            .findAll()
            .last()
            .let { (it.command to it.result) } shouldBe
            ("ImportBankStatement" to AuditResult.FAILED)
    }

    @Test
    fun `refuses a file that is not a readable statement, and stores nothing`() {
        val error = import(bytes = "not xml".toByteArray()).shouldFail()

        error shouldBe UnreadableBankStatement(FakeBankStatementReader.UNREADABLE)
        app.bankStatements.findAll().shouldBeEmpty()
        app.auditLog
            .findAll()
            .last()
            .result shouldBe AuditResult.REJECTED
    }

    @Test
    fun `refuses a statement of an account that is not one of ours`() {
        val foreign = bankStatement(id = "STMT-X", account = iban("BE68539007547034"), entries = emptyList())
        val bytes = "<Document>foreign</Document>".toByteArray()
        app.bankStatementReader.willRead(bytes, foreign)

        import(bytes = bytes).shouldFail() shouldBe BankStatementOfUnknownAccount(iban("BE68539007547034"))
        app.bankStatements.findAll().shouldBeEmpty()
    }

    @Test
    fun `importing the same file again stores nothing and gives the same proposals`() {
        val first = import().shouldSucceed()
        app.clock.now = app.clock.now.plusSeconds(3600)

        val again = import(fileName = "copy of statement-1.xml").shouldSucceed()

        again shouldBe first.copy(alreadyImported = true)
        app.bankStatements.findAll() shouldHaveSize 1
        app.auditLog
            .findAll()
            .last()
            .message shouldBe
            "Statement STMT-1 of ${debtor.iban.formatted()} was already imported on 2026-12-19T09:00:00Z; " +
            "nothing changed"
    }

    @Test
    fun `refuses a different file that reuses the id of an imported statement`() {
        import().shouldSucceed()
        val other = "<Document>statement 1, corrected</Document>".toByteArray()
        app.bankStatementReader.willRead(other, statement.copy(messageId = "MSG-OTHER"))

        import(bytes = other).shouldFail() shouldBe BankStatementAlreadyImported(statement.id, debtor.iban)
        app.bankStatements.find(debtor.id, statement.id)?.document shouldBe BankStatementDocument(document)
    }

    @Test
    fun `records the file's name and size in the audit log, never its content`() {
        import().shouldSucceed()

        val record = app.auditLog.findAll().last()
        record.command shouldBe "ImportBankStatement"
        record.details shouldBe "ImportBankStatement(file statement-1.xml, ${document.size} bytes)"
        record.message shouldBe
            "Imported statement STMT-1 of ${debtor.iban.formatted()}: 1 to settle, 0 already settled, " +
            "0 mismatches, 0 unmatched"
    }

    private fun bankStatement(
        id: String,
        account: Iban,
        entries: List<BankEntry>,
    ) = BankStatement(
        id = BankStatementId.parse(id).shouldSucceed(),
        messageId = "MSG-$id",
        createdAt = Instant.parse("2026-12-21T18:00:00Z"),
        accountIban = account,
        entries = entries,
    )
}
