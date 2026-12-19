package io.github.dromero001.sepaledger.app

import io.github.dromero001.sepaledger.application.AccountStatementQuery
import io.github.dromero001.sepaledger.application.AddCounterpartyUseCase
import io.github.dromero001.sepaledger.application.ConfigureAssistantUseCase
import io.github.dromero001.sepaledger.application.CreateTransferUseCase
import io.github.dromero001.sepaledger.application.DeliverPaymentFileUseCase
import io.github.dromero001.sepaledger.application.DemoDataLoader
import io.github.dromero001.sepaledger.application.ExplainRejectionUseCase
import io.github.dromero001.sepaledger.application.ExportAuditLogUseCase
import io.github.dromero001.sepaledger.application.ExportPain001BatchUseCase
import io.github.dromero001.sepaledger.application.ListAccountsQuery
import io.github.dromero001.sepaledger.application.ListAuditRecordsQuery
import io.github.dromero001.sepaledger.application.ListCounterpartiesQuery
import io.github.dromero001.sepaledger.application.ListPaymentMessagesQuery
import io.github.dromero001.sepaledger.application.ListTransfersQuery
import io.github.dromero001.sepaledger.application.OpenAccountUseCase
import io.github.dromero001.sepaledger.application.RejectTransferUseCase
import io.github.dromero001.sepaledger.application.SettleTransferUseCase
import io.github.dromero001.sepaledger.application.SubmitTransferUseCase
import io.github.dromero001.sepaledger.application.SuggestTransferUseCase
import io.github.dromero001.sepaledger.application.port.AssistantSettingsSource
import java.time.Clock

/**
 * Everything the user interface can ask of the application: its use cases and queries, the assistant settings and the
 * clock.
 */
class LedgerServices(
    val openAccount: OpenAccountUseCase,
    val addCounterparty: AddCounterpartyUseCase,
    val createTransfer: CreateTransferUseCase,
    val submitTransfer: SubmitTransferUseCase,
    val exportBatch: ExportPain001BatchUseCase,
    val deliverPaymentFile: DeliverPaymentFileUseCase,
    val settleTransfer: SettleTransferUseCase,
    val rejectTransfer: RejectTransferUseCase,
    val exportAuditLog: ExportAuditLogUseCase,
    val listAccounts: ListAccountsQuery,
    val accountStatement: AccountStatementQuery,
    val listCounterparties: ListCounterpartiesQuery,
    val listTransfers: ListTransfersQuery,
    val listPaymentMessages: ListPaymentMessagesQuery,
    val listAuditRecords: ListAuditRecordsQuery,
    val demoData: DemoDataLoader,
    val explainRejection: ExplainRejectionUseCase,
    val suggestTransfer: SuggestTransferUseCase,
    val configureAssistant: ConfigureAssistantUseCase,
    /** The assistant settings, read-only: only [configureAssistant] changes them. */
    val assistantSettings: AssistantSettingsSource,
    val clock: Clock,
)
