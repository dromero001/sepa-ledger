package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.AssistantUnavailable
import io.github.dromero001.sepaledger.application.ConfigureAssistant
import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.application.ImportBankStatement
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.application.SuggestTransfer
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Xml
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.io.path.exists
import kotlin.io.path.readBytes

class AppContainerTest {
    @TempDir
    lateinit var folder: Path

    @Test
    fun `keeps the ledger in a SQLite file that survives a restart`() {
        val database = folder.resolve("data/ledger.db")
        AppContainer
            .open(database)
            .services.demoData
            .load()
            .shouldSucceed()

        val reopened = AppContainer.open(database).services

        database.exists() shouldBe true
        reopened.listAccounts.execute() shouldHaveSize 2
        reopened.listAuditRecords
            .execute()
            .first()
            .user shouldBe System.getProperty("user.name")
    }

    @Test
    fun `starts with no assistant and keeps its settings beside the database, outside the ledger`() {
        val database = folder.resolve("ledger.db")
        val services = AppContainer.open(database).services
        services.assistantSettings.load() shouldBe AssistantSettings.NONE
        val local = AssistantSettings(AssistantProvider.OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.2", "")

        services.configureAssistant.execute(ConfigureAssistant(local)).shouldSucceed()

        AppContainer
            .open(database)
            .services.assistantSettings
            .load() shouldBe local
        folder.resolve("assistant.properties").exists() shouldBe true
    }

    @Test
    fun `asks no model while no assistant is configured`() {
        val services = AppContainer.open(folder.resolve("ledger.db")).services

        services.suggestTransfer.execute(SuggestTransfer("Invoice 7")).shouldFail() shouldBe
            AssistantUnavailable(ModelError.NotConfigured)
    }

    @Test
    fun `exports and delivers pain_001 files that the official schema accepts`() {
        val services = AppContainer.open(folder.resolve("ledger.db")).services
        services.demoData.load().shouldSucceed()
        val submitted = services.listTransfers.execute(setOf(TransferStatus.SUBMITTED))
        val fromOneAccount = submitted.filter { it.debtor == submitted.first().debtor }.map { it.transfer.id }

        val exported = services.exportBatch.execute(ExportPain001Batch(fromOneAccount)).shouldSucceed()
        val file = folder.resolve("out/${exported.messageId}.xml")
        services.deliverPaymentFile.execute(DeliverPaymentFile(exported.messageId, file)).shouldSucceed()

        Pain001Schema.load().validate(file.readBytes()).shouldBeEmpty()
    }

    @Test
    fun `imports a camt_053 statement through the real reader and database, and settles its match on request`() {
        val clock = Clock.fixed(Instant.parse("2026-12-19T09:00:00Z"), ZoneOffset.UTC)
        val services = AppContainer.open(folder.resolve("ledger.db"), clock).services
        services.demoData.load().shouldSucceed()
        val sent =
            services.listTransfers
                .execute(setOf(TransferStatus.SENT))
                .single()
                .transfer

        val imported =
            services.importBankStatement
                .execute(ImportBankStatement("statement.xml", Camt053Xml.document()))
                .shouldSucceed()
        val match = imported.proposals.single() as ReconciliationProposal.Match
        match.transfer.id shouldBe sent.id
        val evidence = BankEntryReference(imported.statement.statementId, entryNumber = 1)
        services.settleTransfer.execute(SettleTransfer(sent.id, evidence)).shouldSucceed()

        val again =
            services.reconcileBankStatement
                .execute(imported.account.id, imported.statement.statementId)
                .shouldSucceed()
        (again.proposals.single() as ReconciliationProposal.AlreadySettled).transfer.id shouldBe sent.id
        services.listBankStatements.execute().map { it.statement } shouldBe listOf(imported.statement)
    }

    @Test
    fun `today is the user's day, not the day in UTC`() {
        AppContainer.systemClock().zone shouldBe ZoneId.systemDefault()
    }
}
