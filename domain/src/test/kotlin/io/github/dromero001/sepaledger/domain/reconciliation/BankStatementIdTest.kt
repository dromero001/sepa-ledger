package io.github.dromero001.sepaledger.domain.reconciliation

import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BankStatementIdTest {
    @Test
    fun `keeps the bank's identification as it is, up to 35 characters`() {
        BankStatementId.parse("STMT-2026-12-20/0001").shouldSucceed().value shouldBe "STMT-2026-12-20/0001"
        BankStatementId.parse("x".repeat(35)).shouldSucceed()
    }

    @Test
    fun `refuses an empty identification`() {
        BankStatementId.parse("  ").shouldFail() shouldBe TextError.Blank("Statement id")
    }

    @Test
    fun `refuses an identification longer than camt_053 allows`() {
        BankStatementId.parse("x".repeat(36)).shouldFail() shouldBe TextError.TooLong("Statement id", 35, 36)
    }
}
