package io.github.dromero001.sepaledger.app.ui.statements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.FileDialogs
import io.github.dromero001.sepaledger.app.ui.common.AmountText
import io.github.dromero001.sepaledger.app.ui.common.Badge
import io.github.dromero001.sepaledger.app.ui.common.CodeText
import io.github.dromero001.sepaledger.app.ui.common.EmptyState
import io.github.dromero001.sepaledger.app.ui.common.LocalZone
import io.github.dromero001.sepaledger.app.ui.common.ReturnDialog
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.app.ui.common.SettleConfirmationDialog
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.BankStatementOverview
import io.github.dromero001.sepaledger.application.BankStatementReconciliation
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal

@Composable
fun BankStatementsScreen(
    viewModel: BankStatementsViewModel,
    fileDialogs: FileDialogs,
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Column {
        ScreenHeader(
            "Bank statements",
            "Import a camt.053 statement from the bank. Matches are only proposed: you settle each transfer.",
        ) {
            Button(
                onClick = {
                    fileDialogs
                        .chooseFileToOpen(
                            "Import a camt.053 bank statement",
                        )?.let(viewModel::importFrom)
                },
                modifier = Modifier.testTag("import-statement"),
            ) { Text("Import camt.053...") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) {
                val selected = state.selected
                when {
                    selected != null -> {
                        Reconciliation(
                            selected,
                            onSettle = viewModel::startSettling,
                            onReturn = viewModel::startReturning,
                        )
                    }

                    state.loaded -> {
                        EmptyState(
                            "No bank statements yet",
                            "Import the camt.053.001.08 file your bank gives you for one of your accounts. " +
                                "Each booked entry is matched against the transfers you sent.",
                        )
                    }
                }
            }
            ImportedStatements(
                statements = state.statements,
                selected = state.selected,
                onOpen = viewModel::open,
                modifier = Modifier.width(330.dp),
            )
        }
    }
    state.settling?.let { settling ->
        val transfer = settling.match.transfer.details
        SettleConfirmationDialog(
            creditor = settling.creditor.name.value,
            amount = transfer.amount,
            endToEndId = transfer.endToEndId,
            bankEntry = settling.entry.toString(),
            onConfirm = viewModel::confirmSettling,
            onDismiss = viewModel::cancelSettling,
        )
    }
    state.returning?.let { returning ->
        ReturnDialog(
            creditor = returning.creditor.name.value,
            amount = returning.proposal.transfer.details.amount,
            bankEntry = returning.entry.toString(),
            onReturn = viewModel::recordReturn,
            onDismiss = viewModel::cancelReturning,
            initial = returning.proposal.reason,
        )
    }
}

@Composable
private fun Reconciliation(
    reconciliation: BankStatementReconciliation,
    onSettle: (ReconciliationProposal.Match) -> Unit,
    onReturn: (ReconciliationProposal.ReturnToRecord) -> Unit,
) {
    val statement = reconciliation.statement
    val counts = ProposalCounts.of(reconciliation.proposals)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Statement ${statement.statementId} of ${reconciliation.account.name}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        CodeText(reconciliation.account.iban.formatted())
        Text(
            "Created by the bank ${statement.createdAt.display(LocalZone.current)}  ·  " +
                "${counts.toSettle} to settle, ${counts.alreadySettled} already settled, " +
                counts.returns +
                "${counts.mismatches} ${if (counts.mismatches == 1) "mismatch" else "mismatches"}, " +
                "${counts.unmatched} unmatched",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(reconciliation.proposals) { index, proposal ->
                ProposalRow(index, proposal, onSettle, onReturn)
            }
        }
    }
}

