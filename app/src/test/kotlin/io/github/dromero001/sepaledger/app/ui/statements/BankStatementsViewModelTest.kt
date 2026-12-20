package io.github.dromero001.sepaledger.app.ui.statements

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.bankEntry
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadySettled
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Match
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.writeBytes

class BankStatementsViewModelTest : ViewModelTest() {
    @TempDir
    lateinit var folder: Path

    private val debtor = app.givenAccount(openingBalance = eur("5000.00"))
    private val creditor = app.givenCounterparty()
    private val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
    private val viewModel = BankStatementsViewModel(services, worker, notices)

    /** A file the fake reader reads as a statement [id] of the debtor's account with [entries]. */
    private fun statementFile(
        id: String,
        entries: List<BankEntry> = listOf(bankEntry(sent, creditor)),
        content: String = "<Document>$id</Document>",
    ): Path {
        val statement =
            BankStatement(
                id = BankStatementId.parse(id).shouldSucceed(),
                messageId = "MSG-$id",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = debtor.iban,
                entries = entries,
            )
        app.bankStatementReader.willRead(content.toByteArray(), statement)
        return folder.resolve("$id.xml").also { it.writeBytes(content.toByteArray()) }
    }

    private val selected get() = viewModel.state.value.selected

    @Test
    fun `imports a statement file and shows what reconciliation proposes`() {
        viewModel.importFrom(statementFile("STMT-1"))

        selected?.statement?.fileName shouldBe "STMT-1.xml"
        selected
            ?.proposals
            ?.single()
            .shouldBeInstanceOf<Match>()
            .transfer.id shouldBe sent.id
        viewModel.state.value.statements
            .single()
            .statement.statementId.value shouldBe "STMT-1"
        lastNotice shouldBe "Imported statement STMT-1: 1 to settle, 0 already settled, 0 mismatches, 0 unmatched"
    }

    @Test
    fun `says that a statement imported again changed nothing`() {
        val file = statementFile("STMT-1")
        viewModel.importFrom(file)

        viewModel.importFrom(file)

        lastNotice shouldBe "Statement STMT-1 was already imported; nothing changed"
        viewModel.state.value.statements.size shouldBe 1
    }

    @Test
    fun `shows why a file cannot be imported`() {
        val file = folder.resolve("invoice.pdf").also { it.writeBytes("%PDF".toByteArray()) }

        viewModel.importFrom(file)

        lastNoticeIsError shouldBe true
        lastNotice shouldBe
            "The file is not a valid camt.053.001.08 bank statement: Line 1, column 1: not a test statement"
        selected.shouldBeNull()
    }

    @Test
    fun `shows a file that cannot be read from disk as an error`() {
        viewModel.importFrom(folder.resolve("missing.xml"))

        lastNoticeIsError shouldBe true
        selected.shouldBeNull()
    }

    @Test
    fun `lists the imported statements and opens the newest one`() {
        viewModel.importFrom(statementFile("STMT-1"))
        viewModel.importFrom(statementFile("STMT-2", entries = emptyList()))
        val fresh = BankStatementsViewModel(services, worker, notices)

        fresh.refresh()

        fresh.state.value.statements
            .map { it.statement.statementId.value } shouldBe listOf("STMT-2", "STMT-1")
        fresh.state.value.selected
            ?.statement
            ?.statementId
            ?.value shouldBe "STMT-2"
    }

    @Test
    fun `opens another statement`() {
        viewModel.importFrom(statementFile("STMT-1"))
        viewModel.importFrom(statementFile("STMT-2", entries = emptyList()))

        viewModel.open(
            viewModel.state.value.statements
                .last(),
        )

        selected?.statement?.statementId?.value shouldBe "STMT-1"
    }

    @Test
    fun `says so when a statement to open is not there`() {
        viewModel.importFrom(statementFile("STMT-1"))
        val listed =
            viewModel.state.value.statements
                .single()
        val missing =
            listed.copy(statement = listed.statement.copy(statementId = BankStatementId.parse("GONE").shouldSucceed()))

        viewModel.open(missing)

        lastNoticeIsError shouldBe true
        lastNotice shouldBe "There is no imported statement GONE of account ${debtor.id}"
        selected?.statement?.statementId?.value shouldBe "STMT-1"
    }

    @Test
    fun `asks for confirmation before settling a match, naming the entry, and settles nothing when cancelled`() {
        viewModel.importFrom(statementFile("STMT-1"))
        val match = selected?.proposals?.single() as Match

        viewModel.startSettling(match)

        viewModel.state.value.settling shouldBe
            SettlementToConfirm(
                match = match,
                creditor = creditor,
                entry = BankEntryReference(BankStatementId.parse("STMT-1").shouldSucceed(), 1),
            )
        viewModel.cancelSettling()
        viewModel.state.value.settling
            .shouldBeNull()
        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SENT
    }

    @Test
    fun `settles a match on request, recording the bank entry, and then shows it as already settled`() {
        viewModel.importFrom(statementFile("STMT-1"))
        val match = selected?.proposals?.single() as Match

        viewModel.startSettling(match)
        viewModel.confirmSettling()

        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SETTLED
        selected?.proposals?.single().shouldBeInstanceOf<AlreadySettled>()
        lastNotice shouldBe
            "Settled the transfer ${sent.details.endToEndId} of 300.00 EUR, as booked in statement STMT-1"
        app.auditLog
            .findAll()
            .last()
            .details shouldBe "SettleTransfer(transferId=${sent.id}, bankEntry=statement STMT-1, entry 1)"
        app.settlements.findAll() shouldBe
            mapOf(sent.id to BankEntryReference(BankStatementId.parse("STMT-1").shouldSucceed(), 1))
    }
}
