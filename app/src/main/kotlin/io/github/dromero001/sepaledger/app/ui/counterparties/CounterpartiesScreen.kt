package io.github.dromero001.sepaledger.app.ui.counterparties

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
import io.github.dromero001.sepaledger.app.ui.common.Badge
import io.github.dromero001.sepaledger.app.ui.common.CodeText
import io.github.dromero001.sepaledger.app.ui.common.EmptyState
import io.github.dromero001.sepaledger.app.ui.common.FormField
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.domain.account.Counterparty

@Composable
fun CounterpartiesScreen(viewModel: CounterpartiesViewModel) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Column {
        ScreenHeader(
            "Counterparties",
            "The counterparties our transfers pay. Within SEPA the IBAN alone identifies the bank.",
        ) {
            Button(onClick = viewModel::startAdding, modifier = Modifier.testTag("add-counterparty")) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Add counterparty", Modifier.padding(start = 8.dp))
            }
        }
        if (state.loaded && state.counterparties.isEmpty()) {
            EmptyState("No counterparties yet", "Add the people and companies you pay, with their IBAN.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.counterparties, key = { it.id.value }) { CounterpartyCard(it) }
        }
    }
    state.form?.let { form ->
        AddCounterpartyDialog(form, viewModel::editForm, viewModel::submitAdding, viewModel::cancelAdding)
    }
}

@Composable
private fun CounterpartyCard(counterparty: Counterparty) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    counterparty.name.value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                CodeText(counterparty.iban.formatted())
                val address =
                    counterparty.address?.let { a ->
                        listOfNotNull(
                            listOfNotNull(a.streetName, a.buildingNumber).joinToString(" ").ifBlank {
                                null
                            },
                            a.postCode,
                            a.townName,
                            a.country,
                        ).joinToString(", ")
                    }
                Text(
                    listOfNotNull(
                        counterparty.bic?.let { "BIC $it" } ?: "No BIC (not needed within SEPA)",
                        address,
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!counterparty.iban.isInEea) {
                Badge(
                    "Outside the EEA",
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun AddCounterpartyDialog(
    form: AddCounterpartyForm,
    onChange: ((AddCounterpartyForm) -> AddCounterpartyForm) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add counterparty") },
        text = {
            Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FormField(
                    "Name",
                    form.name,
                    { v -> onChange { it.copy(name = v) } },
                    form.nameError,
                    "counterparty-name",
                )
                FormField(
                    "IBAN",
                    form.iban,
                    { v -> onChange { it.copy(iban = v) } },
                    form.ibanError,
                    "counterparty-iban",
                )
                FormField(
                    "BIC (optional)",
                    form.bic,
                    { v -> onChange { it.copy(bic = v) } },
                    form.bicError,
                    "counterparty-bic",
                )
                AddressFields(
                    form.address,
                    form.addressError,
                    { a -> onChange { it.copy(address = a) } },
                    "counterparty-address",
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm-add-counterparty"),
            ) { Text("Add counterparty") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
