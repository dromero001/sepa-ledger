package io.github.dromero001.sepaledger.app.ui.audit

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.ExportAuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.file.Path

data class AuditLogState(
    val records: List<AuditRecord> = emptyList(),
    /** Only the records with this result, or all of them. */
    val filter: AuditResult? = null,
) {
    val visibleRecords: List<AuditRecord> get() =
        filter?.let { result -> records.filter { it.result == result } }
            ?: records
}

/** The audit log screen: every command with who, when, what and how it went, and its export to CSV. */
class AuditLogViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(AuditLogState())
    val state: StateFlow<AuditLogState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            val records = services.listAuditRecords.execute()
            mutableState.update { it.copy(records = records) }
        }

    fun showOnly(result: AuditResult?) = mutableState.update { it.copy(filter = result) }

    fun export(destination: Path) =
        perform {
            try {
                services.exportAuditLog.execute(ExportAuditLog(destination)).report {
                    "Exported ${it.records} audit records to ${it.destination}"
                }
            } finally {
                refresh()
            }
        }
}
