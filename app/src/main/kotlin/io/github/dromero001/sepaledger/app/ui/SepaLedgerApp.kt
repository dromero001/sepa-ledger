package io.github.dromero001.sepaledger.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.accounts.AccountDetailScreen
import io.github.dromero001.sepaledger.app.ui.accounts.AccountDetailViewModel
import io.github.dromero001.sepaledger.app.ui.accounts.AccountsScreen
import io.github.dromero001.sepaledger.app.ui.accounts.AccountsViewModel
import io.github.dromero001.sepaledger.app.ui.assistant.AssistantSettingsScreen
import io.github.dromero001.sepaledger.app.ui.assistant.AssistantSettingsViewModel
import io.github.dromero001.sepaledger.app.ui.audit.AuditLogScreen
import io.github.dromero001.sepaledger.app.ui.audit.AuditLogViewModel
import io.github.dromero001.sepaledger.app.ui.common.LocalZone
import io.github.dromero001.sepaledger.app.ui.common.NoticeBar
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.counterparties.CounterpartiesScreen
import io.github.dromero001.sepaledger.app.ui.counterparties.CounterpartiesViewModel
import io.github.dromero001.sepaledger.app.ui.statements.BankStatementsScreen
import io.github.dromero001.sepaledger.app.ui.statements.BankStatementsViewModel
import io.github.dromero001.sepaledger.app.ui.theme.SepaLedgerTheme
import io.github.dromero001.sepaledger.app.ui.transfers.NewTransferScreen
import io.github.dromero001.sepaledger.app.ui.transfers.NewTransferViewModel
import io.github.dromero001.sepaledger.app.ui.transfers.RejectionExplanationViewModel
import io.github.dromero001.sepaledger.app.ui.transfers.TransfersScreen
import io.github.dromero001.sepaledger.app.ui.transfers.TransfersViewModel
import java.time.ZoneId
import java.util.UUID

/** The whole application: the navigation rail, the current screen and the message bar. */
@Composable
fun SepaLedgerApp(
    services: LedgerServices,
    fileDialogs: FileDialogs,
    worker: Worker,
    darkTheme: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    navigator: Navigator = remember { Navigator() },
    newIdempotencyKey: () -> String = { UUID.randomUUID().toString() },
) {
    val notices = remember { Notices() }
    val accounts = remember { AccountsViewModel(services, worker, notices) }
    val counterparties = remember { CounterpartiesViewModel(services, worker, notices) }
    val transfers = remember { TransfersViewModel(services, worker, notices) }
    val explanations = remember { RejectionExplanationViewModel(services, worker, notices) }
    val newTransfer = remember { NewTransferViewModel(services, worker, notices, newIdempotencyKey) }
    val auditLog = remember { AuditLogViewModel(services, worker, notices) }
    val bankStatements = remember { BankStatementsViewModel(services, worker, notices) }
    val assistant = remember { AssistantSettingsViewModel(services, worker, notices) }
    var dark by remember(darkTheme) { mutableStateOf(darkTheme) }
    val screen by navigator.current.collectAsState()
    val notice by notices.current.collectAsState()

    SepaLedgerTheme(dark) {
        CompositionLocalProvider(LocalZone provides zone) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Row {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Text(
                            "SEPA\nLedger",
                            modifier = Modifier.padding(vertical = 16.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        RailItem(
                            "Accounts",
                            Icons.Filled.Home,
                            screen is Screen.Accounts || screen is Screen.AccountDetail,
                        ) {
                            navigator.goTo(Screen.Accounts)
                        }
                        RailItem("Counterparties", Icons.Filled.Person, screen == Screen.Counterparties) {
                            navigator.goTo(Screen.Counterparties)
                        }
                        RailItem(
                            "Transfers",
                            Icons.AutoMirrored.Filled.Send,
                            screen == Screen.Transfers || screen == Screen.NewTransfer,
                        ) { navigator.goTo(Screen.Transfers) }
                        RailItem("Bank statements", Icons.Filled.CheckCircle, screen == Screen.BankStatements) {
                            navigator.goTo(Screen.BankStatements)
                        }
                        RailItem("Audit log", Icons.AutoMirrored.Filled.List, screen == Screen.AuditLog) {
                            navigator.goTo(Screen.AuditLog)
                        }
                        RailItem("Assistant", Icons.Filled.Settings, screen == Screen.Assistant) {
                            navigator.goTo(Screen.Assistant)
                        }
                        Spacer(Modifier.weight(1f))
                        Column(Modifier.padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Switch(
                                checked = dark,
                                onCheckedChange = { dark = it },
                                modifier = Modifier.testTag("dark-theme"),
                            )
                            Text("Dark", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.weight(1f).padding(start = 32.dp, end = 32.dp, top = 28.dp)) {
                            when (val current = screen) {
                                Screen.Accounts -> {
                                    AccountsScreen(
                                        accounts,
                                        onOpenAccount = { navigator.goTo(Screen.AccountDetail(it)) },
                                    )
                                }

                                is Screen.AccountDetail -> {
                                    val detail =
                                        remember(current.accountId) {
                                            AccountDetailViewModel(current.accountId, services, worker, notices)
                                        }
                                    AccountDetailScreen(detail, onBack = { navigator.goTo(Screen.Accounts) })
                                }

                                Screen.Counterparties -> {
                                    CounterpartiesScreen(counterparties)
                                }

                                Screen.Transfers -> {
                                    TransfersScreen(
                                        transfers,
                                        explanations,
                                        fileDialogs,
                                        onNewTransfer = { navigator.goTo(Screen.NewTransfer) },
                                    )
                                }

                                Screen.NewTransfer -> {
                                    NewTransferScreen(
                                        newTransfer,
                                        onCreated = { navigator.goTo(Screen.Transfers) },
                                        onCancel = { navigator.goTo(Screen.Transfers) },
                                    )
                                }

                                Screen.BankStatements -> {
                                    BankStatementsScreen(bankStatements, fileDialogs)
                                }

                                Screen.AuditLog -> {
                                    AuditLogScreen(auditLog, fileDialogs)
                                }

                                Screen.Assistant -> {
                                    AssistantSettingsScreen(assistant)
                                }
                            }
                        }
                        NoticeBar(notice, onDismiss = notices::dismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label) },
        modifier = Modifier.testTag("nav-$label"),
    )
}
