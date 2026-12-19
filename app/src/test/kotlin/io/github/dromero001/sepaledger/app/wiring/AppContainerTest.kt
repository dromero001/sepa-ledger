package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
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
}