@Composable
private fun ProposalRow(
    index: Int,
    proposal: ReconciliationProposal,
    onSettle: (ReconciliationProposal.Match) -> Unit,
    onReturn: (ReconciliationProposal.ReturnToRecord) -> Unit,
) {
    val entry = proposal.entry
    Card(
        Modifier.fillMaxWidth().testTag("proposal-$index"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ProposalBadge(proposal)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    entry.creditorName ?: entry.remittanceInformation ?: entry.reference ?: "Entry without details",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    listOfNotNull(
                        entry.bookingDate?.let { "Booked $it" } ?: "Not booked",
                        entry.endToEndId?.let { "End-to-end id $it" },
                        entry.creditorAccount?.let { "To $it" },
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    reason(proposal),
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (proposal is ReconciliationProposal.Mismatch) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            val signed = if (entry.direction == EntryDirection.DEBIT) -entry.amount else entry.amount
            AmountText(signed, Modifier.width(150.dp), signed = true)
            Box(Modifier.width(120.dp).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                if (proposal is ReconciliationProposal.Match) {
                    FilledTonalButton(
                        onClick = { onSettle(proposal) },
                        modifier = Modifier.testTag("settle-$index"),
                    ) { Text("Settle") }
                }
                if (proposal is ReconciliationProposal.ReturnToRecord) {
                    FilledTonalButton(
                        onClick = { onReturn(proposal) },
                        modifier = Modifier.testTag("return-$index"),
                    ) { Text("Record") }
                }
            }
        }
    }
}

@Composable
private fun ProposalBadge(proposal: ReconciliationProposal) {
    val scheme = MaterialTheme.colorScheme
    val (text, colors) =
        when (proposal) {
            is ReconciliationProposal.Match -> {
                "To settle" to (scheme.tertiaryContainer to scheme.onTertiaryContainer)
            }

            is ReconciliationProposal.AlreadySettled -> {
                "Already settled" to (scheme.secondaryContainer to scheme.onSecondaryContainer)
            }

            is ReconciliationProposal.ReturnToRecord -> {
                "Returned" to (scheme.tertiaryContainer to scheme.onTertiaryContainer)
            }

            is ReconciliationProposal.AlreadyReturned -> {
                "Already returned" to (scheme.secondaryContainer to scheme.onSecondaryContainer)
            }

            is ReconciliationProposal.Mismatch -> {
                "Mismatch" to (scheme.errorContainer to scheme.onErrorContainer)
            }

            is ReconciliationProposal.Unmatched -> {
                "Unmatched" to (scheme.surfaceVariant to scheme.onSurfaceVariant)
            }
        }
    val (container: Color, content: Color) = colors
    Badge(text, container, content, Modifier.width(124.dp))
}

/** Why the proposal is what it is, in the words of the domain. */
private fun reason(proposal: ReconciliationProposal): String =
    when (proposal) {
        is ReconciliationProposal.Match -> {
            "Agrees with the sent transfer: end-to-end id, amount, creditor account and date"
        }

        is ReconciliationProposal.AlreadySettled -> {
            "The transfer ${proposal.transfer.details.endToEndId} is already settled"
        }

        is ReconciliationProposal.ReturnToRecord -> {
            "The bank gives back the settled transfer" +
                (
                    proposal.entry.returned?.reasonCode?.let { code ->
                        ": $code ${proposal.reason?.description.orEmpty()}"
                    }
                        ?: ""
                )
        }

        is ReconciliationProposal.AlreadyReturned -> {
            "The return of transfer ${proposal.transfer.details.endToEndId} is already recorded"
        }

        is ReconciliationProposal.Mismatch -> {
            proposal.differences.joinToString(". ") { it.description }
        }

        is ReconciliationProposal.Unmatched -> {
            proposal.reason.description
        }
    }

@Composable
private fun ImportedStatements(
    statements: List<BankStatementOverview>,
    selected: BankStatementReconciliation?,
    onOpen: (BankStatementOverview) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Imported statements", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Each file is checked against the official camt.053.001.08 schema and kept as the bank sent it. " +
                    "Importing it again changes nothing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (statements.isEmpty()) Text("No imports yet.", style = MaterialTheme.typography.bodyMedium)
            statements.forEach { overview ->
                val statement = overview.statement
                val isOpen =
                    selected?.statement?.statementId == statement.statementId &&
                        selected.statement.accountId == statement.accountId
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            onOpen(
                                overview,
                            )
                        }.testTag("statement-${statement.statementId}"),
                ) {
                    CodeText(
                        statement.statementId.value,
                        color = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "${overview.account.name}  ·  ${statement.numberOfEntries} entries",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "${statement.fileName}, imported ${statement.importedAt.display(LocalZone.current)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
