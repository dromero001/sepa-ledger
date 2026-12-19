package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.app.ui.common.optional
import io.github.dromero001.sepaledger.application.AccountOverview
import io.github.dromero001.sepaledger.application.CreateTransfer
import io.github.dromero001.sepaledger.application.SuggestTransfer
import io.github.dromero001.sepaledger.application.SuggestedField
import io.github.dromero001.sepaledger.application.TransferSuggestion
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.getOrNull
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

data class NewTransferState(
    val accounts: List<AccountOverview> = emptyList(),
    val counterparties: List<Counterparty> = emptyList(),
    val form: NewTransferForm = NewTransferForm(idempotencyKey = "", today = LocalDate.MIN),
    /** Whether an assistant is configured, so that it can fill in the form from a pasted text. */
    val assistantAvailable: Boolean = false,
    /** The text, such as an invoice, the assistant is asked to read. */
    val invoiceText: String = "",
    val suggesting: Boolean = false,
    /** The last suggestion used to fill in the form, with the problems the user must look at. */
    val suggestion: TransferSuggestion? = null,
    /** Why the assistant gave no suggestion. */
    val suggestionError: String? = null,
) {
    /** A warning, not an error: the transfer can be created, but submitting it would be refused. */
    val balanceWarning: String?
        get() {
            val balance = accounts.firstOrNull { it.account.id == form.debtorId }?.balance ?: return null
            val amount = form.parsedAmount() ?: return null
            return if (amount.amount > balance.amount) {
                "More than the ${balance.display()} available: submitting this transfer will be refused"
            } else {
                null
            }
        }
}

/**
 * The fields of the new transfer form. Every field is checked by the same domain rules the use case applies, so the
 * user sees the problem while typing; the idempotency key is chosen when the form opens and kept until the transfer
 * is created, so sending the same form twice can never create two transfers.
 */
data class NewTransferForm(
    val debtorId: AccountId? = null,
    val creditorId: CounterpartyId? = null,
    val amount: String = "",
    val endToEndId: String = "",
    val remittance: String = "",
    val executionDate: String = "",
    val idempotencyKey: String,
    val today: LocalDate,
    val submitted: Boolean = false,
    /** Whether the form was filled in from the assistant's suggestion, which the audit log records. */
    val suggested: Boolean = false,
) {
    val debtorError: String? get() = if (submitted && debtorId == null) "Choose the account to pay from" else null
    val creditorError: String? get() = if (submitted && creditorId == null) "Choose the counterparty" else null
    val amountError: String? get() = required(amount, "Enter the amount") { amountMessage() }
    val executionDateError: String? get() = required(executionDate, "Enter the execution date") { dateMessage() }
    val endToEndIdError: String? get() = optional(endToEndId, EndToEndId::parse).messageOrNull()
    val remittanceError: String? get() = optional(remittance, RemittanceInformation::parse).messageOrNull()

    val isValid: Boolean get() = command() != null

    fun parsedAmount(): Money? =
        Money.parse(amount.trim(), EUR).getOrNull()?.let { Transfer.checkAmount(it).getOrNull() }

    fun command(): CreateTransfer? =
        CreateTransfer(
            idempotencyKey = IdempotencyKey.parse(idempotencyKey).getOrNull() ?: return null,
            debtorAccountId = debtorId ?: return null,
            creditorId = creditorId ?: return null,
            amount = parsedAmount() ?: return null,
            endToEndId = optional(endToEndId, EndToEndId::parse).getOrElse { return null },
            remittanceInformation = optional(remittance, RemittanceInformation::parse).getOrElse { return null },
            requestedExecutionDate = parsedDate()?.takeIf { dateMessage() == null } ?: return null,
            suggestedByAssistant = suggested,
        )

    private fun required(
        text: String,
        missing: String,
        message: () -> String?,
    ): String? =
        when {
            text.isNotBlank() -> message()
            submitted -> missing
            else -> null
        }

    private fun amountMessage(): String? {
        val money = Money.parse(amount.trim(), EUR).getOrElse { return it.message }
        return Transfer.checkAmount(money).messageOrNull()
    }

    private fun dateMessage(): String? {
        val date = parsedDate() ?: return "Write the date as YYYY-MM-DD, for example $today"
        return Transfer.checkExecutionDate(date, today).messageOrNull()
    }

    private fun parsedDate(): LocalDate? =
        try {
            LocalDate.parse(executionDate.trim())
        } catch (_: DateTimeParseException) {
            null
        }

    private fun Outcome<DomainError, *>.messageOrNull(): String? = (this as? Outcome.Failure)?.error?.message
}

