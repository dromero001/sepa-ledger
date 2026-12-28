package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.RepositoryContract
import org.junit.jupiter.api.AfterEach
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/** Runs the repository contract against a real SQLite file. */
class SqliteRepositoriesTest : RepositoryContract() {
    private val directory = Files.createTempDirectory("sepa-ledger-test")
    private val persistence = SqlitePersistence.open(directory.resolve("ledger.db"))

    override val transactions = persistence.transactions
    override val accounts = persistence.accounts
    override val counterparties = persistence.counterparties
    override val transfers = persistence.transfers
    override val ledger = persistence.ledger
    override val auditLog = persistence.auditLog
    override val paymentMessages = persistence.paymentMessages
    override val bankStatements = persistence.bankStatements
    override val settlements = persistence.settlements
    override val returns = persistence.returns

    @OptIn(ExperimentalPathApi::class)
    @AfterEach
    fun deleteDatabase() {
        directory.deleteRecursively()
    }
}
