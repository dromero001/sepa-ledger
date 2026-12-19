package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.application.AccountStatementQuery
import io.github.dromero001.sepaledger.application.AddCounterpartyUseCase
import io.github.dromero001.sepaledger.application.CommandExecutor
import io.github.dromero001.sepaledger.application.CreateTransferUseCase
import io.github.dromero001.sepaledger.application.DeliverPaymentFileUseCase
import io.github.dromero001.sepaledger.application.DemoDataLoader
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
import io.github.dromero001.sepaledger.infrastructure.iso20022.AtomicPaymentFileWriter
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Renderer
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import io.github.dromero001.sepaledger.infrastructure.persistence.SqlitePersistence
import java.nio.file.Path
import java.time.Clock

/**
 * The composition root: the only place that knows the real adapters. It plugs the SQLite repositories, the pain.001
 * renderer and file writer, random ids, the system clock and the operating system's user into the use cases.
 */
class AppContainer private constructor(
    val services: LedgerServices,
) {
    companion object {
        /** The database file in the user's application data folder. */
        val defaultDatabase: Path get() = appDataFolder().resolve("sepa-ledger.db")

        fun open(
            database: Path = defaultDatabase,
            clock: Clock = Clock.systemUTC(),
        ): AppContainer {
            val db = SqlitePersistence.open(database)
            val ids = RandomIdGenerator(clock)
            val commands = CommandExecutor(db.transactions, db.auditLog, clock, OsCurrentUser())
            val renderer = Pain001Renderer(Pain001Schema.load())
            val openAccount = OpenAccountUseCase(db.accounts, db.ledger, ids, clock, commands)
            val addCounterparty = AddCounterpartyUseCase(db.counterparties, ids, commands)
            val createTransfer =
                CreateTransferUseCase(db.accounts, db.counterparties, db.transfers, ids, clock, commands)
            val submitTransfer = SubmitTransferUseCase(db.transfers, db.ledger, ids, clock, commands)
            val exportBatch =
                ExportPain001BatchUseCase(
                    db.accounts,
                    db.counterparties,
                    db.transfers,
                    db.paymentMessages,
                    renderer,
                    ids,
                    clock,
                    commands,
                )
            val settleTransfer = SettleTransferUseCase(db.transfers, db.ledger, ids, clock, commands)
            val rejectTransfer = RejectTransferUseCase(db.transfers, db.ledger, ids, clock, commands)
            val demoUseCases =
                DemoDataLoader.UseCases(
                    openAccount,
                    addCounterparty,
                    createTransfer,
                    submitTransfer,
                    exportBatch,
                    settleTransfer,
                    rejectTransfer,
                )
            val services =
                LedgerServices(
                    openAccount = openAccount,
                    addCounterparty = addCounterparty,
                    createTransfer = createTransfer,
                    submitTransfer = submitTransfer,
                    exportBatch = exportBatch,
                    deliverPaymentFile =
                        DeliverPaymentFileUseCase(db.paymentMessages, AtomicPaymentFileWriter(), clock, commands),
                    settleTransfer = settleTransfer,
                    rejectTransfer = rejectTransfer,
                    exportAuditLog = ExportAuditLogUseCase(db.auditLog, FileReportWriter(), commands),
                    listAccounts = ListAccountsQuery(db.transactions, db.accounts, db.ledger),
                    accountStatement = AccountStatementQuery(db.transactions, db.accounts, db.ledger),
                    listCounterparties = ListCounterpartiesQuery(db.transactions, db.counterparties),
                    listTransfers = ListTransfersQuery(db.transactions, db.accounts, db.counterparties, db.transfers),
                    listPaymentMessages = ListPaymentMessagesQuery(db.transactions, db.paymentMessages),
                    listAuditRecords = ListAuditRecordsQuery(db.transactions, db.auditLog),
                    demoData = DemoDataLoader(db.transactions, db.accounts, db.counterparties, demoUseCases, clock),
                    clock = clock,
                )
            return AppContainer(services)
        }
    }
}
