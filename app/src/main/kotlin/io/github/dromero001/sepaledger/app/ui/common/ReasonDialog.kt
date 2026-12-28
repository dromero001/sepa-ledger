package io.github.dromero001.sepaledger.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.RejectReason

/** Asks why a bank rejected or returned a transfer, among the ISO 20022 reasons, starting at [initial]. */
@Composable
fun ReasonDialog(
    title: String,
    confirm: String,
    confirmTag: String,
    onConfirm: (RejectReason) -> Unit,
    onDismiss: () -> Unit,
    initial: RejectReason = RejectReason.NOT_SPECIFIED_REASON_AGENT_GENERATED,
    explanation: @Composable () -> Unit = {},
) {
    var reason by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.width(520.dp).heightIn(max = 420.dp)) {
                item { explanation() }
                items(RejectReason.entries) { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { reason = option }.testTag("reason-${option.code}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == option, onClick = { reason = option })
                        Text("${option.code}  ${option.description}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(reason) }, modifier = Modifier.testTag(confirmTag)) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for the reason of a return before recording it, naming the bank entry that shows it, if any. */
@Composable
fun ReturnDialog(
    creditor: String,
    amount: Money,
    bankEntry: String?,
    onReturn: (RejectReason) -> Unit,
    onDismiss: () -> Unit,
    initial: RejectReason? = null,
) = ReasonDialog(
    title = "Record the return from $creditor?",
    confirm = "Record return",
    confirmTag = "confirm-return",
    onConfirm = onReturn,
    onDismiss = onDismiss,
    initial = initial ?: RejectReason.NOT_SPECIFIED_REASON_AGENT_GENERATED,
) {
    Column(
        Modifier.padding(bottom = 8.dp).testTag("return-confirmation"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            "The whole ${amount.display()} comes back into the account. Do it only when the bank has returned it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        bankEntry?.let { Text("As booked in $it.", style = MaterialTheme.typography.bodyMedium) }
    }
}
