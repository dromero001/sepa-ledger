package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.util.UUID

class ExplainRejectionTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    private fun givenRejectedTransfer(reason: RejectReason = RejectReason.CLOSED_ACCOUNT_NUMBER) =
        app.givenSentTransfer(debtor, creditor, amount = eur("400.00")).also {
            app.rejectTransfer.execute(RejectTransfer(it.id, reason)).shouldSucceed()
        }

    @Test
    fun `returns the assistant's explanation of a rejected transfer`() {
        val rejected = givenRejectedTransfer()
        app.languageModel.answer = success("The account was closed; ask for the new IBAN.")

        app.explainRejection.execute(ExplainRejection(rejected.id)).shouldSucceed() shouldBe
            "The account was closed; ask for the new IBAN."
    }

    @Test
    fun `sends the reason code and the facts of the transfer, but no names, IBANs or remittance information`() {
        val rejected = givenRejectedTransfer()

        app.explainRejection.execute(ExplainRejection(rejected.id)).shouldSucceed()

        val prompt = app.languageModel.prompts.single()
        prompt.instructions shouldContain "never claim to have done anything"
        prompt.input shouldBe
            """
            Reason code: AC04 (Account closed)
            What the code usually means: The counterparty's bank says the account with this IBAN has been closed.
            Amount: 400.00 EUR
            Requested execution date: 2026-12-21
            Sent to the bank before the rejection: yes
            Country of the counterparty's bank: DE (inside the EEA)
            Counterparty's BIC given: yes
            Counterparty's postal address given: no
            Debtor's postal address given: no
            """.trimIndent()
        listOf(creditor.name.value, creditor.iban.value, debtor.name.value, debtor.iban.value).forEach {
            prompt.input shouldNotContain it
        }
    }

    @Test
    fun `records in the audit log that an explanation was asked for, without what the assistant said`() {
        val rejected = givenRejectedTransfer()
        app.languageModel.answer = success("Something only the user should read.")

        app.explainRejection.execute(ExplainRejection(rejected.id)).shouldSucceed()

        val record = app.auditLog.findAll().last()
        record.command shouldBe "ExplainRejection"
        record.result shouldBe AuditResult.SUCCEEDED
        record.message shouldBe "The assistant explained the rejection of transfer ${rejected.id} (AC04)"
    }

    @Test
    fun `does not keep the ledger waiting, as the model is asked outside any database transaction`() {
        val rejected = givenRejectedTransfer()
        val transactions = app.transactions as DirectTransactionRunner
        var askedInTransaction: Boolean? = null
        app.languageModel.onCall = { askedInTransaction = transactions.isActive }

        app.explainRejection.execute(ExplainRejection(rejected.id)).shouldSucceed()

        askedInTransaction shouldBe false
    }

    @Test
    fun `only explains rejected transfers, without asking the model`() {
        val sent = app.givenSentTransfer(debtor, creditor)

        app.explainRejection.execute(ExplainRejection(sent.id)).shouldFail() shouldBe
            TransferNotRejected(sent.id, TransferStatus.SENT)
        app.explainRejection.execute(ExplainRejection(TransferId(UUID(9, 9)))).shouldFail() shouldBe
            TransferNotFound(TransferId(UUID(9, 9)))
        app.languageModel.prompts.shouldBeEmpty()
    }

    @Test
    fun `reports why the assistant gave no answer, and records the refusal`() {
        val rejected = givenRejectedTransfer()
        app.languageModel.answer = failure(ModelError.TimedOut(60))

        val error = app.explainRejection.execute(ExplainRejection(rejected.id)).shouldFail()

        error shouldBe AssistantUnavailable(ModelError.TimedOut(60))
        error.message shouldBe "The assistant did not answer within 60 seconds"
        app.auditLog
            .findAll()
            .last()
            .result shouldBe AuditResult.REJECTED
    }
}
