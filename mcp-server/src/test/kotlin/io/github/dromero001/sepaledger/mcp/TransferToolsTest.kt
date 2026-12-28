package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.RejectTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.TransferNotFound
import io.github.dromero001.sepaledger.application.TransferNotRejected
import io.github.dromero001.sepaledger.application.createTransfer
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import java.util.UUID

class TransferToolsTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `lists the transfers newest first, with their parties and references`() {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        app.callTool("list_transfers").shouldSucceed() shouldBe
            json(
                """
                {"transfers": [{
                  "id": "${draft.id}",
                  "status": "DRAFT",
                  "amount": {"amount": "100.00", "currency": "EUR"},
                  "debtor": {"id": "${debtor.id}", "name": "Acme Industrial SL", "iban": "ES9121000418450200051332"},
                  "creditor": {"id": "${creditor.id}", "name": "Northwind Traders", "iban": "DE89370400440532013000"},
                  "end_to_end_id": "INV-2026-0042",
                  "remittance_information": "Invoice 2026-0042",
                  "requested_execution_date": "2026-12-21",
                  "created_at": "2026-12-19T09:00:00Z"
                }]}
                """,
            )
    }

    @Test
    fun `lists only the transfers in one status`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        val sent = app.givenSentTransfer(debtor, creditor)

        app.callTool("list_transfers", """{"status": "SENT"}""").shouldSucceed().transfers() shouldBe
            listOf("${sent.id} SENT")
    }

    @Test
    fun `refuses a status that does not exist`() {
        app.callTool("list_transfers", """{"status": "PAID"}""").shouldFail() shouldBe
            ArgumentError.InvalidArgument(
                "status",
                "'PAID' is not one of DRAFT, SUBMITTED, SENT, SETTLED, REJECTED, DISCARDED, RETURNED",
            )
    }

    @Test
    fun `shows a transfer with its message id, reject reason and the journal entries it booked`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("40.00"))
        app.rejectTransfer.execute(RejectTransfer(sent.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        val shown = app.callTool("get_transfer", """{"transfer_id": "${sent.id}"}""").shouldSucceed()

        shown.getValue("transfer").jsonObject.let { transfer ->
            transfer.getValue("status").jsonPrimitive.content shouldBe "REJECTED"
            transfer.getValue("message_id").jsonPrimitive.content shouldBe "MSG-1"
            transfer.getValue("reject_reason") shouldBe json("""{"code": "AC04", "description": "Account closed"}""")
            transfer.getValue("idempotency_key").jsonPrimitive.content shouldBe sent.idempotencyKey.value
        }
        val entries = shown.getValue("journal_entries").jsonArray.map { it.jsonObject }
        entries.map { it.getValue("description").jsonPrimitive.content } shouldBe
            listOf(
                "Funds reserved for transfer INV-2026-0042",
                "Transfer INV-2026-0042 rejected: AC04 Account closed",
            )
        entries.first().getValue("postings") shouldBe
            json(
                """
                [{"account": "own account ${debtor.id}", "amount": {"amount": "-40.00", "currency": "EUR"}},
                 {"account": "SEPA_CLEARING", "amount": {"amount": "40.00", "currency": "EUR"}}]
                """,
            )
        entries
            .last()
            .getValue("reverses")
            .jsonPrimitive.content shouldBe
            entries
                .first()
                .getValue("id")
                .jsonPrimitive.content
    }

    @Test
    fun `reports a transfer that does not exist`() {
        val unknown = UUID(5, 5)

        app.callTool("get_transfer", """{"transfer_id": "$unknown"}""").shouldFail() shouldBe
            TransferNotFound(TransferId(unknown))
    }

    @Test
    fun `explains a rejection with the built-in guide, without any assistant`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        app.rejectTransfer.execute(RejectTransfer(submitted.id, RejectReason.CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        app.callTool("explain_rejection", """{"transfer_id": "${submitted.id}"}""").shouldSucceed() shouldBe
            json(
                """
                {
                  "transfer_id": "${submitted.id}",
                  "reason": {"code": "AC04", "description": "Account closed"},
                  "meaning": "The counterparty's bank says the account with this IBAN has been closed.",
                  "next_step": "Ask the counterparty for their new account details, update the counterparty and create a new transfer."
                }
                """,
            )
        app.languageModel.prompts shouldBe emptyList()
    }

    @Test
    fun `explains only a rejected transfer`() {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        app.callTool("explain_rejection", """{"transfer_id": "${draft.id}"}""").shouldFail() shouldBe
            TransferNotRejected(draft.id, TransferStatus.DRAFT)
    }

    private fun json(text: String) = Json.parseToJsonElement(text)

    private fun JsonObject.transfers(): List<String> =
        getValue("transfers").jsonArray.map { element ->
            val transfer = element.jsonObject
            "${transfer.getValue("id").jsonPrimitive.content} ${transfer.getValue("status").jsonPrimitive.content}"
        }
}
