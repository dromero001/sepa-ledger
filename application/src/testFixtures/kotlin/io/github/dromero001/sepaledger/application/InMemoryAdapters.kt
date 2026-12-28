package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.CurrentUser
import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.PaymentFileRenderer
import io.github.dromero001.sepaledger.application.port.PaymentFileWriter
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.ReportWriter
import io.github.dromero001.sepaledger.application.port.ReturnRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.balanceOf
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Currency
import java.util.UUID

/** The adapters behind the ports that hold data, so that a test can run the use cases on either implementation. */
interface Persistence {
    val transactions: TransactionRunner
    val accounts: AccountRepository
    val counterparties: CounterpartyRepository
    val transfers: TransferRepository
    val ledger: LedgerRepository
    val auditLog: AuditLog
    val paymentMessages: PaymentMessageRepository
    val bankStatements: BankStatementRepository
    val settlements: SettlementRepository
    val returns: ReturnRepository
}

class InMemoryPersistence : Persistence {
    override val transactions = DirectTransactionRunner()
    override val accounts = InMemoryAccountRepository()
    override val counterparties = InMemoryCounterpartyRepository()
    override val transfers = InMemoryTransferRepository()
    override val ledger = InMemoryLedgerRepository()
    override val auditLog = InMemoryAuditLog()
    override val paymentMessages = InMemoryPaymentMessageRepository()
    override val bankStatements = InMemoryBankStatementRepository()
    override val settlements = InMemorySettlementRepository()
    override val returns = InMemoryReturnRepository()
}

class InMemoryAccountRepository : AccountRepository {
    private val accounts = linkedMapOf<AccountId, OwnAccount>()

    override fun add(account: OwnAccount) {
        check(account.id !in accounts) { "Duplicate account ${account.id}" }
        accounts[account.id] = account
    }

    override fun findById(id: AccountId): OwnAccount? = accounts[id]

    override fun findByIban(iban: Iban): OwnAccount? = accounts.values.firstOrNull { it.iban == iban }

    override fun findAll(): List<OwnAccount> = accounts.values.toList()
}

class InMemoryCounterpartyRepository : CounterpartyRepository {
    private val counterparties = linkedMapOf<CounterpartyId, Counterparty>()

    override fun add(counterparty: Counterparty) {
        check(counterparty.id !in counterparties) { "Duplicate counterparty ${counterparty.id}" }
        counterparties[counterparty.id] = counterparty
    }

    override fun findById(id: CounterpartyId): Counterparty? = counterparties[id]

    override fun findByIban(iban: Iban): Counterparty? = counterparties.values.firstOrNull { it.iban == iban }

    override fun findAll(): List<Counterparty> = counterparties.values.toList()
}

class InMemoryTransferRepository : TransferRepository {
    private val transfers = linkedMapOf<TransferId, Transfer>()

    override fun add(transfer: Transfer) {
        check(transfer.id !in transfers) { "Duplicate transfer ${transfer.id}" }
        check(findByIdempotencyKey(transfer.idempotencyKey) == null) { "Duplicate key ${transfer.idempotencyKey}" }
        transfers[transfer.id] = transfer
    }

    override fun update(transfer: Transfer) {
        check(transfer.id in transfers) { "Unknown transfer ${transfer.id}" }
        transfers[transfer.id] = transfer
    }

    override fun findById(id: TransferId): Transfer? = transfers[id]

    override fun findByIdempotencyKey(key: IdempotencyKey): Transfer? =
        transfers.values.firstOrNull { it.idempotencyKey == key }

    override fun findAll(): List<Transfer> = transfers.values.toList()
}

class InMemoryLedgerRepository : LedgerRepository {
    private val entries = mutableListOf<JournalEntry>()

    override fun append(entry: JournalEntry) {
        check(entries.none { it.id == entry.id }) { "Duplicate entry ${entry.id}" }
        entries += entry
    }

    override fun entriesFor(transferId: TransferId): List<JournalEntry> = entries.filter { it.transferId == transferId }

    override fun entriesFor(account: LedgerAccount): List<JournalEntry> =
        entries.filter { entry -> entry.postings.any { it.account == account } }

    override fun allEntries(): List<JournalEntry> = entries.toList()

    override fun balanceOf(
        account: LedgerAccount,
        currency: Currency,
    ): Money = entries.balanceOf(account, currency)
}

class InMemoryAuditLog : AuditLog {
    private val records = mutableListOf<AuditRecord>()

    override fun record(record: AuditRecord) {
        records += record
    }

    override fun findAll(): List<AuditRecord> = records.toList()
}

/** Renders a batch as a short text that identifies it, and remembers every batch it rendered. */
class RecordingPaymentFileRenderer : PaymentFileRenderer {
    val rendered = mutableListOf<PaymentBatch>()
    var failure: Exception? = null

    override fun render(batch: PaymentBatch): ByteArray {
        failure?.let { throw it }
        if (batch !in rendered) rendered += batch
        return "pain.001 ${batch.messageId} ${batch.numberOfTransactions} ${batch.controlSum}".toByteArray()
    }
}

/** Files in memory, with the same rules as the real writer: never overwrite a different file. */
class InMemoryPaymentFileWriter : PaymentFileWriter {
    val files = mutableMapOf<Path, PaymentDocument>()
    var failure: Exception? = null