/** The new transfer screen: creates draft transfers from the form. */
class NewTransferViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
    private val newKey: () -> String = { UUID.randomUUID().toString() },
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(NewTransferState())
    val state: StateFlow<NewTransferState> = mutableState.asStateFlow()

    /** Reads the accounts and counterparties; the form keeps what the user has typed, or starts afresh. */
    fun refresh() =
        perform {
            val accounts = services.listAccounts.execute()
            val counterparties = services.listCounterparties.execute()
            val assistantAvailable = services.assistantSettings.load().isConfigured
            mutableState.update { state ->
                val form = if (state.form.idempotencyKey.isEmpty()) newForm(accounts) else state.form
                state.copy(
                    accounts = accounts,
                    counterparties = counterparties,
                    form = form,
                    assistantAvailable = assistantAvailable,
                )
            }
        }

    fun edit(change: (NewTransferForm) -> NewTransferForm) = mutableState.update { it.copy(form = change(it.form)) }

    fun create(onCreated: () -> Unit = {}) {
        val command = mutableState.value.form.command()
        if (command == null) {
            edit { it.copy(submitted = true) }
            return
        }
        perform {
            val creditor = mutableState.value.counterparties.firstOrNull { it.id == command.creditorId }
            val created =
                services.createTransfer.execute(command).report {
                    "Created a draft transfer of ${it.details.amount.display()} to ${creditor?.name}"
                }
            if (created != null) {
                mutableState.update {
                    it.copy(form = newForm(it.accounts), invoiceText = "", suggestion = null, suggestionError = null)
                }
                onCreated()
            }
        }
    }

    fun editInvoiceText(text: String) = mutableState.update { it.copy(invoiceText = text) }

    /**
     * Asks the assistant to read the pasted text and fills in the form with what it found. Nothing is created: the
     * form's own validation flags the fields the domain refuses, and the user creates the draft as usual.
     */
    fun suggest() {
        val text = mutableState.value.invoiceText
        mutableState.update { it.copy(suggesting = true, suggestionError = null) }
        perform {
            when (val outcome = services.suggestTransfer.execute(SuggestTransfer(text))) {
                is Outcome.Success -> {
                    apply(outcome.value)
                }

                is Outcome.Failure -> {
                    mutableState.update {
                        it.copy(
                            suggesting = false,
                            suggestionError = outcome.error.message,
                        )
                    }
                }
            }
        }
    }

    private fun apply(suggestion: TransferSuggestion) =
        mutableState.update { state ->
            state.copy(
                suggesting = false,
                suggestion = suggestion,
                form =
                    state.form.copy(
                        creditorId = suggestion.counterparty?.id,
                        amount = suggestion.text(SuggestedField.AMOUNT).orEmpty(),
                        endToEndId = suggestion.text(SuggestedField.END_TO_END_ID).orEmpty(),
                        remittance = suggestion.text(SuggestedField.REMITTANCE_INFORMATION).orEmpty(),
                        suggested = true,
                    ),
            )
        }

    private fun newForm(accounts: List<AccountOverview>): NewTransferForm {
        val today = LocalDate.now(services.clock)
        return NewTransferForm(
            debtorId = accounts.firstOrNull()?.account?.id,
            executionDate = today.toString(),
            idempotencyKey = newKey(),
            today = today,
        )
    }
}
