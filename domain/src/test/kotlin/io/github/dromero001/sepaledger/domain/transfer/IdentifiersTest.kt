package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class IdentifiersTest {
    @Test
    fun `an idempotency key is any visible ASCII text of up to 100 characters`() {
        IdempotencyKey.parse("4f1c2a9e-7d3b-4e8a-9b0c-1d2e3f405162").shouldSucceed().value shouldBe
            "4f1c2a9e-7d3b-4e8a-9b0c-1d2e3f405162"
        IdempotencyKey.parse("k".repeat(100)).shouldSucceed()
    }

    @Test
    fun `an idempotency key cannot be blank, too long or contain spaces`() {
        IdempotencyKey.parse("").shouldFail() shouldBe IdempotencyKeyError.Blank
        IdempotencyKey.parse("k".repeat(101)).shouldFail() shouldBe IdempotencyKeyError.TooLong(101)
        IdempotencyKey.parse("two words").shouldFail() shouldBe IdempotencyKeyError.InvalidCharacters
    }

    @Test
    fun `a message id is a SEPA reference of up to 35 characters`() {
        MessageId.parse("MSG-2026-12-19-0001").shouldSucceed().value shouldBe "MSG-2026-12-19-0001"
        MessageId.parse("m".repeat(36)).shouldFail() shouldBe TextError.TooLong("Message id", 35, 36)
    }
}
