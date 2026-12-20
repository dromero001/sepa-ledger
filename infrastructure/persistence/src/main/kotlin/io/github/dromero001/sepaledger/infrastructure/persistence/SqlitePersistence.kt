package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import org.flywaydb.core.Flyway
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.nio.file.Path
import kotlin.io.path.createDirectories

/** The SQLite database file and the adapters that read and write it. */
class SqlitePersistence private constructor(
    dataSource: SQLiteDataSource,
) {
    private val jdbcTransactions = JdbcTransactionRunner(dataSource)

    val transactions: TransactionRunner = jdbcTransactions
    val accounts: AccountRepository = SqliteAccountRepository(jdbcTransactions)
    val counterparties: CounterpartyRepository = SqliteCounterpartyRepository(jdbcTransactions)
    val transfers: TransferRepository = SqliteTransferRepository(jdbcTransactions)
    val ledger: LedgerRepository = SqliteLedgerRepository(jdbcTransactions)
    val auditLog: AuditLog = SqliteAuditLog(jdbcTransactions)
    val paymentMessages: PaymentMessageRepository = SqlitePaymentMessageRepository(jdbcTransactions)
    val bankStatements: BankStatementRepository = SqliteBankStatementRepository(jdbcTransactions)
    val settlements: SettlementRepository = SqliteSettlementRepository(jdbcTransactions)

    companion object {
        private const val BUSY_TIMEOUT_MILLIS = 5_000

        /** Opens the database in [file], creating it if needed, and brings its schema up to date. */
        fun open(file: Path): SqlitePersistence {
            file.toAbsolutePath().parent?.createDirectories()
            val config =
                SQLiteConfig().apply {
                    enforceForeignKeys(true)
                    setJournalMode(SQLiteConfig.JournalMode.WAL)
                    // Every committed transaction reaches the disk: this is money.
                    setSynchronous(SQLiteConfig.SynchronousMode.FULL)
                    // Take the write lock when the transaction starts, so that two writers never deadlock.
                    setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE)
                    setBusyTimeout(BUSY_TIMEOUT_MILLIS)
                }
            val dataSource = SQLiteDataSource(config).apply { url = "jdbc:sqlite:${file.toAbsolutePath()}" }
            Flyway
                .configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate()
            return SqlitePersistence(dataSource)
        }
    }
}
