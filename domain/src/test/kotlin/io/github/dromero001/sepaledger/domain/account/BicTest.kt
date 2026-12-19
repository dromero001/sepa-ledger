package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class BicTest {
    @ParameterizedTest
    @ValueSource(strings = ["DEUTDEFF", "DEUTDEFF500", "CAIXESBBXXX", "BSCHESMM", "NWBKGB2L"])
    fun `accepts BICs of eight and eleven characters`(text: String) {
        Bic.parse(text).shouldSucceed().value shouldBe text
    }

    @Test
    fun `normalizes surrounding spaces and lower case`() {
        Bic.parse(" caixesbbxxx ").shouldSucceed().value shouldBe "CAIXESBBXXX"
    }

    @Test
    fun `exposes the parts of the code`() {
        val bic = Bic.parse("DEUTDEFF500").shouldSucceed()

        bic.institutionCode shouldBe "DEUT"
        bic.countryCode shouldBe "DE"
        bic.locationCode shouldBe "FF"
        bic.branchCode shouldBe "500"
    }

    @Test
    fun `has no branch code when it has eight characters`() {
        Bic
            .parse("DEUTDEFF")
            .shouldSucceed()
            .branchCode
            .shouldBeNull()
    }

    @Test
    fun `rejects an empty BIC`() {
        Bic.parse("").shouldFail() shouldBe BicError.Empty
    }

    @ParameterizedTest
    @ValueSource(strings = ["DEUTDE", "DEUTDEFF5", "DEUTDEFF5000"])
    fun `rejects lengths other than eight and eleven`(text: String) {
        Bic.parse(text).shouldFail() shouldBe BicError.WrongLength(text.length)
    }

    @Test
    fun `rejects characters other than letters and digits`() {
        Bic.parse("DEUT DE-F").shouldFail() shouldBe BicError.InvalidCharacters(setOf('-'))
    }

    @Test
    fun `rejects letters outside ASCII instead of upper-casing them into something else`() {
        Bic.parse("DEUTDEFß").shouldFail() shouldBe BicError.InvalidCharacters(setOf('ß'))
    }

    @Test
    fun `rejects a country code that is not two letters`() {
        Bic.parse("DEUT1EFF").shouldFail() shouldBe BicError.InvalidCountryCode("1E")
    }

    @Test
    fun `explains every error in words`() {
        BicError.WrongLength(9).message shouldBe "A BIC has 8 or 11 characters, not 9"
    }
}
