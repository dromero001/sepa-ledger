package io.github.dromero001.sepaledger.app.ui.common

import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.address
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FormsTest {
    @Test
    fun `shows the domain's message for a field that breaks a rule`() {
        fieldError("ES00", Iban.parse("ES00"), submitted = false) shouldBe "An IBAN from ES has 24 characters, not 4"
    }

    @Test
    fun `shows nothing for an untouched field until the form is sent`() {
        fieldError("", Iban.parse(""), submitted = false).shouldBeNull()
        fieldError("", Iban.parse(""), submitted = true) shouldBe "The IBAN is empty"
    }

    @Test
    fun `shows nothing for a valid field`() {
        fieldError("DE89370400440532013000", Iban.parse("DE89370400440532013000"), submitted = true).shouldBeNull()
    }

    @Test
    fun `treats a blank optional field as absent`() {
        optional(" ", Iban::parse).shouldSucceed().shouldBeNull()
        optional("X", Iban::parse).shouldFail()
    }

    @Test
    fun `has no address when every address field is blank, and validates it otherwise`() {
        AddressForm().parse().shouldSucceed().shouldBeNull()
        AddressForm(townName = "Zurich", country = "ch").parse().shouldSucceed() shouldBe address("Zurich", "CH")
        AddressForm(streetName = "Bahnhofstrasse").parse().shouldFail().message shouldBe "Town name is empty"
    }
}