    override fun write(
        document: PaymentDocument,
        destination: Path,
    ): PaymentFileWriter.Result {
        failure?.let { throw it }
        return when (files[destination]) {
            null -> PaymentFileWriter.Result.WRITTEN.also { files[destination] = document }
            document -> PaymentFileWriter.Result.ALREADY_WRITTEN
            else -> PaymentFileWriter.Result.DESTINATION_TAKEN
        }
    }
}

/** Reports in memory, replaced when written again, like files the user chose to overwrite. */
class InMemoryReportWriter : ReportWriter {
    val files = mutableMapOf<Path, ByteArray>()
    var failure: Exception? = null

    override fun write(
        content: ByteArray,
        destination: Path,
    ) {
        failure?.let { throw it }
        files[destination] = content.copyOf()
    }
}

class InMemoryPaymentMessageRepository : PaymentMessageRepository {
    private val messages = linkedMapOf<MessageId, PaymentMessage>()

    override fun add(message: PaymentMessage) {
        check(message.messageId !in messages) { "Duplicate message ${message.messageId}" }
        messages[message.messageId] = message
    }

    override fun findById(messageId: MessageId): PaymentMessage? = messages[messageId]

    override fun findAll(): List<PaymentMessage> = messages.values.toList()

    override fun findExportTimes(): Map<MessageId, Instant> = messages.mapValues { it.value.createdAt }

    override fun recordDelivery(
        messageId: MessageId,
        destination: String,
        deliveredAt: Instant,
    ) {
        val message = checkNotNull(messages[messageId]) { "Unknown message $messageId" }
        messages[messageId] = message.copy(deliveredTo = destination, deliveredAt = deliveredAt)
    }
}

class InMemoryBankStatementRepository : BankStatementRepository {
    private val statements = linkedMapOf<Pair<AccountId, BankStatementId>, StoredBankStatement>()

    override fun add(statement: StoredBankStatement) {
        val key = statement.accountId to statement.statementId
        check(key !in statements) { "Duplicate statement ${statement.statementId}" }
        statements[key] = statement
    }

    override fun find(
        accountId: AccountId,
        statementId: BankStatementId,
    ): StoredBankStatement? = statements[accountId to statementId]

    override fun findAll(): List<BankStatementSummary> = statements.values.map { it.summary }
}

class InMemorySettlementRepository : SettlementRepository {
    private val byTransfer = linkedMapOf<TransferId, Pair<AccountId, BankEntryReference>>()
    private val bankReferences = linkedMapOf<TransferId, String>()

    override fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        bankReference: String?,
    ) {
        check(transferId !in byTransfer) { "Transfer $transferId was already settled from a bank entry" }
        check(transferSettledFrom(accountId, entry) == null) { "Bank entry $entry already settled a transfer" }
        byTransfer[transferId] = accountId to entry
        bankReference?.let { bankReferences[transferId] = it }
    }

    override fun findBankReferences(): Map<TransferId, String> = bankReferences.toMap()

    override fun findAll(): Map<TransferId, BankEntryReference> = byTransfer.mapValues { it.value.second }

    override fun transferSettledFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId? = byTransfer.entries.firstOrNull { it.value == (accountId to entry) }?.key
}

/** The same rules as the settlements, apart from them. */
class InMemoryReturnRepository : ReturnRepository {
    private val entries = InMemorySettlementRepository()

    override fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        bankReference: String?,
    ) = entries.add(transferId, accountId, entry, bankReference)

    override fun findAll(): Map<TransferId, BankEntryReference> = entries.findAll()

    override fun findBankReferences(): Map<TransferId, String> = entries.findBankReferences()

    override fun transferReturnedFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId? = entries.transferSettledFrom(accountId, entry)
}

/**
 * Runs the block directly. It cannot undo the in-memory changes, but it counts the transactions and the ones that
 * would have been rolled back, so that tests can check how a use case uses them.
 */
class DirectTransactionRunner : TransactionRunner {
    var transactions = 0
        private set
    var rollbacks = 0
        private set
    private var depth = 0

    /** Whether a block is running in a transaction right now. */
    val isActive: Boolean get() = depth > 0

    override fun <T> inTransaction(block: () -> T): T {
        transactions++
        depth++
        return try {
            block()
        } catch (exception: Exception) {
            rollbacks++
            throw exception
        } finally {
            depth--
        }
    }
}

/** Predictable ids: 00000000-0000-0000-0000-000000000001, ...002 and so on, and message ids MSG-1, MSG-2... */
class SequentialIdGenerator : IdGenerator {
    private var lastId = 0L
    private var lastMessage = 0

    override fun newId(): UUID = UUID(0L, ++lastId)

    override fun newMessageId(): MessageId = MessageId.parse("MSG-${++lastMessage}").shouldSucceed()
}

/** A clock that stands still until a test moves it. */
class MutableClock(
    var now: Instant,
    private val zone: ZoneId = ZoneOffset.UTC,
) : Clock() {
    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)

    override fun instant(): Instant = now
}

class FixedCurrentUser(
    private val name: String = "test-user",
) : CurrentUser {
    override fun name(): String = name
}
