package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class CommandExecutorTest {
    private val clock = MutableClock(Instant.parse("2026-12-19T09:00:00Z"))
    private val auditLog = InMemoryAuditLog()
    private val transactions = DirectTransactionRunner()
    private val executor = CommandExecutor(transactions, auditLog, clock, FixedCurrentUser("david"))

    private data class Greet(
        val name: String,
    )

    private data object NotWelcome : DomainError {
        override val message = "Not welcome here"
    }

    @Test
    fun `runs the command in one transaction and returns its outcome`() {
        executor.execute(Greet("Ana"), { "Greeted $it" }) { success("Ana") }.shouldSucceed() shouldBe "Ana"

        transactions.transactions shouldBe 1
    }

    @Test
    fun `records who ran which command, when, with what and how it went`() {
        executor.execute(Greet("Ana"), { "Greeted $it" }) { success("Ana") }

        auditLog.findAll() shouldBe
            listOf(
                AuditRecord(
                    occurredAt = Instant.parse("2026-12-19T09:00:00Z"),
                    user = "david",
                    command = "Greet",
                    details = "Greet(name=Ana)",
                    result = AuditResult.SUCCEEDED,
                    message = "Greeted Ana",
                ),
            )
    }

    @Test
    fun `records a command refused by a business rule, with the reason`() {
        executor.execute(Greet("Bob"), { "Greeted $it" }) { failure(NotWelcome) }.shouldFail() shouldBe NotWelcome

        auditLog.findAll().single().result shouldBe AuditResult.REJECTED
        auditLog.findAll().single().message shouldBe "Not welcome here"
    }

    @Test
    fun `rolls back whatever a refused command did before recording the refusal in a new transaction`() {
        executor.execute(Greet("Bob"), { "Greeted $it" }) { failure(NotWelcome) }

        transactions.rollbacks shouldBe 1
        transactions.transactions shouldBe 2
    }

    @Test
    fun `keeps the original exception when recording the failure fails too`() {
        val brokenLog =
            object : AuditLog by auditLog {
                override fun record(record: AuditRecord): Unit = throw IllegalStateException("Audit log unavailable")
            }
        val executor = CommandExecutor(transactions, brokenLog, clock, FixedCurrentUser("david"))

        val thrown =
            shouldThrow<IllegalStateException> {
                executor.execute<NotWelcome, String>(Greet("Eve"), { "Greeted $it" }) { error("Disk full") }
            }

        thrown.message shouldBe "Disk full"
        thrown.suppressed.map { it.message } shouldBe listOf("Audit log unavailable")
    }

    @Test
    fun `records a command that crashed in a separate transaction, then lets the exception through`() {
        shouldThrow<IllegalStateException> {
            executor.execute<NotWelcome, String>(Greet("Eve"), { "Greeted $it" }) { error("Disk full") }
        }

        auditLog.findAll().single().result shouldBe AuditResult.FAILED
        auditLog.findAll().single().message shouldBe "Disk full"
        transactions.transactions shouldBe 2
    }
}
