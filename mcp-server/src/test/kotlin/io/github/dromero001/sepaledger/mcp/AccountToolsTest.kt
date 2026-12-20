package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.AccountNotFound
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.addCounterparty
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import java.util.UUID

class AccountToolsTest {
    private val app = TestApplication()

    @Test
    fun `lists the own accounts with their balances, amounts as decimal text and never as numbers`() {
        val account = app.givenAccount(openingBalance = eur("1250.50"))

        app.callTool("list_accounts").shouldSucceed() shouldBe
            json(
                """
                {"accounts": [{
                  "id": "${account.id}",
                  "name": "Acme Industrial SL",
                  "iban": "ES9121000418450200051332",
                  "bic": "CAIXESBBXXX",
                  "balance": {"amount": "1250.50", "currency": "EUR"}
                }]}
                """,
            )
    }

    @Test
    fun `lists the counterparties, with their address when they have one`() {
        val address = PostalAddress.of("Bahnhofstrasse", "1", "8001", "Zurich", "CH").shouldSucceed()
        val counterparty =
            app.addCounterparty.execute(addCounterparty(bic = null, address = address)).shouldSucceed()

        app.callTool("list_counterparties").shouldSucceed() shouldBe
            json(
                """
                {"counterparties": [{
                  "id": "${counterparty.id}",
                  "name": "Northwind Traders",
                  "iban": "DE89370400440532013000",
                  "address": {"street_name": "Bahnhofstrasse", "building_number": "1", "post_code": "8001",
                              "town_name": "Zurich", "country": "CH"}
                }]}
                """,
            )
    }

    @Test
    fun `shows a statement page by page, oldest first, with the running balance`() {
        val account = app.givenAccount(openingBalance = eur("1000.00"))
        val creditor = app.givenCounterparty()
        val first = app.givenSubmittedTransfer(account, creditor, amount = eur("100.00"))
        app.givenSubmittedTransfer(account, creditor, amount = eur("50.00"))

        val page =
            app
                .callTool("get_account_statement", """{"account_id": "${account.id}", "offset": 1, "limit": 1}""")
                .shouldSucceed()

        page shouldBe
            json(
                """
                {
                  "account": {"id": "${account.id}", "name": "Acme Industrial SL",
                              "iban": "ES9121000418450200051332"},
                  "closing_balance": {"amount": "850.00", "currency": "EUR"},
                  "total_lines": 3,
                  "offset": 1,
                  "lines": [{
                    "entry_id": "${page.lineEntryId()}",
                    "booked_at": "2026-12-19T09:00:00Z",
                    "description": "Funds reserved for transfer INV-2026-0042",
                    "amount": {"amount": "-100.00", "currency": "EUR"},
                    "running_balance": {"amount": "900.00", "currency": "EUR"},
                    "transfer_id": "${first.id}"
                  }],
                  "next_offset": 2
                }
                """,
            )
    }

    @Test
    fun `shows the first fifty lines of a statement unless asked otherwise, and no next page after the last`() {
        val account = app.givenAccount()

        val page = app.callTool("get_account_statement", """{"account_id": "${account.id}"}""").shouldSucceed()

        page["offset"]?.jsonPrimitive?.int shouldBe 0
        page["lines"]?.jsonArray?.size shouldBe 1
        page.containsKey("next_offset") shouldBe false
    }

    @Test
    fun `refuses a statement page larger than two hundred lines`() {
        val account = app.givenAccount()

        app
            .callTool("get_account_statement", """{"account_id": "${account.id}", "limit": 500}""")
            .shouldFail() shouldBe ArgumentError.InvalidArgument("limit", "500 is not between 1 and 200")
    }

    @Test
    fun `reports an account that does not exist`() {
        val unknown = UUID(7, 7)

        app.callTool("get_account_statement", """{"account_id": "$unknown"}""").shouldFail() shouldBe
            AccountNotFound(AccountId(unknown))
    }

    @Test
    fun `refuses an account id that is not an id`() {
        app.callTool("get_account_statement", """{"account_id": "ES9121000418450200051332"}""").shouldFail() shouldBe
            ArgumentError.InvalidArgument("account_id", "'ES9121000418450200051332' is not an id")
    }

    private fun json(text: String) = Json.parseToJsonElement(text)

    private fun JsonObject.lineEntryId(): String =
        getValue("lines")
            .jsonArray
            .single()
            .jsonObject
            .getValue("entry_id")
            .jsonPrimitive.content
}
