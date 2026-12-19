package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FieldsAnswerTest {
    private val fields = listOf("iban", "amount", "bic")

    @Test
    fun `reads the named texts of a JSON object, leaving out the ones that are null or missing`() {
        FieldsAnswer
            .parse(
                """{"iban": "ES91 2100", "bic": null, "other": "ignored"}""",
                fields,
            ).shouldSucceed() shouldBe
            mapOf("iban" to "ES91 2100")
    }

    @Test
    fun `keeps a number as it was written, so that no decimal is lost`() {
        FieldsAnswer.parse("""{"amount": 1250.50}""", fields).shouldSucceed() shouldBe mapOf("amount" to "1250.50")
    }

    @Test
    fun `finds the object inside a code block or a sentence, as some models write it`() {
        val answer =
            """
            Here are the fields:
            ```json
            {"iban": "ES91"}
            ```
            Check them.
            """.trimIndent()

        FieldsAnswer.parse(answer, fields).shouldSucceed() shouldBe mapOf("iban" to "ES91")
    }

    @Test
    fun `refuses anything but an object of texts`() {
        FieldsAnswer.parse("I cannot find an IBAN.", fields).shouldFail() shouldBe
            ModelError.MalformedAnswer("it holds no JSON object")
        FieldsAnswer.parse("""{"iban": "ES91", }""", fields).shouldFail() shouldBe
            ModelError.MalformedAnswer("it is not valid JSON")
        FieldsAnswer.parse("""{"iban": {"value": "ES91"}}""", fields).shouldFail() shouldBe
            ModelError.MalformedAnswer("'iban' is not a text")
        FieldsAnswer.parse("""{"amount": true}""", fields).shouldFail() shouldBe
            ModelError.MalformedAnswer("'amount' is not a text")
    }
}
