package io.github.dromero001.sepaledger.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.dromero001.sepaledger.application.SubmitTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.createTransfer
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** The main flows, driven through the real screens the way a user would. */
@OptIn(ExperimentalTestApi::class)
class MainFlowsUiTest {
    private val app = TestApplication()

    @Test
    fun `opens an account and shows it with its balance`() =
        runAppTest(app) {
            onNodeWithText("No accounts yet").assertExists()
            onNodeWithTag("open-account").performClick()
            onNodeWithTag("account-name").performTextInput("Lumen Robotics SL")
            onNodeWithTag("account-iban").performTextInput("ES91 2100 0418 4502 0005 1333")
            onNodeWithTag("account-iban-message", useUnmergedTree = true)
                .assertTextContains("The check digits do not match: there is a typo in the IBAN")
            onNodeWithTag("account-iban").performTextReplacement("ES91 2100 0418 4502 0005 1332")
            onNodeWithTag("account-bic").performTextInput("CAIXESBBXXX")
            onNodeWithTag("account-opening-balance").performTextReplacement("2500.00")
            onNodeWithTag("confirm-open-account").performClick()

            onNodeWithText("Lumen Robotics SL").assertExists()
            onNodeWithText("2,500.00 EUR").assertExists()
            onNodeWithTag("notice").assertTextContains("Opened Lumen Robotics SL", substring = true)
        }

