package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/**
 * The desktop application and the MCP server can have the same database file open at the same time (ADR 12). Each
 * opens it on its own, like two processes; SQLite's file locks, the WAL journal, `BEGIN IMMEDIATE` and the busy
 * timeout make the second writer wait for the first instead of failing.
 */
class SqliteConcurrentUseTest {
    private val directory = Files.createTempDirectory("sepa-ledger-concurrency")
    private val file = directory.resolve("ledger.db")
    private val desktop = SqlitePersistence.open(file)
    private val mcpServer = SqlitePersistence.open(file)

    @OptIn(ExperimentalPathApi::class)
    @AfterEach
    fun deleteDatabase() {
        directory.deleteRecursively()
    }

    @Test
    fun `a writer waits for the other one's transaction to end instead of failing`() {
        val holding = CountDownLatch(1)
        val pool = Executors.newSingleThreadExecutor()
        val held =
            pool.submit {
                desktop.transactions.inTransaction {
                    desktop.auditLog.record(record("desktop"))
                    holding.countDown()
                    Thread.sleep(HOLD.toMillis())
                }
            }
        holding.await()

        val started = System.nanoTime()
        mcpServer.transactions.inTransaction { mcpServer.auditLog.record(record("mcp")) }
        val waited = Duration.ofNanos(System.nanoTime() - started)

        held.get()
        pool.shutdown()
        waited shouldBeGreaterThanOrEqualTo HOLD.dividedBy(2)
        desktop.transactions.inTransaction { desktop.auditLog.findAll() }.map { it.user } shouldBe
            listOf("desktop", "mcp")
    }

    @Test
    fun `many commands from both at once are all committed, and each sees the other's`() {
        val pool = Executors.newFixedThreadPool(THREADS * 2)
        val tasks =
            (1..THREADS).flatMap { thread ->
                listOf(desktop to "desktop-$thread", mcpServer to "mcp-$thread")
            }
        tasks.forEach { (persistence, user) ->
            pool.submit {
                repeat(RECORDS_PER_THREAD) {
                    persistence.transactions.inTransaction { persistence.auditLog.record(record(user)) }
                }
            }
        }
        pool.shutdown()
        pool.awaitTermination(1, TimeUnit.MINUTES) shouldBe true

        val expected = THREADS * 2 * RECORDS_PER_THREAD
        desktop.transactions.inTransaction { desktop.auditLog.findAll() } shouldHaveSize expected
        mcpServer.transactions.inTransaction { mcpServer.auditLog.findAll() } shouldHaveSize expected
    }

    private fun record(user: String) =
        AuditRecord(Instant.parse("2026-12-19T10:00:00Z"), user, "Command", "details", AuditResult.SUCCEEDED, "Done")

    private companion object {
        val HOLD: Duration = Duration.ofMillis(600)
        const val THREADS = 4
        const val RECORDS_PER_THREAD = 25
    }
}
