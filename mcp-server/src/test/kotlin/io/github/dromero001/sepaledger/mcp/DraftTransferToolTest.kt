package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.CreateTransferError
import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.github.dromero001.sepaledger.application.SubmitTransfer
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.MoneyError
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

class DraftTransferToolTest {
    private val actor = McpClientUser(FixedCurrentUser("david")).apply { identifiedBy { "Inspector 0.9" } }
    private val app = TestApplication(currentUser = actor)
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    private fun arguments(
        key: String = "invoice-2026-0042",
        amount: String = "\"250.00\"",
        date: String? = "2026-12-21",
        extra: String = "",
    ) = """
        {"idempotency_key": "$key", "debtor_account_id": "${debtor.id}", "creditor_id": "${creditor.id}",
         "amount": $amount, "end_to_end_id": "INV-2026-0042", "remittance_information": "Invoice 2026-0042"
         ${date?.let { """, "requested_execution_date": "$it"""" }.orEmpty()} $extra}
        """

    @Test
    fun `creates a draft, which moves no money and is audited with the MCP client as the actor`() {
        val answer = app.callTool("create_draft_transfer", arguments()).shouldSucceed()

        val transfer =
            app.listTransfers
                .execute()
                .single()
                .transfer
        transfer.status shouldBe TransferStatus.DRAFT
        transfer.idempotencyKey.value shouldBe "invoice-2026-0042"
        transfer.details.amount shouldBe eur("250.00")
        transfer.details.remittanceInformation?.value shouldBe "Invoice 2026-0042"
        answer
            .getValue("transfer")
            .jsonObject
            .getValue("id")
            .jsonPrimitive.content shouldBe transfer.id.toString()
        answer.getValue("note").jsonPrimitive.content shouldBe
            "This is a DRAFT: no money has moved. A person must review and submit it in the SEPA Ledger desktop " +
            "application."
        app.listAccounts
            .execute()
            .single()
            .balance shouldBe eur("1000.00")
        app.auditLog.findAll().last().let { record ->
            record.command shouldBe "CreateTransfer"
            record.result shouldBe AuditResult.SUCCEEDED
            record.user shouldBe "david via MCP client Inspector 0.9"
        }
    }

    @Test
    fun `returns the same draft when the same request is sent again with its key`() {
        val first = app.callTool("create_draft_transfer", arguments()).shouldSucceed()

        app.callTool("create_draft_transfer", arguments()).shouldSucceed() shouldBe first
        app.listTransfers.execute() shouldHaveSize 1
    }

    @Test
    fun `refuses a key already used for a different transfer`() {
        app.callTool("create_draft_transfer", arguments()).shouldSucceed()

        app.callTool("create_draft_transfer", arguments(amount = "\"260.00\"")).shouldFail() shouldBe
            CreateTransferError.IdempotencyKeyReused(IdempotencyKey.parse("invoice-2026-0042").shouldSucceed())
    }

    @Test
    fun `needs an idempotency key`() {
        val withoutKey = arguments().replace(""""idempotency_key": "invoice-2026-0042",""", "")

        app.callTool("create_draft_transfer", withoutKey).shouldFail() shouldBe
            ArgumentError.MissingArgument("idempotency_key")
    }

    @Test
    fun `refuses an amount sent as a JSON number, which a client may have read as floating point`() {
        app.callTool("create_draft_transfer", arguments(amount = "250.00")).shouldFail() shouldBe
            ArgumentError.WrongArgumentType("amount", "a string")
    }

    @Test
    fun `refuses an amount with more decimals than euros have, instead of rounding it`() {
        app.callTool("create_draft_transfer", arguments(amount = "\"250.005\"")).shouldFail() shouldBe
            ArgumentError.InvalidArgument("amount", MoneyError.TooManyDecimals(EUR, BigDecimal("250.005")).message)
    }

    @Test
    fun `leaves the business rules to the use case`() {
        app.callTool("create_draft_transfer", arguments(amount = "\"0.00\"")).shouldFail() shouldBe
            CreateTransferError.InvalidTransfer(TransferError.AmountNotPositive)
    }

    @Test
    fun `refuses an argument it does not know, so a misspelt optional one is never silently left out`() {
        app.callTool("create_draft_transfer", arguments(extra = """, "remittance_info": "x"""")).shouldFail() shouldBe
            ArgumentError.UnknownArgument("remittance_info")
    }

    @Test
    fun `asks for today's execution when no date is given`() {
        app.callTool("create_draft_transfer", arguments(date = null)).shouldSucceed()

        app.listTransfers
            .execute()
            .single()
            .transfer.details.requestedExecutionDate shouldBe LocalDate.parse("2026-12-19")
    }

    @Test
    fun `refuses a date that is not written as YYYY-MM-DD`() {
        app.callTool("create_draft_transfer", arguments(date = "21/12/2026")).shouldFail() shouldBe
            ArgumentError.InvalidArgument(
                "requested_execution_date",
                "'21/12/2026' is not a date written as YYYY-MM-DD",
            )
    }

    @Test
    fun `reports a debtor account that does not exist`() {
        val unknown = AccountId(UUID(3, 3))
        val wrongDebtor = arguments().replace(debtor.id.toString(), unknown.toString())

        app.callTool("create_draft_transfer", wrongDebtor).shouldFail() shouldBe
            CreateTransferError.DebtorAccountNotFound(unknown)
    }

    @Test
    fun `a replayed key does not call a transfer that went on a draft`() {
        app.callTool("create_draft_transfer", arguments()).shouldSucceed()
        val id =
            app.listTransfers
                .execute()
                .single()
                .transfer.id
        app.submitTransfer.execute(SubmitTransfer(id)).shouldSucceed()

        val answer = app.callTool("create_draft_transfer", arguments()).shouldSucceed()

        answer.getValue("note").jsonPrimitive.content shouldBe
            "This key had already created this transfer, which is now SUBMITTED: nothing was created."
    }
}
