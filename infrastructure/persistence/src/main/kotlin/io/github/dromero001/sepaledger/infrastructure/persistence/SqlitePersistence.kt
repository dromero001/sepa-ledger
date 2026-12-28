package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.ReturnRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.sql.SQLException
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.exists
import kotlin.io.path.setPosixFilePermissions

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
    val returns: ReturnRepository = SqliteReturnRepository(jdbcTransactions)

    companion object {
        private const val BUSY_TIMEOUT_MILLIS = 5_000
        private const val MIGRATION_ATTEMPTS = 50
        private const val MIGRATION_PAUSE_MILLIS = 100L

        /** SQLite's extended result codes keep the primary one in their last byte: 5 is busy, 6 is locked. */
        private const val PRIMARY_CODE = 0xFF
        private val busyCodes = setOf(5, 6)
        private val ownerFolder = PosixFilePermissions.fromString("rwx------")
        private val ownerFile = PosixFilePermissions.fromString("rw-------")

        /** Opens the database in [file], creating it if needed, and brings its schema up to date. */
        fun open(file: Path): SqlitePersistence {
            createForItsOwner(file.toAbsolutePath())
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
            migrate(dataSource)
            return SqlitePersistence(dataSource)
        }

        /**
         * Brings the schema up to date. When the window and the MCP server start together on a new ledger, SQLite
         * answers "busy" to one of them without waiting, as both switch the file to WAL: it tries again.
         */
        private fun migrate(dataSource: SQLiteDataSource) {
            val flyway =
                Flyway
                    .configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .load()
            repeat(MIGRATION_ATTEMPTS - 1) {
                try {
                    flyway.migrate()
                    return
                } catch (failure: FlywayException) {
                    if (generateSequence<Throwable>(failure) { it.cause }.none(::isBusy)) throw failure
                    Thread.sleep(MIGRATION_PAUSE_MILLIS)
                }
            }
            flyway.migrate()
        }

        private fun isBusy(failure: Throwable) =
            failure is SQLException && failure.errorCode and PRIMARY_CODE in busyCodes

        /**
         * Creates the folder and the file, if they are not there, for their owner alone where the file system has
         * POSIX permissions: the ledger holds names, IBANs and payments. SQLite gives its journal files the same ones.
         */
        private fun createForItsOwner(file: Path) {
            val folder = file.parent
            if ("posix" !in file.fileSystem.supportedFileAttributeViews()) {
                folder.createDirectories()
                return
            }
            if (!folder.exists()) folder.createDirectories(PosixFilePermissions.asFileAttribute(ownerFolder))
            try {
                file.createFile(PosixFilePermissions.asFileAttribute(ownerFile))
            } catch (_: FileAlreadyExistsException) {
                file.setPosixFilePermissions(ownerFile)
            }
        }
    }
}
