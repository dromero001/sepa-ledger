package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.RejectTransfer
import io.github.dromero001.sepaledger.application.RejectionGuide
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.application.port.AssistantProvider.OPENAI_COMPATIBLE
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RejectionExplanationViewModelTest : ViewModelTest() {
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val viewModel = RejectionExplanationViewModel(services, worker, notices)

    private fun givenRejectedTransfer(): TransferOverview {
        val sent = app.givenSentTransfer(debtor, creditor)
        app.rejectTransfer.execute(RejectTransfer(sent.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()
        return app.listTransfers.execute().single { it.transfer.id == sent.id }
    }

    private fun givenAssistant() {
        app.assistantSettings.settings = AssistantSettings(OPENAI_COMPATIBLE, "http://localhost:11434/v1", "m", "")
    }

    @Test
    fun `explains a rejection with the built-in text when no assistant is configured`() {
        val rejected = givenRejectedTransfer()

        viewModel.explain(rejected)

        val explanation = viewModel.state.value.shouldNotBeNull()
        explanation.overview shouldBe rejected
        explanation.guide shouldBe RejectionGuide.explain(RejectReason.CLOSED_ACCOUNT_NUMBER)
        explanation.assistantAvailable shouldBe false
        app.languageModel.prompts.shouldBeEmpty()
    }

    @Test
    fun `adds the assistant's explanation when the user asks for it`() {
        givenAssistant()
        app.languageModel.answer = success("The IBAN belongs to a closed account; ask for the new one.")

        viewModel.explain(givenRejectedTransfer())
        viewModel.state.value
            ?.assistantAvailable shouldBe true
        viewModel.askAssistant()

        val explanation = viewModel.state.value.shouldNotBeNull()
        explanation.assistantAnswer shouldBe "The IBAN belongs to a closed account; ask for the new one."
        explanation.asking shouldBe false
    }

    @Test
    fun `shows in the explanation why the assistant could not answer, and closes`() {
        givenAssistant()
        app.languageModel.answer = failure(ModelError.Unauthorized)

        viewModel.explain(givenRejectedTransfer())
        viewModel.askAssistant()

        viewModel.state.value
            ?.assistantError shouldBe "The provider refused the API key: check it in the assistant settings"
        viewModel.close()
        viewModel.state.value
            .shouldBeNull()
    }
}
