package io.github.dromero001.sepaledger.app.ui.audit

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.openAccount
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.IOException
import java.nio.file.Path

class AuditLogViewModelTest : ViewModelTest() {
    private val viewModel = AuditLogViewModel(services, worker, notices)

    @Test
    fun `shows the audit records newest first`() {
        app.givenAccount(openingBalance = eur("1.00"))
        app.givenCounterparty()

        viewModel.refresh()

        viewModel.state.value.records
            .map { it.command } shouldBe listOf("AddCounterparty", "OpenAccount")
    }

    @Test
    fun `filters the records by result`() {
        app.givenAccount(openingBalance = eur("1.00"))
        app.openAccount.execute(openAccount(openingBalance = eur("-5.00")))

        viewModel.refresh()
        viewModel.showOnly(AuditResult.REJECTED)

        viewModel.state.value.visibleRecords
            .single()
            .result shouldBe AuditResult.REJECTED
    }

    @Test
    fun `exports the log as CSV and shows the export in the list`() {
        val destination = Path.of("audit.csv")

        viewModel.export(destination)

        app.reports.files[destination].shouldNotBeNull()
        lastNotice shouldBe "Exported 0 audit records to audit.csv"
        viewModel.state.value.records
            .first()
            .command shouldBe "ExportAuditLog"
    }

    @Test
    fun `explains a failed export`() {
        app.reports.failure = IOException("Access is denied")

        viewModel.export(Path.of("audit.csv"))

        lastNotice shouldBe "The operation could not be completed: Access is denied"
    }
}
