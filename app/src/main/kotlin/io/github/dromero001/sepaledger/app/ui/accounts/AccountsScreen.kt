package io.github.dromero001.sepaledger.app.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import io.github.dromero001.sepaledger.app.ui.common.AddressFields
import io.github.dromero001.sepaledger.app.ui.common.AmountText
import io.github.dromero001.sepaledger.app.ui.common.CodeText
import io.github.dromero001.sepaledger.app.ui.common.EmptyState
import io.github.dromero001.sepaledger.app.ui.common.FormField
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.application.AccountOverview
import io.github.dromero001.sepaledger.domain.account.AccountId

@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onOpenAccount: (AccountId) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Column {
        ScreenHeader(
            "Accounts",
            "Balances are derived from the ledger; funds reserved for submitted transfers are already deducted.",
        ) {
            Button(onClick = viewModel::startOpening, modifier = Modifier.testTag("open-account")) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Open account", Modifier.padding(start = 8.dp))
            }
        }
        when {
            !state.loaded -> {}

            state.accounts.isEmpty() -> {
                EmptyState(
                    "No accounts yet",
                    "Open your first account, or load the demo data: two accounts, four counterparties (one in " +
                        "Switzerland, outside the EEA) and transfers in every status.",
                ) {
                    OutlinedButton(onClick = viewModel::startOpening) { Text("Open account") }
                    Button(
                        onClick = viewModel::loadDemoData,
                        enabled = !state.loadingDemoData,
                        modifier = Modifier.testTag("load-demo-data"),
                    ) {
                        Text(if (state.loadingDemoData) "Loading demo data..." else "Load demo data")
                    }
                }
            }

            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.accounts, key = { it.account.id.value }) { overview ->
                        AccountCard(overview, onClick = { onOpenAccount(overview.account.id) })
                    }
                }
            }
        }
    }
    state.form?.let { form ->
        OpenAccountDialog(
            form = form,
            onChange = viewModel::editForm,
            onConfirm = viewModel::submitOpening,
            onDismiss = viewModel::cancelOpening,
        )
    }
}

@Composable
private fun AccountCard(
    overview: AccountOverview,
    onClick: () -> Unit,
) {
    val account = overview.account
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("account-${account.iban}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(account.name.value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                CodeText(account.iban.formatted())
                Text(
                    listOfNotNull("BIC ${account.bic}", account.address?.let { "${it.townName}, ${it.country}" })
                        .joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "Balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AmountText(overview.balance, emphasised = true, modifier = Modifier.width(220.dp))
            }
        }
    }
}

@Composable
private fun OpenAccountDialog(
    form: OpenAccountForm,
    onChange: ((OpenAccountForm) -> OpenAccountForm) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open account") },
        text = {
            Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FormField(
                    "Account holder",
                    form.name,
                    { v -> onChange { it.copy(name = v) } },
                    form.nameError,
                    "account-name",
                )
                FormField(
                    "IBAN",
                    form.iban,
                    { v -> onChange { it.copy(iban = v) } },
                    form.ibanError,
                    "account-iban",
                    placeholder = "ES91 2100 0418 4502 0005 1332",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(
                        "BIC",
                        form.bic,
                        { v -> onChange { it.copy(bic = v) } },
                        form.bicError,
                        "account-bic",
                        Modifier.weight(1f),
                    )
                    FormField(
                        "Opening balance (EUR)",
                        form.openingBalance,
                        { v -> onChange { it.copy(openingBalance = v) } },
                        form.openingBalanceError,
                        "account-opening-balance",
                        Modifier.weight(1f),
                    )
                }
                AddressFields(
                    form.address,
                    form.addressError,
                    { a -> onChange { it.copy(address = a) } },
                    "account-address",
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("confirm-open-account")) { Text("Open account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
