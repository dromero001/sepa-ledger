package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.SuggestedField
import io.github.dromero001.sepaledger.application.port.AssistantProvider.OPENAI_COMPATIBLE
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class NewTransferViewModelTest : ViewModelTest() {
    private val debtor = app.givenAccount(openingBalance = eur("500.00"))
    private val creditor = app.givenCounterparty()
    private var keys = 0
    private val viewModel = NewTransferViewModel(services, worker, notices, newKey = { "key-${++keys}" })

    private val form get() = viewModel.state.value.form

    @Test
    fun `offers the accounts and counterparties, paying from the first account today by default`() {
        viewModel.refresh()

        viewModel.state.value.accounts
            .single()
            .account shouldBe debtor
        viewModel.state.value.counterparties shouldBe listOf(creditor)
        form.debtorId shouldBe debtor.id
        form.executionDate shouldBe "2026-12-19"
    }

    @Test
    fun `validates the amount with the transfer's own rules as the user types`() {
        viewModel.refresh()

        viewModel.edit { it.copy(amount = "12,50") }
        form.amountError shouldBe "'12,50' is not an amount: use digits with an optional '.' and decimals, like 1250.75"
        viewModel.edit { it.copy(amount = "0") }
        form.amountError shouldBe "The amount of a transfer must be greater than zero"
        viewModel.edit { it.copy(amount = "1000000000") }
        form.amountError shouldBe "A SEPA credit transfer cannot exceed 999999999.99 EUR"
        viewModel.edit { it.copy(amount = "12.50") }
        form.amountError.shouldBeNull()
    }

    @Test
    fun `warns when the amount exceeds the balance of the account, before the user submits it`() {
        viewModel.refresh()

        viewModel.edit { it.copy(amount = "500.01") }

        viewModel.state.value.balanceWarning shouldBe
            "More than the 500.00 EUR available: submitting this transfer will be refused"
    }

    @Test
    fun `validates the execution date, the references and the remittance information`() {
        viewModel.refresh()

        viewModel.edit { it.copy(executionDate = "2026-12-18", endToEndId = "/INV", remittance = "Factura nº 7") }

        form.executionDateError shouldBe "The execution date 2026-12-18 is in the past (today is 2026-12-19)"
        form.endToEndIdError shouldBe "End-to-end id cannot start or end with '/' or contain '//'"
        form.remittanceError shouldBe
            "Remittance information can only use the SEPA character set " +
            "(letters a-z and A-Z, digits and / - ? : ( ) . , ' + space), not 'º'"
        viewModel.edit { it.copy(executionDate = "19/12/2026") }
        form.executionDateError shouldBe "Write the date as YYYY-MM-DD, for example 2026-12-19"
    }

    @Test
    fun `asks for the counterparty and the amount once the form is sent`() {
        viewModel.refresh()

        viewModel.create()

        form.creditorError shouldBe "Choose the counterparty"
        form.amountError shouldBe "Enter the amount"
        app.listTransfers.execute().size shouldBe 0
    }

    @Test
    fun `creates a draft transfer and starts a new form with a new idempotency key`() {
        viewModel.refresh()
        viewModel.edit { it.copy(creditorId = creditor.id, amount = "120.00", remittance = "Invoice 7") }
        var created = 0

        viewModel.create(onCreated = { created++ })

        val transfer =
            app.listTransfers
                .execute()
                .single()
                .transfer
        transfer.status shouldBe TransferStatus.DRAFT
        transfer.idempotencyKey.value shouldBe "key-1"
        transfer.details.endToEndId.value shouldBe "NOTPROVIDED"
        created shouldBe 1
        lastNotice shouldBe "Created a draft transfer of 120.00 EUR to Northwind Traders"
        form.amount shouldBe ""
        form.idempotencyKey shouldNotBe "key-1"
    }

    @Test
    fun `keeps the idempotency key when the same form is sent again after a refusal`() {
        viewModel.refresh()
        viewModel.edit { it.copy(creditorId = creditor.id, amount = "10.00") }
        app.clock.now = app.clock.now.plusSeconds(86_400 * 3)
        viewModel.edit { it.copy(executionDate = "2026-12-20") }

        viewModel.create()

        lastNotice shouldBe "The execution date 2026-12-20 is in the past (today is 2026-12-22)"
        form.idempotencyKey shouldBe "key-1"
    }

    private val invoice = "INVOICE 117 from Northwind Traders, total 1250.50 EUR"

    private fun givenAssistant(fields: Map<String, String>) {
        app.assistantSettings.settings = AssistantSettings(OPENAI_COMPATIBLE, "http://localhost:11434/v1", "m", "")
        app.languageModel.fields = success(fields)
    }

    @Test
    fun `offers to fill in the form from a text only when an assistant is configured`() {
        viewModel.refresh()
        viewModel.state.value.assistantAvailable shouldBe false

        givenAssistant(emptyMap())
        viewModel.refresh()
        viewModel.state.value.assistantAvailable shouldBe true
    }

    @Test
    fun `fills in the form from the assistant's suggestion, leaving the user to review and create it`() {
        givenAssistant(
            mapOf(
                "iban" to creditor.iban.value,
                "amount" to "1250.50",
                "currency" to "EUR",
                "remittance_information" to "Invoice 117",
                "end_to_end_id" to "INV-117",
            ),
        )
        viewModel.refresh()
        viewModel.editInvoiceText(invoice)

        viewModel.suggest()

        form.creditorId shouldBe creditor.id
        form.amount shouldBe "1250.50"
        form.remittance shouldBe "Invoice 117"
        form.endToEndId shouldBe "INV-117"
        form.suggested shouldBe true
        viewModel.state.value.suggestion
            ?.problems
            .shouldBeEmpty()
        app.listTransfers.execute() shouldHaveSize 0
        app.languageModel.prompts
            .single()
            .input shouldBe invoice
    }

    @Test
    fun `shows the problems of a suggestion and lets the form flag the invalid fields`() {
        givenAssistant(mapOf("iban" to "ES9121000418450200051333", "amount" to "1.250,50"))
        viewModel.refresh()
        viewModel.editInvoiceText(invoice)

        viewModel.suggest()

        viewModel.state.value.suggestion
            ?.problems
            ?.map { it.field } shouldBe listOf(SuggestedField.IBAN, SuggestedField.AMOUNT)
        form.creditorId.shouldBeNull()
        form.amountError shouldBe
            "'1.250,50' is not an amount: use digits with an optional '.' and decimals, like 1250.75"
    }

    @Test
    fun `treats an answer it cannot use as an ordinary error, keeping the form as it was`() {
        givenAssistant(emptyMap())
        app.languageModel.fields = failure(ModelError.MalformedAnswer("it holds no JSON object"))
        viewModel.refresh()
        viewModel.edit { it.copy(amount = "10.00") }
        viewModel.editInvoiceText(invoice)

        viewModel.suggest()

        viewModel.state.value.suggestionError shouldBe
            "The assistant's answer could not be read: it holds no JSON object"
        form.amount shouldBe "10.00"
        form.suggested shouldBe false
    }

    @Test
    fun `records in the audit log that the draft came from the suggestion`() {
        givenAssistant(mapOf("iban" to creditor.iban.value, "amount" to "20.00"))
        viewModel.refresh()
        viewModel.editInvoiceText(invoice)
        viewModel.suggest()

        viewModel.create()

        app.auditLog
            .findAll()
            .last()
            .message shouldContain "filled in from the assistant's suggestion"
        viewModel.state.value.invoiceText shouldBe ""
        viewModel.state.value.suggestion
            .shouldBeNull()
    }
}
