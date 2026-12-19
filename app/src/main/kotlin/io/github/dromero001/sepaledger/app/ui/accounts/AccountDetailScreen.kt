package io.github.dromero001.sepaledger.app.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.common.AmountText
import io.github.dromero001.sepaledger.app.ui.common.LocalZone
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.StatementLine

@Composable
fun AccountDetailScreen(
    viewModel: AccountDetailViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val statement = state.statement

    Column {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            Text("All accounts", Modifier.padding(start = 8.dp))
        }
        if (statement == null) return@Column
        val account = statement.account
        ScreenHeader(account.name.value, "${account.iban.formatted()}  ·  BIC ${account.bic}") {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "Balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AmountText(statement.closingBalance, emphasised = true)
            }
        }
        StatementHeader()
        LazyColumn {
            itemsIndexed(statement.lines, key = { _, line -> line.entryId.value }) { index, line ->
                StatementRow(line, shaded = index % 2 == 1)
            }
        }
    }
}

@Composable
private fun StatementHeader() {
    val style = MaterialTheme.typography.labelLarge
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Booked", Modifier.width(150.dp), style = style, color = color)
        Text("Description", Modifier.weight(1f), style = style, color = color)
        Text(
            "Amount",
            Modifier.width(180.dp),
            style = style,
            color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
        Text(
            "Balance",
            Modifier.width(180.dp),
            style = style,
            color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
    HorizontalDivider()
}

@Composable
private fun StatementRow(
    line: StatementLine,
    shaded: Boolean,
) {
    val background = if (shaded) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    Row(
        Modifier
            .fillMaxWidth()
            .background(background, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            line.bookedAt.display(LocalZone.current),
            Modifier.width(150.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(line.description, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AmountText(line.amount, Modifier.width(180.dp), signed = true)
        Text(
            line.runningBalance.display(),
            Modifier.width(180.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
    }
}
