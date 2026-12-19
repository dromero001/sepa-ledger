package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ListAuditRecordsQueryTest {
    private val app = TestApplication()

    @Test
    fun `lists the audit records newest first`() {
        app.givenAccount(openingBalance = eur("10.00"))
        app.openAccount.execute(openAccount(openingBalance = eur("-1.00")))

        app.listAuditRecords.execute().map { it.command to it.result } shouldBe
            listOf("OpenAccount" to AuditResult.REJECTED, "OpenAccount" to AuditResult.SUCCEEDED)
    }
}
