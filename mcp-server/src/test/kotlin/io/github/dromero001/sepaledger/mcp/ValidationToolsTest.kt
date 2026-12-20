package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class ValidationToolsTest {
    private val app = TestApplication()

    @Test
    fun `validates an IBAN typed with spaces and in lower case`() {
        app.callTool("validate_iban", """{"iban": "ch93 0076 2011 6238 5295 7"}""").shouldSucceed() shouldBe
            json(
                """
                {"valid": true, "iban": "CH9300762011623852957", "formatted": "CH93 0076 2011 6238 5295 7",
                 "country_code": "CH", "in_eea": false}
                """,
            )
    }

    @Test
    fun `says why an IBAN is not valid, as an answer and not as an error`() {
        app.callTool("validate_iban", """{"iban": "ES9121000418450200051333"}""").shouldSucceed() shouldBe
            json("""{"valid": false, "problem": "${ibanProblem("ES9121000418450200051333")}"}""")
    }

    @Test
    fun `validates a BIC and names its parts`() {
        app.callTool("validate_bic", """{"bic": "CAIXESBBXXX"}""").shouldSucceed() shouldBe
            json(
                """
                {"valid": true, "bic": "CAIXESBBXXX", "institution_code": "CAIX", "country_code": "ES",
                 "location_code": "BB", "branch_code": "XXX"}
                """,
            )
    }

    @Test
    fun `says why a BIC is not valid`() {
        app.callTool("validate_bic", """{"bic": "CAIX"}""").shouldSucceed() shouldBe
            json("""{"valid": false, "problem": "${bicProblem("CAIX")}"}""")
    }

    @Test
    fun `needs the text to validate`() {
        app.callTool("validate_iban").shouldFail() shouldBe ArgumentError.MissingArgument("iban")
    }

    private fun ibanProblem(text: String) = Iban.parse(text).shouldFail().message

    private fun bicProblem(text: String) = Bic.parse(text).shouldFail().message

    private fun json(text: String) = Json.parseToJsonElement(text)
}
