package io.github.dromero001.sepaledger.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.bankEntry
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankReturn
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.writeBytes

/** Importing a bank statement and settling what it confirms, through the real screens. */
@OptIn(ExperimentalTestApi::class)
class BankStatementsUiTest {
    @TempDir
    lateinit var folder: Path

    private val app = TestApplication()

    @Test
    fun `imports a statement, shows its proposals and settles the transfer it confirms`() {
        val debtor = app.givenAccount(openingBalance = eur("5000.00"))
        val creditor = app.givenCounterparty()
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
        val other = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
        val content = "<Document>STMT-1</Document>".toByteArray()
        app.bankStatementReader.willRead(
            content,
            BankStatement(
                id = BankStatementId.parse("STMT-1").shouldSucceed(),
                messageId = "MSG-1",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = debtor.iban,
                entries =
                    listOf(
                        bankEntry(sent, creditor),
                        bankEntry(other, creditor).copy(amount = eur("350.00")),
                    ),
            ),
        )
        val file = folder.resolve("statement.xml").also { it.writeBytes(content) }

        runAppTest(app, dialogs = FakeFileDialogs(openFile = file)) {
            onNodeWithTag("nav-Bank statements").performClick()
            onNodeWithText("No bank statements yet").assertExists()
            onNodeWithTag("import-statement").performClick()

            onNodeWithTag("notice").assertTextContains("Imported statement STMT-1: 1 to settle", substring = true)
            onNodeWithText(
                "The bank booked 350.00 EUR; the transfer is for 300.00 EUR",
                substring = true,
            ).assertExists()
            onNodeWithTag("settle-0").performClick()
            onNodeWithTag("settle-confirmation")
                .assertTextContains("As booked in statement STMT-1, entry 1", substring = true)
            onNodeWithTag("cancel-settle").assertIsFocused()
            onNodeWithTag("confirm-settle").performClick()

            onNodeWithTag("notice").assertTextContains("Settled the transfer", substring = true)
            onNodeWithText("Already settled").assertExists()
            onNodeWithTag("settle-0").assertDoesNotExist()
        }
        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SETTLED
        app.transfers.findById(other.id)?.status shouldBe TransferStatus.SENT
    }

    @Test
    fun `records a return from the statement that shows it, with the bank's reason already chosen`() {
        val debtor = app.givenAccount(openingBalance = eur("5000.00"))
        val creditor = app.givenCounterparty()
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
        app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()
        val content = "<Document>STMT-9</Document>".toByteArray()
        app.bankStatementReader.willRead(
            content,
            BankStatement(
                id = BankStatementId.parse("STMT-9").shouldSucceed(),
                messageId = "MSG-9",
                createdAt = Instant.parse("2026-12-23T18:00:00Z"),
                accountIban = debtor.iban,
                entries =
                    listOf(
                        bankEntry(sent, creditor).copy(
                            direction = EntryDirection.CREDIT,
                            returned = BankReturn("AC04"),
                        ),
                    ),
            ),
        )
        val file = folder.resolve("returns.xml").also { it.writeBytes(content) }

        runAppTest(app, dialogs = FakeFileDialogs(openFile = file)) {
            onNodeWithTag("nav-Bank statements").performClick()
            onNodeWithTag("import-statement").performClick()
            onNodeWithTag("notice").assertTextContains("1 return to record", substring = true)
            onNodeWithTag("return-0").performClick()
            onNodeWithText("As booked in statement STMT-9, entry 1.").assertExists()
            onNodeWithTag("confirm-return").performClick()

            onNodeWithTag("notice").assertTextContains("Recorded the return of 300.00 EUR", substring = true)
            onNodeWithText("Already returned").assertExists()
        }
        val returned = app.transfers.findById(sent.id)
        returned?.status shouldBe TransferStatus.RETURNED
        returned?.returnReason shouldBe RejectReason.CLOSED_ACCOUNT_NUMBER
        app.returns.findAll().keys shouldBe setOf(sent.id)
    }
}
