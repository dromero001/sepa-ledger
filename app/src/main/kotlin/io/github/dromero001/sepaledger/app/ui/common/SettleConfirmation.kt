package io.github.dromero001.sepaledger.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId

/**
 * Asks before a transfer is settled: its money then leaves our books for good. It names the transfer and, when the
 * settlement comes from a bank statement, the entry that shows it; Cancel has the focus, so Enter does not settle.
 */
@Composable
fun SettleConfirmationDialog(
    creditor: String,
    amount: Money,
    endToEndId: EndToEndId,
    bankEntry: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancel.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settle the transfer to $creditor?") },
        text = {
            Column(
                Modifier.width(520.dp).semantics(mergeDescendants = true) {}.testTag("settle-confirmation"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("${amount.display()} to $creditor, end-to-end id $endToEndId.")
                bankEntry?.let { Text("As booked in $it.") }
                Text(
                    "Settling moves the money out of our books for good. Do it only when the bank has executed the " +
                        "transfer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("confirm-settle")) { Text("Settle transfer") }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.focusRequester(cancel).testTag("cancel-settle"),
            ) { Text("Cancel") }
        },
    )
}
