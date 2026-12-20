package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test

class ArgumentsTest {
    private val parameters =
        listOf(
            Parameter("name", ParameterType.TEXT, "A text"),
            Parameter("count", ParameterType.INTEGER, "A number"),
        )

    private fun <T> read(
        json: String,
        block: Arguments.() -> T,
    ): Outcome<DomainError, T> =
        Arguments.read(Json.parseToJsonElement(json).jsonObject, parameters) { success(block()) }

    @Test
    fun `reads a null or blank optional text as absent`() {
        read("""{"name": null}""") { optionalText("name") }.shouldSucceed() shouldBe null
        read("""{"name": "  "}""") { optionalText("name") }.shouldSucceed() shouldBe null
    }

    @Test
    fun `refuses a number or an object where a text is expected`() {
        read("""{"name": 42}""") { text("name") }.shouldFail() shouldBe
            ArgumentError.WrongArgumentType("name", "a string")
        read("""{"name": {"a": 1}}""") { text("name") }.shouldFail() shouldBe
            ArgumentError.WrongArgumentType("name", "a string")
    }

    @Test
    fun `reads a whole number, or the default when it is absent or null`() {
        read("""{"count": 7}""") { integer("count", default = 1, range = 0..10) }.shouldSucceed() shouldBe 7
        read("""{"count": null}""") { integer("count", default = 1, range = 0..10) }.shouldSucceed() shouldBe 1
    }

    @Test
    fun `refuses a number written as text, with decimals or out of range`() {
        listOf(""""7"""", "7.5", "[7]").forEach { value ->
            read("""{"count": $value}""") { integer("count", default = 1, range = 0..10) }.shouldFail() shouldBe
                ArgumentError.WrongArgumentType("count", "a whole number")
        }
        read("""{"count": -1}""") { integer("count", default = 1, range = 0..10) }.shouldFail() shouldBe
            ArgumentError.InvalidArgument("count", "-1 is not between 0 and 10")
    }

    @Test
    fun `refuses an id that only resembles one`() {
        read("""{"name": "1-2-3-4-5"}""") { parsed("name", ::transferId) }.shouldFail() shouldBe
            ArgumentError.InvalidArgument("name", "'1-2-3-4-5' is not an id")
    }
}
