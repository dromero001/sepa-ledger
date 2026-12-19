package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.IOException
import java.nio.file.Path

class ExportAuditLogTest {
    private val app = TestApplication()
    private val destination = Path.of("exports", "audit.csv")

    @Test
    fun `writes the audit log as CSV, oldest record first`() {
        app.givenAccount(openingBalance = eur("10.00"))
        val before = app.auditLog.findAll()

        val exported = app.exportAuditLog.execute(ExportAuditLog(destination)).shouldSucceed()

        exported shouldBe ExportedAuditLog(destination, records = 1)
        app.reports.files[destination]?.toString(Charsets.UTF_8) shouldBe AuditLogCsv.render(before)
    }

    @Test
    fun `records the export itself in the audit log`() {
        app.exportAuditLog.execute(ExportAuditLog(destination)).shouldSucceed()

        val last = app.auditLog.findAll().last()
        last.command shouldBe "ExportAuditLog"
        last.result shouldBe AuditResult.SUCCEEDED
        last.message shouldBe "Exported 0 audit records to $destination"
    }

    @Test
    fun `records a failed write and reports it`() {
        app.reports.failure = IOException("Disk full")

        shouldThrow<IOException> { app.exportAuditLog.execute(ExportAuditLog(destination)) }

        app.auditLog
            .findAll()
            .last()
            .result shouldBe AuditResult.FAILED
    }
}
