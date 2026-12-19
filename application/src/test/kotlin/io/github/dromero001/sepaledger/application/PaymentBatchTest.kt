package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class PaymentBatchTest {
    private val createdAt = Instant.parse("2026-12-19T10:15:30Z")
    private val messageId = MessageId.parse("MSG-7").shouldSucceed()
    private val debtor =
        OwnAccount(
            id = AccountId(UUID(0, 1)),
            name = partyName("Acme Industrial SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("CAIXESBBXXX"),
        )
    private val creditor =
        Counterparty(
            id = CounterpartyId(UUID(0, 2)),
            name = partyName("Northwind Traders"),
            iban = iban("DE89370400440532013000"),
            bic = null,
        )
    private val today = LocalDate.parse("2026-12-19")
    private val monday = LocalDate.parse("2026-12-21")
    private val tuesday = LocalDate.parse("2026-12-22")

    private fun transfer(
        n: Long,
        amount: String,
        date: LocalDate,
    ) = Transfer
        .draft(
            id = TransferId(UUID(1, n)),
            idempotencyKey = IdempotencyKey.parse("key-$n").shouldSucceed(),
            details =
                TransferDetails(
                    debtorAccountId = debtor.id,
                    creditorId = creditor.id,
                    amount = eur(amount),
                    endToEndId = EndToEndId.parse("E2E-$n").shouldSucceed(),
                    remittanceInformation = null,
                    requestedExecutionDate = date,
                ),
            createdAt = createdAt,
            today = monday,
        ).shouldSucceed()

    @Test
    fun `groups the transfers into one payment instruction per execution date, earliest first`() {
        val transfers =
            listOf(transfer(1, "10.00", tuesday), transfer(2, "20.00", monday), transfer(3, "30.00", tuesday))

        val batch = PaymentBatch.of(messageId, createdAt, debtor, transfers.map { it to creditor }, today)

        batch.instructions.map { it.requestedExecutionDate } shouldBe listOf(monday, tuesday)
        batch.instructions.map { instruction -> instruction.transactions.map { it.endToEndId.value } } shouldBe
            listOf(listOf("E2E-2"), listOf("E2E-1", "E2E-3"))
        batch.instructions.map { it.id } shouldBe listOf("MSG-7-1", "MSG-7-2")
    }

    @Test
    fun `counts the transactions and adds up their amounts in the batch and in each instruction`() {
        val transfers =
            listOf(transfer(1, "10.10", tuesday), transfer(2, "20.20", monday), transfer(3, "30.30", tuesday))

        val batch = PaymentBatch.of(messageId, createdAt, debtor, transfers.map { it to creditor }, today)

        batch.numberOfTransactions shouldBe 3
        batch.controlSum shouldBe eur("60.60")
        batch.instructions.map { it.numberOfTransactions } shouldBe listOf(1, 2)
        batch.instructions.map { it.controlSum } shouldBe listOf(eur("20.20"), eur("40.40"))
    }

    @Test
    fun `is initiated by the debtor`() {
        val transfers = listOf(transfer(1, "1.00", monday) to creditor)

        val batch = PaymentBatch.of(messageId, createdAt, debtor, transfers, today)

        batch.initiatingParty shouldBe debtor.name
        batch.instructions.single().debtor shouldBe debtor
    }

    @Test
    fun `keeps payment instruction ids within 35 characters`() {
        val longMessageId = MessageId.parse("M".repeat(35)).shouldSucceed()

        val transfers = listOf(transfer(1, "1.00", monday) to creditor)

        val batch = PaymentBatch.of(longMessageId, createdAt, debtor, transfers, today)

        batch.instructions.single().id shouldBe "M".repeat(33) + "-1"
    }

    @Test
    fun `executes today the transfers whose requested date has passed, as a bank would refuse a past date`() {
        val wednesday = LocalDate.parse("2026-12-23")
        val transfers =
            listOf(transfer(1, "10.00", monday), transfer(2, "20.00", tuesday), transfer(3, "5.00", wednesday))

        val batch = PaymentBatch.of(messageId, createdAt, debtor, transfers.map { it to creditor }, today = tuesday)

        batch.instructions.map { it.requestedExecutionDate } shouldBe listOf(tuesday, wednesday)
        batch.instructions.map { it.numberOfTransactions } shouldBe listOf(2, 1)
        batch.movedToToday shouldBe 1
    }
}
