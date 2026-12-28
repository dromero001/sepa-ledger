package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.application.AccountStatementQuery
import io.github.dromero001.sepaledger.application.AddCounterpartyUseCase
import io.github.dromero001.sepaledger.application.CommandExecutor
import io.github.dromero001.sepaledger.application.ConfigureAssistantUseCase
import io.github.dromero001.sepaledger.application.CreateTransferUseCase
import io.github.dromero001.sepaledger.application.DeliverPaymentFileUseCase
import io.github.dromero001.sepaledger.application.DemoDataLoader
import io.github.dromero001.sepaledger.application.DiscardDraftUseCase
import io.github.dromero001.sepaledger.application.ExplainRejectionUseCase
import io.github.dromero001.sepaledger.application.ExportAuditLogUseCase
import io.github.dromero001.sepaledger.application.ExportPain001BatchUseCase
import io.github.dromero001.sepaledger.application.FindTransferQuery
import io.github.dromero001.sepaledger.application.ImportBankStatementUseCase
import io.github.dromero001.sepaledger.application.ListAccountsQuery
import io.github.dromero001.sepaledger.application.ListAuditRecordsQuery
import io.github.dromero001.sepaledger.application.ListBankStatementsQuery
import io.github.dromero001.sepaledger.application.ListCounterpartiesQuery
import io.github.dromero001.sepaledger.application.ListPaymentMessagesQuery
import io.github.dromero001.sepaledger.application.ListTransfersQuery
import io.github.dromero001.sepaledger.application.OpenAccountUseCase
import io.github.dromero001.sepaledger.application.ReconcileBankStatementQuery
import io.github.dromero001.sepaledger.application.RejectTransferUseCase
import io.github.dromero001.sepaledger.application.ReturnTransferUseCase
import io.github.dromero001.sepaledger.application.SettleTransferUseCase
import io.github.dromero001.sepaledger.application.SettlementEvidence
import io.github.dromero001.sepaledger.application.StatementReconciler
import io.github.dromero001.sepaledger.application.SubmitTransferUseCase
import io.github.dromero001.sepaledger.application.SuggestTransferUseCase
import io.github.dromero001.sepaledger.application.port.CurrentUser
import io.github.dromero001.sepaledger.infrastructure.assistant.ConfiguredLanguageModel
import io.github.dromero001.sepaledger.infrastructure.assistant.FileAssistantSettingsStore
import io.github.dromero001.sepaledger.infrastructure.iso20022.AtomicPaymentFileWriter
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Reader
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Schema
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Renderer
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import io.github.dromero001.sepaledger.infrastructure.persistence.SqlitePersistence
import java.nio.file.Path
import java.time.Clock

/**
 * The composition root: the only place that knows the real adapters. It plugs the SQLite repositories, the pain.001
 * renderer and file writer, the camt.053 reader, the assistant's model and settings file, random ids, the system clock
 * and the operating system's user into the use cases.
 */
