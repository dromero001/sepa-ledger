package io.github.dromero001.sepaledger.domain.sepa

import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RemittanceInformationTest {
    @Test
    fun `accepts text in the SEPA character set`() {
        val text = "Invoice 2026/0042: rent (December), ref. A-17 + fees?"

        RemittanceInformation.parse(text).shouldSucceed().value shouldBe text
    }

    @Test
    fun `trims surrounding spaces`() {
        RemittanceInformation.parse("  Invoice 42 ").shouldSucceed().value shouldBe "Invoice 42"
    }

    @Test
    fun `accepts up to 140 characters`() {
        RemittanceInformation.parse("x".repeat(140)).shouldSucceed()
    }

    @Test
    fun `rejects more than 140 characters`() {
        RemittanceInformation.parse("x".repeat(141)).shouldFail() shouldBe
            TextError.TooLong(subject = "Remittance information", maxLength = 140, actualLength = 141)
    }

    @Test
    fun `rejects blank text`() {
        RemittanceInformation.parse("   ").shouldFail() shouldBe TextError.Blank("Remittance information")
    }

    @Test
    fun `rejects characters outside the SEPA character set`() {
        RemittanceInformation.parse("Factura de año nuevo & más").shouldFail() shouldBe
            TextError.UnsupportedCharacters("Remittance information", setOf('ñ', '&', 'á'))
    }

    @Test
    fun `explains which characters are allowed`() {
        TextError.UnsupportedCharacters("Remittance information", setOf('ñ', '&')).message shouldBe
            "Remittance information can only use the SEPA character set " +
            "(letters a-z and A-Z, digits and / - ? : ( ) . , ' + space), not 'ñ' '&'"
    }
}
