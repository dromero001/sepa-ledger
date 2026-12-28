package io.github.dromero001.sepaledger.app

import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.TestApplication

/** The services of an in-memory [TestApplication], for view model and UI tests. */
fun TestApplication.services(): LedgerServices =
    LedgerServices(
        openAccount = openAccount,
        addCounterparty = addCounterparty,
        createTransfer = createTransfer,
        submitTransfer = submitTransfer,
        exportBatch = exportBatch,
        deliverPaymentFile = deliverPaymentFile,
        settleTransfer = settleTransfer,
        rejectTransfer = rejectTransfer,
        discardDraft = discardDraft,
        returnTransfer = returnTransfer,
        exportAuditLog = exportAuditLog,
        importBankStatement = importBankStatement,
        listAccounts = listAccounts,
        accountStatement = accountStatement,
        listCounterparties = listCounterparties,
        listTransfers = listTransfers,
        findTransfer = findTransfer,
        listPaymentMessages = listPaymentMessages,
        listAuditRecords = listAuditRecords,
        listBankStatements = listBankStatements,
        reconcileBankStatement = reconcileBankStatement,
        demoData = demoData,
        explainRejection = explainRejection,
        suggestTransfer = suggestTransfer,
        configureAssistant = configureAssistant,
        assistantSettings = assistantSettings,
        clock = clock,
    )

/** What every view model test needs: an in-memory application, its services, the notices and an immediate worker. */
open class ViewModelTest {
    val app = TestApplication()
    val services = app.services()
    val notices = Notices()
    val worker = Worker.Immediate

    val lastNotice: String? get() = notices.current.value?.text
    val lastNoticeIsError: Boolean get() = notices.current.value?.isError == true
}
