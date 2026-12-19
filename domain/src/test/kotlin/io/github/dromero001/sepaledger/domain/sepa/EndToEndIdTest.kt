package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class EndToEndIdTest {
    @Test
    fun `accepts a reference of up to 35 characters`() {
        EndToEndId.parse("INV-2026-0042").shouldSucceed().value shouldBe "INV-2026-0042"
        EndToEndId.parse("x".repeat(35)).shouldSucceed()
    }

    @Test
    fun `rejects more than 35 characters`() {
        EndToEndId.parse("x".repeat(36)).shouldFail() shouldBe TextError.TooLong("End-to-end id", 35, 36)
    }

    @ParameterizedTest
    @ValueSource(strings = ["/INV-42", "INV-42/", "INV//42"])
    fun `rejects a slash at either end or two slashes in a row, as the SEPA rulebook requires`(text: String) {
        EndToEndId.parse(text).shouldFail() shouldBe TextError.MisplacedSlash("End-to-end id")
    }

    @Test
    fun `uses NOTPROVIDED when the payer gives no reference, as SEPA prescribes`() {
        EndToEndId.NOT_PROVIDED.value shouldBe "NOTPROVIDED"
    }
}
