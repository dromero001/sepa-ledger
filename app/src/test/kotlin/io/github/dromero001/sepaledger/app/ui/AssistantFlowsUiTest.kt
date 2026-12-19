package io.github.dromero001.sepaledger.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.dromero001.sepaledger.application.RejectTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** The assistant's flows through the real screens, with a fake model: no network and no key. */
@OptIn(ExperimentalTestApi::class)
class AssistantFlowsUiTest {
    private val app = TestApplication()
    private val local =
        AssistantSettings(AssistantProvider.OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.2", "")

    @Test
    fun `configures an assistant on the assistant screen`() =
        runAppTest(app, navigator = Navigator(Screen.Assistant)) {
            onNodeWithTag("provider-OPENAI_COMPATIBLE").performClick()
            onNodeWithTag("assistant-model").performTextInput("llama3.2")
            onNodeWithTag("assistant-api-key").performTextInput("local-key")
            onNodeWithTag("save-assistant").performClick()

            onNodeWithTag("notice").assertTextContains("Assistant saved: OpenAI-compatible", substring = true)
            app.assistantSettings.load() shouldBe local.copy(apiKey = "local-key")
        }

    @Test
    fun `offers no assistant feature until one is configured, and says where to configure it`() {
        val debtor = app.givenAccount(openingBalance = eur("1000.00"))
        val sent = app.givenSentTransfer(debtor, app.givenCounterparty())
        app.rejectTransfer.execute(RejectTransfer(sent.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        runAppTest(app, navigator = Navigator(Screen.Transfers)) {
            onNodeWithTag("explain-INV-2026-0042").performClick()
            onNodeWithTag("explanation-meaning")
                .assertTextContains("The counterparty's bank says the account with this IBAN has been closed.")
            onNodeWithTag("assistant-hint").assertExists()
            onNodeWithTag("ask-assistant").assertDoesNotExist()
            onNodeWithTag("close-explanation").performClick()

            onNodeWithTag("new-transfer").performClick()
            onNodeWithTag("suggest-hint").assertExists()
            onNodeWithTag("invoice-text").assertDoesNotExist()
        }
        app.languageModel.prompts.shouldBeEmpty()
    }

    @Test
    fun `asks the assistant to explain a rejection and shows its answer as a suggestion`() {
        app.assistantSettings.settings = local
        app.languageModel.answer = success("The account was closed: ask Northwind Traders for their new IBAN.")
        val debtor = app.givenAccount(openingBalance = eur("1000.00"))
        val sent = app.givenSentTransfer(debtor, app.givenCounterparty())
        app.rejectTransfer.execute(RejectTransfer(sent.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        runAppTest(app, navigator = Navigator(Screen.Transfers)) {
            onNodeWithTag("explain-INV-2026-0042").performClick()
            onNodeWithTag("ask-assistant").performClick()

            onNodeWithTag("assistant-answer")
                .assertTextContains("The account was closed: ask Northwind Traders for their new IBAN.")
            onNodeWithText("A suggestion only: check it before acting. Nothing was changed.").assertExists()
        }
    }

    @Test
    fun `fills in the new transfer form from a pasted invoice, and the user creates the draft`() {
        app.assistantSettings.settings = local
        app.givenAccount(openingBalance = eur("5000.00"))
        val creditor = app.givenCounterparty()
        app.languageModel.fields =
            success(
                mapOf(
                    "creditor_name" to "Northwind Traders",
                    "iban" to creditor.iban.value,
                    "amount" to "1250.50",
                    "currency" to "EUR",
                    "remittance_information" to "Invoice 2026-117",
                    "end_to_end_id" to "INV-2026-117",
                ),
            )

        runAppTest(app, navigator = Navigator(Screen.NewTransfer)) {
            onNodeWithTag("invoice-text").performTextInput("INVOICE 2026-117 ... total 1,250.50 EUR")
            onNodeWithTag("suggest-transfer").performClick()

            onNodeWithTag("suggestion-review").assertExists()
            onNodeWithText("Every field passed the checks.").assertExists()
            onNodeWithTag("create-transfer").performClick()

            onNodeWithTag("transfer-INV-2026-117").assertExists()
        }
        val transfer =
            app.listTransfers
                .execute()
                .single()
                .transfer
        transfer.status shouldBe TransferStatus.DRAFT
        transfer.details.amount shouldBe eur("1250.50")
        transfer.details.creditorId shouldBe creditor.id
    }
}
