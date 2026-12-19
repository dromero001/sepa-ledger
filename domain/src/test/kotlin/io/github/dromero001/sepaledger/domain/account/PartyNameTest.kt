package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PartyNameTest {
    @Test
    fun `accepts a name in the SEPA character set`() {
        PartyName.parse(" Acme Industrial S.L. ").shouldSucceed().value shouldBe "Acme Industrial S.L."
    }

    @Test
    fun `accepts up to 70 characters, the limit of the SEPA rulebook`() {
        PartyName.parse("x".repeat(70)).shouldSucceed()
        PartyName.parse("x".repeat(71)).shouldFail() shouldBe TextError.TooLong("Name", 70, 71)
    }

    @Test
    fun `rejects characters outside the SEPA character set`() {
        PartyName.parse("Muñoz & Cía").shouldFail() shouldBe
            TextError.UnsupportedCharacters("Name", setOf('ñ', '&', 'í'))
    }
}
