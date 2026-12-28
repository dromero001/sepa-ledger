package io.github.dromero001.sepaledger.app.ui.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.FileDialogs
import io.github.dromero001.sepaledger.app.ui.common.AmountText
import io.github.dromero001.sepaledger.app.ui.common.CodeText
import io.github.dromero001.sepaledger.app.ui.common.EmptyState
import io.github.dromero001.sepaledger.app.ui.common.LocalZone
import io.github.dromero001.sepaledger.app.ui.common.ReasonDialog
import io.github.dromero001.sepaledger.app.ui.common.ReturnDialog
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.app.ui.common.SettleConfirmationDialog
import io.github.dromero001.sepaledger.app.ui.common.StatusBadge
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.app.ui.common.label
import io.github.dromero001.sepaledger.application.PaymentMessage
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus

@Composable
fun TransfersScreen(
    viewModel: TransfersViewModel,
    explanations: RejectionExplanationViewModel,
    fileDialogs: FileDialogs,
    onNewTransfer: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val explanation by explanations.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Column {
        ScreenHeader(
            "Transfers",
            "Draft, submit, export as pain.001, then settle, or reject or return with an ISO 20022 reason.",
        ) {
            OutlinedButton(onClick = onNewTransfer, modifier = Modifier.testTag("new-transfer")) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("New transfer", Modifier.padding(start = 8.dp))
            }
            Button(
                onClick = { fileDialogs.chooseFolder("Deliver the pain.001 file to")?.let(viewModel::exportSelected) },
                enabled = state.selected.isNotEmpty(),
                modifier = Modifier.testTag("export-selected"),
            ) { Text("Export selected (${state.selected.size})") }
        }
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = state.filter == null, onClick = { viewModel.filterBy(null) }, label = { Text("All") })
            TransferStatus.entries.forEach { status ->
                FilterChip(
                    selected = state.filter == status,
                    onClick = { viewModel.filterBy(status) },
                    label = { Text(status.label) },
                    modifier = Modifier.testTag("filter-${status.name}"),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) {
                if (state.loaded && state.transfers.isEmpty()) {
                    EmptyState("No transfers here", "Create a transfer, or choose another status above.")
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.transfers, key = { it.transfer.id.value }) { overview ->
                        TransferRow(
                            overview = overview,
                            selected = overview.transfer.id in state.selected,
                            onToggle = { viewModel.toggleSelection(overview.transfer.id) },
                            onSubmit = { viewModel.submit(overview.transfer.id) },
                            onSettle = { viewModel.startSettling(overview.transfer.id) },
                            onReject = { viewModel.startRejecting(overview.transfer.id) },
                            onDiscard = { viewModel.startDiscarding(overview.transfer.id) },
                            onReturn = { viewModel.startReturning(overview.transfer.id) },
                            onExplain = { explanations.explain(overview) },
                        )
                    }
                }
            }
            PaymentFiles(
                messages = state.messages,
                onDeliver = { message ->
                    fileDialogs
                        .chooseFolder(
                            "Deliver ${message.messageId}.xml to",
                        )?.let { viewModel.deliver(message.messageId, it) }
                },
                modifier = Modifier.width(330.dp),
            )
        }
    }
    state.settling?.let { overview ->
        SettleConfirmationDialog(
            creditor = overview.creditor.name.value,
            amount = overview.transfer.details.amount,
            endToEndId = overview.transfer.details.endToEndId,
            bankEntry = null,
            onConfirm = viewModel::confirmSettling,
            onDismiss = viewModel::cancelSettling,
        )
    }
    state.rejecting?.let { overview ->
        RejectDialog(overview, onReject = viewModel::reject, onDismiss = viewModel::cancelRejecting)
    }
    state.discarding?.let { overview ->
        DiscardDialog(overview, onDiscard = viewModel::confirmDiscarding, onDismiss = viewModel::cancelDiscarding)
    }
    state.returning?.let { overview ->
        ReturnDialog(
            creditor = overview.creditor.name.value,
            amount = overview.transfer.details.amount,
            bankEntry = null,
            onReturn = viewModel::recordReturn,
            onDismiss = viewModel::cancelReturning,
        )
    }
    explanation?.let { ExplanationDialog(it, onAsk = explanations::askAssistant, onDismiss = explanations::close) }
}

