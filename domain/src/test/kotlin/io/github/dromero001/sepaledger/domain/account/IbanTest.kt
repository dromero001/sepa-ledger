package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class IbanTest {
    @ParameterizedTest
    @ValueSource(
        strings = [
            "DE89370400440532013000",
            "ES9121000418450200051332",
            "FR1420041010050500013M02606",
            "GB29NWBK60161331926819",
            "NL91ABNA0417164300",
            "BE68539007547034",
            "IT60X0542811101000000123456",
            "AT611904300234573201",
            "NO9386011117947",
            "MT84MALT011000012345MTLCAST001S",
            "RS35260005601001611379",
        ],
    )
    fun `accepts valid IBANs from SEPA countries`(text: String) {
        Iban.parse(text).shouldSucceed().value shouldBe text
    }

    @Test
    fun `normalizes the paper format by removing spaces and upper-casing`() {
        Iban.parse(" de89 3704 0044 0532 0130 00 ").shouldSucceed().value shouldBe "DE89370400440532013000"
    }

    @Test
    fun `is shown in groups of four characters`() {
        Iban.parse("FR1420041010050500013M02606").shouldSucceed().formatted() shouldBe
            "FR14 2004 1010 0505 0001 3M02 606"
    }

    @Test
    fun `exposes its country code`() {
        Iban.parse("ES9121000418450200051332").shouldSucceed().countryCode shouldBe "ES"
    }

    @Test
    fun `tells whether its bank is in the European Economic Area`() {
        Iban.parse("ES9121000418450200051332").shouldSucceed().isInEea shouldBe true
        Iban.parse("NO9386011117947").shouldSucceed().isInEea shouldBe true
        Iban.parse("GB29NWBK60161331926819").shouldSucceed().isInEea shouldBe false
        Iban.parse("CH9300762011623852957").shouldSucceed().isInEea shouldBe false
        Iban.parse("RS35260005601001611379").shouldSucceed().isInEea shouldBe false
    }

    @Test
    fun `rejects an empty IBAN`() {
        Iban.parse("  ").shouldFail() shouldBe IbanError.Empty
    }

    @Test
    fun `rejects characters other than letters and digits`() {
        Iban.parse("DE89-3704-0044-0532-0130-00").shouldFail() shouldBe IbanError.InvalidCharacters(setOf('-'))
    }

    @Test
    fun `rejects letters outside ASCII instead of upper-casing them into something else`() {
        Iban.parse("DE89370400440532013000ß").shouldFail() shouldBe IbanError.InvalidCharacters(setOf('ß'))
    }

    @Test
    fun `rejects an IBAN that does not start with a country code`() {
        Iban.parse("1289370400440532013000").shouldFail() shouldBe IbanError.InvalidCountryCode("12")
    }

    @Test
    fun `rejects countries outside SEPA`() {
        Iban.parse("BR1800360305000010009795493C1").shouldFail() shouldBe IbanError.CountryNotInSepa("BR")
    }

    @Test
    fun `rejects an IBAN with the wrong length for its country`() {
        Iban.parse("ES91210004184502000513").shouldFail() shouldBe
            IbanError.WrongLength(countryCode = "ES", expected = 24, actual = 22)
    }

    @Test
    fun `rejects check digits that are not digits`() {
        Iban.parse("DEXX370400440532013000").shouldFail() shouldBe IbanError.InvalidCheckDigits("XX")
    }

    @Test
    fun `rejects an IBAN whose check digits do not match`() {
        Iban.parse("DE88370400440532013000").shouldFail() shouldBe IbanError.ChecksumMismatch
    }

    @Test
    fun `explains every error in words`() {
        IbanError.WrongLength("ES", expected = 24, actual = 22).message shouldBe
            "An IBAN from ES has 24 characters, not 22"
        IbanError.ChecksumMismatch.message shouldBe "The check digits do not match: there is a typo in the IBAN"
    }

    @Test
    fun `detects any single mistyped digit`() =
        propertyTest {
            val valid = "DE89370400440532013000"
            checkAll(Arb.int(2 until valid.length), Arb.element(('0'..'9').toList())) { position, digit ->
                val typo = valid.replaceRange(position, position + 1, digit.toString())
                if (typo != valid) Iban.parse(typo).shouldFail() shouldBe IbanError.ChecksumMismatch
            }
        }

    @Test
    fun `detects two adjacent characters swapped`() =
        propertyTest {
            val valid = "GB29NWBK60161331926819"
            checkAll(Arb.int(4 until valid.length - 1)) { position ->
                val swapped =
                    valid.substring(0, position) + valid[position + 1] + valid[position] + valid.substring(position + 2)
                if (swapped != valid) Iban.parse(swapped).shouldFail() shouldBe IbanError.ChecksumMismatch
            }
        }

    @Test
    fun `parses its own formatted and electronic forms back to the same IBAN`() =
        propertyTest {
            checkAll(Arb.iban()) { iban ->
                Iban.parse(iban.formatted()).shouldSucceed() shouldBe iban
                Iban.parse(iban.value).shouldSucceed() shouldBe iban
            }
        }
}
