package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.CurrentUser
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import java.time.Instant

/**
 * The use cases wired to a clock that stands still, predictable ids, a payment file writer that keeps the batches and,
 * unless told otherwise, in-memory repositories.
 */
class TestApplication(
    val clock: MutableClock = MutableClock(Instant.parse("2026-12-19T09:00:00Z")),
    persistence: Persistence = InMemoryPersistence(),
    val currentUser: CurrentUser = FixedCurrentUser(),
) {
    val transactions = persistence.transactions
    val accounts = persistence.accounts
    val counterparties = persistence.counterparties
    val transfers = persistence.transfers
    val ledger = persistence.ledger
    val auditLog = persistence.auditLog
    val paymentMessages = persistence.paymentMessages
    val bankStatements = persistence.bankStatements
    val settlements = persistence.settlements
    val returns = persistence.returns
    val ids = SequentialIdGenerator()
    val paymentFileRenderer = RecordingPaymentFileRenderer()
    val paymentFiles = InMemoryPaymentFileWriter()
    val reports = InMemoryReportWriter()
    val languageModel = FakeLanguageModel()
    val assistantSettings = InMemoryAssistantSettingsStore()
    val bankStatementReader = FakeBankStatementReader()
    private val commands = CommandExecutor(transactions, auditLog, clock, currentUser)

    val openAccount = OpenAccountUseCase(accounts, ledger, ids, clock, commands)
    val addCounterparty = AddCounterpartyUseCase(counterparties, ids, commands)
    val createTransfer = CreateTransferUseCase(accounts, counterparties, transfers, ids, clock, commands)
    val submitTransfer = SubmitTransferUseCase(transfers, ledger, ids, clock, commands)
    val exportBatch =
        ExportPain001BatchUseCase(
            accounts,
            counterparties,
            transfers,
            paymentMessages,
            paymentFileRenderer,
            ids,
            clock,
            commands,
        )
    val deliverPaymentFile = DeliverPaymentFileUseCase(paymentMessages, transfers, paymentFiles, clock, commands)
    private val reconciler =
        StatementReconciler(counterparties, transfers, settlements, returns, paymentMessages, clock)
    private val evidence =
        SettlementEvidence(transactions, transfers, accounts, bankStatements, bankStatementReader, reconciler)
    val settleTransfer = SettleTransferUseCase(transfers, ledger, evidence, settlements, ids, clock, commands)
    val rejectTransfer = RejectTransferUseCase(transfers, ledger, ids, clock, commands)
    val discardDraft = DiscardDraftUseCase(transfers, commands)
    val returnTransfer = ReturnTransferUseCase(transfers, ledger, evidence, returns, ids, clock, commands)
    val importBankStatement =
        ImportBankStatementUseCase(
            bankStatementReader,
            accounts,
            bankStatements,
            reconciler,
            clock,
            commands,
        )

    val listAccounts = ListAccountsQuery(transactions, accounts, ledger)
    val accountStatement = AccountStatementQuery(transactions, accounts, ledger)
    val listTransfers = ListTransfersQuery(transactions, accounts, counterparties, transfers)
    val findTransfer = FindTransferQuery(transactions, accounts, counterparties, transfers, ledger)
    val listCounterparties = ListCounterpartiesQuery(transactions, counterparties)
    val listPaymentMessages = ListPaymentMessagesQuery(transactions, paymentMessages)
    val listAuditRecords = ListAuditRecordsQuery(transactions, auditLog)
    val listBankStatements = ListBankStatementsQuery(transactions, accounts, bankStatements)
    val reconcileBankStatement =
        ReconcileBankStatementQuery(
            transactions,
            bankStatementReader,
            accounts,
            bankStatements,
            reconciler,
        )
    val exportAuditLog = ExportAuditLogUseCase(auditLog, reports, commands)
    val explainRejection =
        ExplainRejectionUseCase(transactions, accounts, counterparties, transfers, languageModel, commands)
    val suggestTransfer = SuggestTransferUseCase(transactions, counterparties, languageModel, commands)
    val configureAssistant = ConfigureAssistantUseCase(assistantSettings, commands)
    val demoData =
        DemoDataLoader(
            transactions,
            accounts,
            counterparties,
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
            ),
            clock,
        )

    private var nextIban = 0

    /** An own account with a fresh IBAN, opened through the use case. */
    fun givenAccount(
        openingBalance: Money = eur("1000.00"),
        address: PostalAddress? = null,
    ): OwnAccount {
        val command = openAccount(iban = sampleIbans[nextIban++], openingBalance = openingBalance, address = address)
        return openAccount.execute(command).shouldSucceed()
    }

    /** A transfer created and submitted through the use cases. */
    fun givenSubmittedTransfer(
        debtor: OwnAccount,
        creditor: Counterparty,
        amount: Money = eur("100.00"),
    ): Transfer {
        val draft = createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = amount)).shouldSucceed()
        return submitTransfer.execute(SubmitTransfer(draft.id)).shouldSucceed()
    }

    /** A transfer created, submitted and exported through the use cases. */
    fun givenSentTransfer(
        debtor: OwnAccount,
        creditor: Counterparty,
        amount: Money = eur("100.00"),
    ): Transfer {
        val submitted = givenSubmittedTransfer(debtor, creditor, amount)
        exportBatch.execute(ExportPain001Batch(listOf(submitted.id))).shouldSucceed()
        return checkNotNull(transactions.inTransaction { transfers.findById(submitted.id) })
    }

    /** A counterparty with a fresh IBAN, added through the use case. */
    fun givenCounterparty(bic: Bic? = bic("DEUTDEFF")): Counterparty =
        addCounterparty.execute(addCounterparty(iban = sampleIbans[nextIban++], bic = bic)).shouldSucceed()

    private companion object {
        val sampleIbans =
            listOf(
                "ES9121000418450200051332",
                "DE89370400440532013000",
                "FR1420041010050500013M02606",
                "NL91ABNA0417164300",
                "BE68539007547034",
                "IT60X0542811101000000123456",
                "AT611904300234573201",
                "PT50000201231234567890154",
            ).map { iban(it) }
    }
}
