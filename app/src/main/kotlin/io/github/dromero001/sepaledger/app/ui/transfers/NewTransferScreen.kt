package io.github.dromero001.sepaledger.app.ui.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.common.ChoiceField
import io.github.dromero001.sepaledger.app.ui.common.FormField
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.TransferSuggestion
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation

@Composable
fun NewTransferScreen(
    viewModel: NewTransferViewModel,
    onCreated: () -> Unit,
    onCancel: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val form = state.form

    Column {
        ScreenHeader(
            "New transfer",
            "A SEPA credit transfer in euros. It is created as a draft; submitting it reserves the funds.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(
                Modifier.widthIn(max = 760.dp).weight(1f, fill = false),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChoiceField(
                        label = "From (debtor account)",
                        options = state.accounts,
                        selected = state.accounts.firstOrNull { it.account.id == form.debtorId },
                        optionText = {
                            "${it.account.name}  ·  ${it.account.iban.formatted()}  ·  ${it.balance.display()}"
                        },
                        onSelect = { choice -> viewModel.edit { it.copy(debtorId = choice.account.id) } },
                        error = form.debtorError,
                        tag = "transfer-debtor",
                    )
                    ChoiceField(
                        label = "To (counterparty)",
                        options = state.counterparties,
                        selected = state.counterparties.firstOrNull { it.id == form.creditorId },
                        optionText = { "${it.name}  ·  ${it.iban.formatted()}" },
                        onSelect = { choice -> viewModel.edit { it.copy(creditorId = choice.id) } },
                        error = form.creditorError,
                        tag = "transfer-creditor",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FormField(
                            "Amount (EUR)",
                            form.amount,
                            { v -> viewModel.edit { it.copy(amount = v) } },
                            form.amountError,
                            "transfer-amount",
                            Modifier.weight(1f),
                            placeholder = "1250.00",
                            supportingText = state.balanceWarning,
                        )
                        FormField(
                            "Execution date",
                            form.executionDate,
                            { v -> viewModel.edit { it.copy(executionDate = v) } },
                            form.executionDateError,
                            "transfer-date",
                            Modifier.weight(1f),
                            placeholder = "YYYY-MM-DD",
                        )
                    }
                    FormField(
                        "End-to-end id (optional)",
                        form.endToEndId,
                        { v -> viewModel.edit { it.copy(endToEndId = v) } },
                        form.endToEndIdError,
                        "transfer-end-to-end-id",
                        placeholder = "NOTPROVIDED",
                        supportingText = "Your reference, passed unchanged to the counterparty's bank",
                    )
                    FormField(
                        "Remittance information (optional)",
                        form.remittance,
                        { v -> viewModel.edit { it.copy(remittance = v) } },
                        form.remittanceError,
                        "transfer-remittance",
                        supportingText = "${form.remittance.trim().length} / $REMITTANCE_LENGTH characters",
                    )
                    Text(
                        "Idempotency key ${form.idempotencyKey}: sending this form twice still creates a single " +
                            "transfer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { viewModel.create(onCreated) },
                            modifier = Modifier.testTag("create-transfer"),
                        ) {
                            Text("Create draft")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
            }
            FillFromText(state, viewModel, Modifier.width(400.dp))
        }
    }
}

/** The assistant's card: paste an invoice and let the assistant fill in the form, or a hint while there is none. */
@Composable
private fun FillFromText(
    state: NewTransferState,
    viewModel: NewTransferViewModel,
    modifier: Modifier = Modifier,
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Fill in from an invoice",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!state.assistantAvailable) {
                Text(
                    "Paste an invoice and let an AI assistant fill in this form for you to review. It is optional: " +
                        "configure one under Assistant, a cloud API or a model on this computer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("suggest-hint"),
                )
                return@Column
            }
            OutlinedTextField(
                value = state.invoiceText,
                onValueChange = viewModel::editInvoiceText,
                label = { Text("Invoice text") },
                placeholder = { Text("Paste the invoice or payment request") },
                minLines = 6,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth().testTag("invoice-text"),
            )
            Text(
                "The pasted text is sent to the assistant you configured; nothing else is.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = viewModel::suggest,
                enabled = !state.suggesting && state.invoiceText.isNotBlank(),
                modifier = Modifier.testTag("suggest-transfer"),
            ) { Text(if (state.suggesting) "Reading the text..." else "Suggest the fields") }
            state.suggestionError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            state.suggestion?.let { SuggestionReview(it) }
        }
    }
}

@Composable
private fun SuggestionReview(suggestion: TransferSuggestion) {
    Column(Modifier.testTag("suggestion-review"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Filled in from the assistant's suggestion: review every field before creating the draft.",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (suggestion.problems.isEmpty()) {
            Text("Every field passed the checks.", style = MaterialTheme.typography.bodySmall)
        }
        suggestion.problems.forEach { problem ->
            Text(
                "${problem.field.label}: ${problem.message}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private const val REMITTANCE_LENGTH = RemittanceInformation.MAX_LENGTH