@Composable
private fun TransferRow(
    overview: TransferOverview,
    selected: Boolean,
    onToggle: () -> Unit,
    onSubmit: () -> Unit,
    onSettle: () -> Unit,
    onReject: () -> Unit,
    onDiscard: () -> Unit,
    onReturn: () -> Unit,
    onExplain: () -> Unit,
) {
    val transfer = overview.transfer
    val details = transfer.details
    Card(
        Modifier.fillMaxWidth().testTag("transfer-${details.endToEndId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (transfer.status == TransferStatus.SUBMITTED) {
                    Checkbox(checked = selected, onCheckedChange = {
                        onToggle()
                    }, modifier = Modifier.testTag("select-${details.endToEndId}"))
                }
            }
            StatusBadge(transfer.status)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    overview.creditor.name.value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                CodeText(overview.creditor.iban.formatted())
                Text(
                    "From ${overview.debtor.name}  ·  End-to-end id ${details.endToEndId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                details.remittanceInformation?.let { remittance ->
                    Text(
                        remittance.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    listOfNotNull(
                        "Execution ${details.requestedExecutionDate}",
                        transfer.messageId?.let { "Message $it" },
                        (transfer.rejectReason ?: transfer.returnReason)?.let { "Reason ${it.code} ${it.description}" },
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AmountText(details.amount, Modifier.width(170.dp))
            Row(
                Modifier.width(250.dp).padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                when (transfer.status) {
                    TransferStatus.DRAFT -> {
                        TextButton(
                            onClick = onDiscard,
                            modifier = Modifier.testTag("discard-${details.endToEndId}"),
                        ) { Text("Discard") }
                        FilledTonalButton(
                            onClick = onSubmit,
                            modifier = Modifier.testTag("submit-${details.endToEndId}"),
                        ) {
                            Text("Submit")
                        }
                    }

                    TransferStatus.SUBMITTED -> {
                        TextButton(onClick = onReject) { Text("Reject") }
                    }

                    TransferStatus.SENT -> {
                        TextButton(onClick = onReject) { Text("Reject") }
                        FilledTonalButton(
                            onClick = onSettle,
                            modifier = Modifier.testTag("settle-${details.endToEndId}"),
                        ) {
                            Text("Mark settled")
                        }
                    }

                    TransferStatus.REJECTED -> {
                        TextButton(
                            onClick = onExplain,
                            modifier = Modifier.testTag("explain-${details.endToEndId}"),
                        ) { Text("Explain") }
                    }

                    TransferStatus.SETTLED -> {
                        TextButton(
                            onClick = onReturn,
                            modifier = Modifier.testTag("return-${details.endToEndId}"),
                        ) { Text("Returned...") }
                    }

                    TransferStatus.DISCARDED, TransferStatus.RETURNED -> {}
                }
            }
        }
    }
}

@Composable
private fun PaymentFiles(
    messages: List<PaymentMessage>,
    onDeliver: (PaymentMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Payment files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Each export is stored as a pain.001.001.09 message, checked against the official schema. " +
                    "Delivering it again always gives the same file and message id.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (messages.isEmpty()) {
                Text("No exports yet.", style = MaterialTheme.typography.bodyMedium)
            }
            messages.forEach { message ->
                Column(Modifier.testTag("message-${message.messageId}")) {
                    CodeText(message.messageId.value, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${message.createdAt.display(LocalZone.current)}  ·  ${message.numberOfTransactions} × " +
                            "${message.controlSum.display()}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        message.deliveredTo?.let { "Delivered to $it" } ?: "Not delivered yet",
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (message.deliveredTo ==
                                null
                            ) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                    TextButton(
                        onClick = { onDeliver(message) },
                        modifier = Modifier.testTag("deliver-${message.messageId}"),
                    ) {
                        Text(if (message.deliveredTo == null) "Deliver file..." else "Deliver again...")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscardDialog(
    overview: TransferOverview,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Discard the draft to ${overview.creditor.name}?") },
    text = {
        Text(
            "${overview.transfer.details.amount.display()}, end-to-end id ${overview.transfer.details.endToEndId}. " +
                "It stays on record as discarded and can never be submitted; no money has moved.",
            Modifier.width(520.dp).testTag("discard-confirmation"),
        )
    },
    confirmButton = {
        Button(onClick = onDiscard, modifier = Modifier.testTag("confirm-discard")) { Text("Discard draft") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Keep it") } },
)

@Composable
private fun SentAlreadyWarning() =
    Text(
        "Reject it only if the bank did. Its payment file is not delivered from here any more, but a file the bank " +
            "already has can still be paid.",
        Modifier.padding(bottom = 8.dp).testTag("sent-already"),
        style = MaterialTheme.typography.bodyMedium,
    )

@Composable
private fun RejectDialog(
    overview: TransferOverview,
    onReject: (RejectReason) -> Unit,
    onDismiss: () -> Unit,
) = ReasonDialog(
    title = "Reject the transfer to ${overview.creditor.name}",
    confirm = "Reject transfer",
    confirmTag = "confirm-reject",
    onConfirm = onReject,
    onDismiss = onDismiss,
    explanation = { if (overview.transfer.status == TransferStatus.SENT) SentAlreadyWarning() },
)

@Composable
private fun ExplanationDialog(
    explanation: RejectionExplanationState,
    onAsk: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reason = checkNotNull(explanation.overview.transfer.rejectReason)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Why the transfer to ${explanation.overview.creditor.name} was rejected") },
        text = {
            Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${reason.code}  ${reason.description}", fontWeight = FontWeight.SemiBold)
                Text(explanation.guide.meaning, modifier = Modifier.testTag("explanation-meaning"))
                Text("What you can do: ${explanation.guide.nextStep}", style = MaterialTheme.typography.bodyMedium)
                AssistantExplanation(explanation)
            }
        },
        confirmButton = {
            if (explanation.assistantAvailable && explanation.assistantAnswer == null) {
                Button(
                    onClick = onAsk,
                    enabled = !explanation.asking,
                    modifier = Modifier.testTag("ask-assistant"),
                ) { Text(if (explanation.asking) "Asking the assistant..." else "Ask the assistant") }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close-explanation"),
            ) { Text("Close") }
        },
    )
}

@Composable
private fun AssistantExplanation(explanation: RejectionExplanationState) {
    val hint = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when {
        explanation.assistantAnswer != null -> {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("The assistant suggests", style = MaterialTheme.typography.labelLarge)
                    Text(explanation.assistantAnswer, modifier = Modifier.testTag("assistant-answer"))
                    Text("A suggestion only: check it before acting. Nothing was changed.", style = hint)
                }
            }
        }

        explanation.assistantError != null -> {
            Text(
                explanation.assistantError,
                color = MaterialTheme.colorScheme.error,
                style = hint,
                modifier = Modifier.testTag("assistant-error"),
            )
        }

        !explanation.assistantAvailable -> {
            Text(
                "For an explanation tailored to this transfer, configure an assistant under Assistant.",
                style = hint,
                color = muted,
                modifier = Modifier.testTag("assistant-hint"),
            )
        }

        else -> {
            Text(
                "The assistant receives the reason code and the facts of the transfer, never names or IBANs.",
                style = hint,
                color = muted,
            )
        }
    }
}
