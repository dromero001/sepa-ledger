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

    private fun name(text: String) = PartyName.parse(text).shouldSucceed()

    @Test
    fun `names the same company whatever its legal form, punctuation or case`() {
        name("Atelier Coquelicot").isSameCompanyAs(name("Atelier Coquelicot SARL")) shouldBe true
        name("Lumen Robotics S.L.").isSameCompanyAs(name("LUMEN ROBOTICS SL")) shouldBe true
        name("Van Dijk Logistiek B.V.").isSameCompanyAs(name("Van Dijk Logistiek")) shouldBe true
        name("Officina Ferraro S.p.A.").isSameCompanyAs(name("Officina Ferraro Srl")) shouldBe true
        name("Northwind Traders, Ltd.").isSameCompanyAs(name("Northwind Traders")) shouldBe true
        name("Bergblick Uhren GmbH, Co. KG").isSameCompanyAs(name("Bergblick Uhren")) shouldBe true
        name("Bergblick Uhren GmbH und Co KG").isSameCompanyAs(name("Bergblick Uhren")) shouldBe false
    }

    @Test
    fun `still tells apart names that differ in anything but the legal form`() {
        name("Northwind Trading Ltd").isSameCompanyAs(name("Northwind Traders")) shouldBe false
        name("Atelier Coquelicots").isSameCompanyAs(name("Atelier Coquelicot SARL")) shouldBe false
        name("SA Holdings").isSameCompanyAs(name("Holdings")) shouldBe false
        name("AG").isSameCompanyAs(name("AG")) shouldBe true
    }
}
