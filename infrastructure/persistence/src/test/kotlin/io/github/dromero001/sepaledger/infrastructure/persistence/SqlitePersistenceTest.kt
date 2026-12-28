package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.sql.DriverManager
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

class SqlitePersistenceTest {
    private val directory = Files.createTempDirectory("sepa-ledger-test")
    private val file = directory.resolve("data").resolve("ledger.db")
    private val persistence = SqlitePersistence.open(file)
    private val account =
        OwnAccount(
            id = AccountId(UUID(1, 1)),
            name = partyName("Acme Industrial SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("CAIXESBBXXX"),
        )

    @OptIn(ExperimentalPathApi::class)
    @AfterEach
    fun deleteDatabase() {
        directory.deleteRecursively()
    }

    @Test
    fun `keeps the data when the database is opened again`() {
        persistence.transactions.inTransaction { persistence.accounts.add(account) }

        val reopened = SqlitePersistence.open(file)

        reopened.transactions.inTransaction { reopened.accounts.findById(account.id) } shouldBe account
    }

    @Test
    fun `rolls back everything the transaction did when it fails`() {
        shouldThrow<IllegalStateException> {
            persistence.transactions.inTransaction {
                persistence.accounts.add(account)
                error("Something went wrong after the insert")
            }
        }

        persistence.transactions.inTransaction { persistence.accounts.findById(account.id) }.shouldBeNull()
    }

    @Test
    fun `refuses repository calls outside a transaction`() {
        shouldThrow<IllegalStateException> { persistence.accounts.findAll() }.message shouldContain "inTransaction"
    }

    @Test
    fun `refuses nested transactions, since a use case runs in exactly one`() {
        shouldThrow<IllegalStateException> {
            persistence.transactions.inTransaction { persistence.transactions.inTransaction { } }
        }
    }

    @Test
    fun `the database itself refuses to change or delete ledger and audit rows`() {
        val entry =
            JournalEntry
                .move(
                    id = JournalEntryId(UUID(2, 1)),
                    bookedAt = Instant.parse("2026-12-19T10:00:00Z"),
                    description = "Opening balance",
                    from = LedgerAccount.Internal.OPENING_BALANCE_EQUITY,
                    to = LedgerAccount.Own(account.id),
                    amount = eur("100.00"),
                ).shouldSucceed()
        val record = AuditRecord(entry.bookedAt, "david", "OpenAccount", "details", AuditResult.SUCCEEDED, "Opened")
        persistence.transactions.inTransaction {
            persistence.ledger.append(entry)
            persistence.auditLog.record(record)
        }

        DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
            listOf(
                "UPDATE posting SET amount_minor = 1",
                "DELETE FROM posting",
                "UPDATE journal_entry SET description = 'edited'",
                "DELETE FROM journal_entry",
                "UPDATE audit_record SET message = 'edited'",
                "DELETE FROM audit_record",
            ).forEach { sql ->
                connection.createStatement().use { statement ->
                    shouldThrow<SQLException> { statement.executeUpdate(sql) }.message shouldContain "append-only"
                }
            }
        }
    }

    @Test
    fun `the first start of two programs at once opens the same new ledger in both`() {
        repeat(10) { round ->
            val file = directory.resolve("new-$round").resolve("ledger.db")
            val problems = ConcurrentLinkedQueue<Throwable>()
            List(4) {
                thread { runCatching { SqlitePersistence.open(file) }.onFailure(problems::add) }
            }.forEach { it.join() }

            problems.toList() shouldBe emptyList()
        }
    }

    @Test
    fun `only its owner can read the ledger, where the file system knows owners`() {
        val file = directory.resolve("private").resolve("ledger.db")
        SqlitePersistence.open(file)
        assumeTrue("posix" in FileSystems.getDefault().supportedFileAttributeViews())

        PosixFilePermissions.toString(Files.getPosixFilePermissions(file)) shouldBe "rw-------"
        PosixFilePermissions.toString(Files.getPosixFilePermissions(file.parent)) shouldBe "rwx------"
    }
}