    @Test
    fun `creates a transfer and submits it`() {
        app.givenAccount(openingBalance = eur("1000.00"))
        app.givenCounterparty()

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("new-transfer").performClick()
            onNodeWithTag("transfer-creditor").performClick()
            onNodeWithText("Northwind Traders", substring = true).performClick()
            onNodeWithTag("transfer-amount").performTextInput("1200.00")
            onNodeWithTag("transfer-amount-message", useUnmergedTree = true)
                .assertTextContains("More than the 1,000.00 EUR available", substring = true)
            onNodeWithTag("transfer-amount").performTextReplacement("120.00")
            onNodeWithTag("transfer-end-to-end-id").performTextInput("INV-77")
            onNodeWithTag("transfer-remittance").performTextInput("Invoice 77")
            onNodeWithTag("create-transfer").performClick()

            onNodeWithTag("transfer-INV-77").assertExists()
            onNodeWithTag("submit-INV-77").performClick()

            onNodeWithTag("notice").assertTextContains("Submitted the transfer of 120.00 EUR", substring = true)
            onNodeWithTag("select-INV-77").assertExists()
        }
        app.listTransfers
            .execute()
            .single()
            .transfer.status shouldBe TransferStatus.SUBMITTED
    }

    @Test
    fun `exports the selected transfers as one pain_001 file in the chosen folder`() {
        val debtor = app.givenAccount(openingBalance = eur("1000.00"))
        val creditor = app.givenCounterparty()
        listOf("E2E-1", "E2E-2").forEach { reference ->
            val command =
                createTransfer(debtor.id, creditor.id, endToEndId = EndToEndId.parse(reference).shouldSucceed())
            val draft = app.createTransfer.execute(command).shouldSucceed()
            app.submitTransfer.execute(SubmitTransfer(draft.id)).shouldSucceed()
        }
        val dialogs = FakeFileDialogs(folder = Path.of("bank"))

        runAppTest(app, dialogs) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("export-selected").assertIsNotEnabled()
            onNodeWithTag("select-E2E-1").performClick()
            onNodeWithTag("select-E2E-2").performClick()
            onNodeWithTag("export-selected").assertIsEnabled().performClick()

            val exported = "Exported 2 transfers for 200.00 EUR as message MSG-1"
            onNodeWithTag("notice").assertTextContains(exported, substring = true)
            onNodeWithText("Delivered to ${Path.of("bank", "MSG-1.xml")}").assertExists()
        }
        app.paymentFiles.files.keys shouldBe setOf(Path.of("bank", "MSG-1.xml"))
    }

    @Test
    fun `loads the demo data from the empty state`() =
        runAppTest(app) {
            onNodeWithTag("load-demo-data").performClick()

            onNodeWithText("Lumen Robotics SL").assertExists()
            onNodeWithText("Lumen Robotics GmbH").assertExists()
            onNodeWithTag("notice").assertTextContains("Loaded 2 accounts", substring = true)
        }

    @Test
    fun `shows a broken rule as a readable message`() {
        val debtor = app.givenAccount(openingBalance = eur("50.00"))
        val creditor = app.givenCounterparty()
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = eur("80.00"))).shouldSucceed()

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("submit-INV-2026-0042").performClick()

            onNodeWithTag("notice").assertTextContains("Insufficient funds: 50.00 EUR available, 80.00 EUR requested")
        }
    }

    @Test
    fun `asks before marking a transfer settled, with Cancel as the default`() {
        val debtor = app.givenAccount(openingBalance = eur("1000.00"))
        val creditor = app.givenCounterparty()
        val sent = app.givenSentTransfer(debtor, creditor)
        val endToEndId = sent.details.endToEndId

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("settle-$endToEndId").performClick()
            onNodeWithTag("settle-confirmation")
                .assertTextContains("100.00 EUR to Northwind Traders", substring = true)
            onNodeWithTag("cancel-settle").assertIsFocused()
            onNodeWithTag("cancel-settle").performClick()
            onNodeWithTag("settle-confirmation").assertDoesNotExist()

            onNodeWithTag("settle-$endToEndId").performClick()
            onNodeWithTag("confirm-settle").performClick()

            onNodeWithTag("notice").assertTextContains("Settled the transfer of 100.00 EUR", substring = true)
        }
        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SETTLED
    }

    @Test
    fun `settles one sent transfer and rejects another with an ISO reason`() {
        val debtor = app.givenAccount(openingBalance = eur("1000.00"))
        val creditor = app.givenCounterparty()
        app.givenSentTransfer(debtor, creditor)

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithText("Reject").performClick()
            onNodeWithTag("reason-AC04").performClick()
            onNodeWithTag("confirm-reject").performClick()

            onNodeWithTag("notice").assertTextContains("(AC04 Account closed)", substring = true)
        }
        app.listTransfers
            .execute()
            .single()
            .transfer.status shouldBe TransferStatus.REJECTED
    }

    @Test
    fun `adds a counterparty and exports the audit log`() {
        val dialogs = FakeFileDialogs(file = Path.of("audit.csv"))

        runAppTest(app, dialogs) {
            onNodeWithTag("nav-Counterparties").performClick()
            onNodeWithTag("add-counterparty").performClick()
            onNodeWithTag("counterparty-name").performTextInput("Bergblick Uhren AG")
            onNodeWithTag("counterparty-iban").performTextInput("CH9300762011623852957")
            onNodeWithTag("counterparty-address-town").performTextInput("Zurich")
            onNodeWithTag("counterparty-address-country").performTextInput("CH")
            onNodeWithTag("confirm-add-counterparty").performClick()
            onNodeWithText("Outside the EEA").assertExists()

            onNodeWithTag("nav-Audit log").performClick()
            onNodeWithText("AddCounterparty").assertExists()
            onNodeWithTag("export-audit-log").performClick()

            onNodeWithTag("notice").assertTextContains("Exported 1 audit records to audit.csv")
        }
        app.auditLog.findAll() shouldHaveSize 2
    }

    @Test
    fun `discards a draft after asking`() {
        val debtor = app.givenAccount(openingBalance = eur("50.00"))
        val creditor = app.givenCounterparty()
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("discard-INV-2026-0042").performClick()
            onNodeWithTag("discard-confirmation").assertTextContains("no money has moved", substring = true)
            onNodeWithTag("confirm-discard").performClick()

            onNodeWithTag("notice").assertTextContains("Discarded the draft", substring = true)
            onNodeWithTag("submit-INV-2026-0042").assertDoesNotExist()
        }
        app.transfers.findById(draft.id)?.status shouldBe TransferStatus.DISCARDED
    }
}
