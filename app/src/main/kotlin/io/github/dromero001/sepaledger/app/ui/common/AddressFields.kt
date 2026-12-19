package io.github.dromero001.sepaledger.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The optional postal address of a party, which SEPA requires when a bank outside the EEA is involved. */
@Composable
fun AddressFields(
    address: AddressForm,
    error: String?,
    onChange: (AddressForm) -> Unit,
    tag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Postal address (needed only when a bank outside the EEA is involved)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(
                "Street",
                address.streetName,
                { onChange(address.copy(streetName = it)) },
                null,
                "$tag-street",
                Modifier.weight(3f),
            )
            FormField(
                "Number",
                address.buildingNumber,
                { onChange(address.copy(buildingNumber = it)) },
                null,
                "$tag-number",
                Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(
                "Post code",
                address.postCode,
                { onChange(address.copy(postCode = it)) },
                null,
                "$tag-post-code",
                Modifier.weight(1f),
            )
            FormField(
                "Town",
                address.townName,
                { onChange(address.copy(townName = it)) },
                error,
                "$tag-town",
                Modifier.weight(2f),
            )
            FormField(
                "Country",
                address.country,
                { onChange(address.copy(country = it)) },
                null,
                "$tag-country",
                Modifier.weight(1f),
                placeholder = "ES",
            )
        }
    }
}
