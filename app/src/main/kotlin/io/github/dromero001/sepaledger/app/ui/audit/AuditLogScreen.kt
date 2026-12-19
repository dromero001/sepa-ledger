package io.github.dromero001.sepaledger.app.ui.audit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.FileDialogs
import io.github.dromero001.sepaledger.app.ui.common.Badge
import io.github.dromero001.sepaledger.app.ui.common.LocalZone
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult

@Composable
fun AuditLogScreen(
    viewModel: AuditLogViewModel,
    fileDialogs: FileDialogs,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Column {
        ScreenHeader(
            "Audit log",
            "Every command, who ran it and how it went, including the refused and the failed ones.",
        ) {
            Button(
                onClick = {
                    fileDialogs
                        .chooseFileToSave(
                            "Export the audit log",
                            "audit-log.csv",
                        )?.let(viewModel::export)
                },
                modifier = Modifier.testTag("export-audit-log"),
            ) { Text("Export CSV...") }
        }
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = state.filter == null, onClick = { viewModel.showOnly(null) }, label = { Text("All") })
            AuditResult.entries.forEach { result ->
                FilterChip(
                    selected = state.filter == result,
                    onClick = { viewModel.showOnly(result) },
                    label = { Text(result.label) },
                )
            }
        }
        HorizontalDivider()
        LazyColumn {
            itemsIndexed(state.visibleRecords) { index, record -> AuditRow(record, shaded = index % 2 == 1) }
        }
    }
}

private val AuditResult.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun AuditRow(
    record: AuditRecord,
    shaded: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) =
        when (record.result) {
            AuditResult.SUCCEEDED -> scheme.secondaryContainer to scheme.onSecondaryContainer
            AuditResult.REJECTED -> scheme.tertiaryContainer to scheme.onTertiaryContainer
            AuditResult.FAILED -> scheme.errorContainer to scheme.onErrorContainer
        }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (shaded) scheme.surfaceContainerLow else scheme.surface, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            record.occurredAt.display(LocalZone.current),
            Modifier.width(150.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(record.user, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
        Text(
            record.command,
            Modifier.width(190.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Badge(record.result.label, container, content, Modifier.width(104.dp))
        Text(
            record.message,
            Modifier.weight(1f).padding(start = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