class AppContainer private constructor(
    val services: LedgerServices,
) {
    companion object {
        private const val ASSISTANT_SETTINGS = "assistant.properties"

        /**
         * The system clock in the user's time zone. Instants do not depend on it, but *today* does: in UTC, a transfer
         * made in Madrid after midnight would ask for execution yesterday, which banks refuse.
         */
        fun systemClock(): Clock = Clock.systemDefaultZone()

        /** The database file in the user's application data folder. */
        val defaultDatabase: Path get() = appDataFolder().resolve("sepa-ledger.db")

        /**
         * Opens the ledger in [database]. The audit log records [currentUser] as the one who runs the commands: the
         * operating system's user in the window, or that user through an MCP client.
         */
        @Suppress("LongMethod") // A list, not logic: one entry per use case.
        fun open(
            database: Path = defaultDatabase,
            clock: Clock = systemClock(),
            currentUser: CurrentUser = OsCurrentUser(),
        ): AppContainer {
            val db = SqlitePersistence.open(database)
            val ids = RandomIdGenerator(clock)
            val commands = CommandExecutor(db.transactions, db.auditLog, clock, currentUser)
            val assistant = AssistantServices(db, commands, database.resolveSibling(ASSISTANT_SETTINGS))
            val statements = BankStatementServices(db, clock, commands)
            val openAccount = OpenAccountUseCase(db.accounts, db.ledger, ids, clock, commands)
            val addCounterparty = AddCounterpartyUseCase(db.counterparties, ids, commands)
            val createTransfer =
                CreateTransferUseCase(db.accounts, db.counterparties, db.transfers, ids, clock, commands)
            val submitTransfer = SubmitTransferUseCase(db.transfers, db.ledger, ids, clock, commands)
            val exportBatch = exportBatch(db, ids, clock, commands)
            val settleTransfer =
                SettleTransferUseCase(
                    db.transfers,
                    db.ledger,
                    statements.evidence,
                    db.settlements,
                    ids,
                    clock,
                    commands,
                )
            val rejectTransfer = RejectTransferUseCase(db.transfers, db.ledger, ids, clock, commands)
            val discardDraft = DiscardDraftUseCase(db.transfers, commands)
            val returnTransfer = statements.returnTransfer(ids)
            val demoUseCases =
                DemoDataLoader.UseCases(
                    openAccount,
                    addCounterparty,
                    createTransfer,
                    submitTransfer,
                    exportBatch,
                    settleTransfer,
                    rejectTransfer,
                    discardDraft,
                    returnTransfer,
                )
            val services =
                LedgerServices(
                    openAccount = openAccount,
                    addCounterparty = addCounterparty,
                    createTransfer = createTransfer,
                    submitTransfer = submitTransfer,
                    exportBatch = exportBatch,
                    deliverPaymentFile = deliverPaymentFile(db, clock, commands),
                    settleTransfer = settleTransfer,
                    rejectTransfer = rejectTransfer,
                    discardDraft = discardDraft,
                    returnTransfer = returnTransfer,
                    exportAuditLog = ExportAuditLogUseCase(db.auditLog, FileReportWriter(), commands),
                    importBankStatement = statements.import,
                    listAccounts = ListAccountsQuery(db.transactions, db.accounts, db.ledger),
                    accountStatement = AccountStatementQuery(db.transactions, db.accounts, db.ledger),
                    listCounterparties = ListCounterpartiesQuery(db.transactions, db.counterparties),
                    listTransfers = ListTransfersQuery(db.transactions, db.accounts, db.counterparties, db.transfers),
                    findTransfer =
                        FindTransferQuery(db.transactions, db.accounts, db.counterparties, db.transfers, db.ledger),
                    listPaymentMessages = ListPaymentMessagesQuery(db.transactions, db.paymentMessages),
                    listAuditRecords = ListAuditRecordsQuery(db.transactions, db.auditLog),
                    listBankStatements = statements.list,
                    reconcileBankStatement = statements.reconcile,
                    demoData = DemoDataLoader(db.transactions, db.accounts, db.counterparties, demoUseCases, clock),
                    explainRejection = assistant.explainRejection,
                    suggestTransfer = assistant.suggestTransfer,
                    configureAssistant = assistant.configureAssistant,
                    assistantSettings = assistant.settings,
                    clock = clock,
                )
            return AppContainer(services)
        }

        private fun deliverPaymentFile(
            db: SqlitePersistence,
            clock: Clock,
            commands: CommandExecutor,
        ) = DeliverPaymentFileUseCase(db.paymentMessages, db.transfers, AtomicPaymentFileWriter(), clock, commands)

        private fun exportBatch(
            db: SqlitePersistence,
            ids: RandomIdGenerator,
            clock: Clock,
            commands: CommandExecutor,
        ) = ExportPain001BatchUseCase(
            db.accounts,
            db.counterparties,
            db.transfers,
            db.paymentMessages,
            Pain001Renderer(Pain001Schema.load()),
            ids,
            clock,
            commands,
        )
    }
}

/**
 * The assistant's use cases over the model of the current settings. The settings live in a file beside the database
 * but outside the ledger, so that the API key is never in the database, its backups or the audit log (ADR 11).
 */
private class AssistantServices(
    db: SqlitePersistence,
    commands: CommandExecutor,
    settingsFile: Path,
) {
    val settings = FileAssistantSettingsStore(settingsFile)
    private val model = ConfiguredLanguageModel(settings)
    val explainRejection =
        ExplainRejectionUseCase(db.transactions, db.accounts, db.counterparties, db.transfers, model, commands)
    val suggestTransfer = SuggestTransferUseCase(db.transactions, db.counterparties, model, commands)
    val configureAssistant = ConfigureAssistantUseCase(settings, commands)
}

/** Importing and reconciling camt.053 bank statements, read by the ISO 20022 adapter (ADR 13). */
private class BankStatementServices(
    private val db: SqlitePersistence,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    private val reader = Camt053Reader(Camt053Schema.load())
    private val reconciler =
        StatementReconciler(db.counterparties, db.transfers, db.settlements, db.returns, db.paymentMessages, clock)
    val evidence =
        SettlementEvidence(db.transactions, db.transfers, db.accounts, db.bankStatements, reader, reconciler)
    val import =
        ImportBankStatementUseCase(
            reader,
            db.accounts,
            db.bankStatements,
            reconciler,
            clock,
            commands,
        )

    fun returnTransfer(ids: RandomIdGenerator) =
        ReturnTransferUseCase(db.transfers, db.ledger, evidence, db.returns, ids, clock, commands)

    val list = ListBankStatementsQuery(db.transactions, db.accounts, db.bankStatements)
    val reconcile =
        ReconcileBankStatementQuery(
            db.transactions,
            reader,
            db.accounts,
            db.bankStatements,
            reconciler,
        )
}
