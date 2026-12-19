package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PostalAddressTest {
    @Test
    fun `is a structured address with at least a town and a country`() {
        val address =
            PostalAddress
                .of(
                    streetName = "Bahnhofstrasse",
                    buildingNumber = "45",
                    postCode = "8001",
                    townName = "Zurich",
                    country = "CH",
                ).shouldSucceed()

        address.streetName shouldBe "Bahnhofstrasse"
        address.buildingNumber shouldBe "45"
        address.postCode shouldBe "8001"
        address.townName shouldBe "Zurich"
        address.country shouldBe "CH"
    }

    @Test
    fun `leaves out the optional parts that are blank`() {
        val address = PostalAddress.of(streetName = " ", townName = "London", country = "GB").shouldSucceed()

        address.streetName.shouldBeNull()
        address.postCode.shouldBeNull()
    }

    @Test
    fun `needs a town`() {
        PostalAddress.of(townName = "", country = "CH").shouldFail() shouldBe
            PostalAddressError.InvalidText(TextError.Blank("Town name"))
    }

    @Test
    fun `keeps every part within the length and character set of a SEPA message`() {
        PostalAddress.of(townName = "x".repeat(36), country = "CH").shouldFail() shouldBe
            PostalAddressError.InvalidText(TextError.TooLong("Town name", 35, 36))
        PostalAddress.of(postCode = "1".repeat(17), townName = "Bern", country = "CH").shouldFail() shouldBe
            PostalAddressError.InvalidText(TextError.TooLong("Post code", 16, 17))
        PostalAddress.of(streetName = "Calle Mayor nº 1", townName = "Madrid", country = "ES").shouldFail() shouldBe
            PostalAddressError.InvalidText(TextError.UnsupportedCharacters("Street name", setOf('º')))
    }

    @Test
    fun `needs a two-letter country code`() {
        PostalAddress.of(townName = "Zurich", country = "che").shouldFail() shouldBe
            PostalAddressError.InvalidCountryCode("CHE")
    }
}
