package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.DRAFT
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.REJECTED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SENT
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SETTLED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SUBMITTED
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.Currency
import java.util.UUID

class TransferTest {
    private val today = LocalDate.parse("2026-12-19")
    private val createdAt = Instant.parse("2026-12-19T09:30:00Z")
    private val messageId = MessageId.parse("MSG-0001").shouldSucceed()
    private val details =
        TransferDetails(
            debtorAccountId = AccountId(UUID.fromString("00000000-0000-0000-0000-00000000000a")),
            creditorId = CounterpartyId(UUID.fromString("00000000-0000-0000-0000-00000000000b")),
            amount = eur("250.00"),
            endToEndId = EndToEndId.parse("INV-2026-0042").shouldSucceed(),
            remittanceInformation = RemittanceInformation.parse("Invoice 2026-0042").shouldSucceed(),
            requestedExecutionDate = today.plusDays(2),
        )

    private fun draft(details: TransferDetails = this.details) =
        Transfer.draft(
            id = TransferId(UUID.fromString("00000000-0000-0000-0000-000000000001")),
            idempotencyKey = IdempotencyKey.parse("key-1").shouldSucceed(),
            details = details,
            createdAt = createdAt,
            today = today,
        )

    @Nested
    inner class `A new transfer` {
        @Test
        fun `starts as a draft with the requested details`() {
            val transfer = draft().shouldSucceed()

            transfer.status shouldBe DRAFT
            transfer.details shouldBe details
            transfer.createdAt shouldBe createdAt
            transfer.messageId.shouldBeNull()
            transfer.rejectReason.shouldBeNull()
        }

        @Test
        fun `must be for a positive amount`() {
            draft(details.copy(amount = eur("0.00"))).shouldFail() shouldBe TransferError.AmountNotPositive
            draft(details.copy(amount = eur("-1.00"))).shouldFail() shouldBe TransferError.AmountNotPositive
        }

        @Test
        fun `cannot exceed the SEPA maximum of almost a billion euros`() {
            draft(details.copy(amount = eur("999999999.99"))).shouldSucceed()
            draft(details.copy(amount = eur("1000000000.00"))).shouldFail() shouldBe
                TransferError.AmountAboveSepaMaximum(eur("999999999.99"))
        }

        @Test
        fun `must be in euros`() {
            val dollars = Money.parse("10.00", Currency.getInstance("USD")).shouldSucceed()

            draft(details.copy(amount = dollars)).shouldFail() shouldBe
                TransferError.CurrencyNotSupported(dollars.currency)
        }

        @Test
        fun `can be requested for today but not for a past date`() {
            draft(details.copy(requestedExecutionDate = today)).shouldSucceed()
            draft(details.copy(requestedExecutionDate = today.minusDays(1))).shouldFail() shouldBe
                TransferError.ExecutionDateInPast(today.minusDays(1), today)
        }

        @Test
        fun `checks an amount on its own, as a form does while the user types`() {
            Transfer.checkAmount(eur("12.50")).shouldSucceed() shouldBe eur("12.50")
            Transfer.checkAmount(eur("0.00")).shouldFail() shouldBe TransferError.AmountNotPositive
            Transfer.checkAmount(eur("1000000000.00")).shouldFail() shouldBe
                TransferError.AmountAboveSepaMaximum(Transfer.SEPA_MAXIMUM)
        }

        @Test
        fun `checks an execution date on its own`() {
            Transfer.checkExecutionDate(today, today).shouldSucceed() shouldBe today
            Transfer.checkExecutionDate(today.minusDays(1), today).shouldFail() shouldBe
                TransferError.ExecutionDateInPast(today.minusDays(1), today)
        }
    }

    @Nested
    inner class `The life cycle` {
        @Test
        fun `goes from draft to submitted, sent and settled`() {
            val submitted = draft().shouldSucceed().submit().shouldSucceed()
            val sent = submitted.markSent(messageId).shouldSucceed()
            val settled = sent.settle().shouldSucceed()

            submitted.status shouldBe SUBMITTED
            sent.status shouldBe SENT
            sent.messageId shouldBe messageId
            settled.status shouldBe SETTLED
            settled.messageId shouldBe messageId
        }

        @Test
        fun `rejects a submitted or sent transfer with a reason`() {
            val submitted = draft().shouldSucceed().submit().shouldSucceed()
            val sent = submitted.markSent(messageId).shouldSucceed()

            submitted.reject(RejectReason.INSUFFICIENT_FUNDS).shouldSucceed().rejectReason shouldBe
                RejectReason.INSUFFICIENT_FUNDS
            sent.reject(RejectReason.CLOSED_ACCOUNT_NUMBER).shouldSucceed().status shouldBe REJECTED
        }

        @Test
        fun `refuses transitions the state machine does not allow`() {
            val transfer = draft().shouldSucceed()
            val settled =
                transfer
                    .submit()
                    .shouldSucceed()
                    .markSent(messageId)
                    .shouldSucceed()
                    .settle()
                    .shouldSucceed()

            transfer.markSent(messageId).shouldFail() shouldBe TransferError.IllegalTransition(DRAFT, SENT)
            transfer.settle().shouldFail() shouldBe TransferError.IllegalTransition(DRAFT, SETTLED)
            transfer.reject(RejectReason.DUPLICATION).shouldFail() shouldBe
                TransferError.IllegalTransition(DRAFT, REJECTED)
            settled.submit().shouldFail() shouldBe TransferError.IllegalTransition(SETTLED, SUBMITTED)
            settled.reject(RejectReason.DUPLICATION).shouldFail() shouldBe
                TransferError.IllegalTransition(SETTLED, REJECTED)
        }

        @Test
        fun `explains an illegal transition in words`() {
            TransferError.IllegalTransition(SETTLED, REJECTED).message shouldBe
                "A SETTLED transfer cannot become REJECTED"
        }
    }

    @Nested
    inner class `Restoring from storage` {
        @Test
        fun `refuses a sent transfer without the message it was sent in`() {
            val transfer = draft().shouldSucceed()

            shouldThrow<IllegalArgumentException> {
                Transfer.restore(
                    id = transfer.id,
                    idempotencyKey = transfer.idempotencyKey,
                    details = transfer.details,
                    createdAt = transfer.createdAt,
                    status = SENT,
                    messageId = null,
                    rejectReason = null,
                )
            }
        }

        @Test
        fun `refuses a rejected transfer without a reason`() {
            val transfer = draft().shouldSucceed()

            shouldThrow<IllegalArgumentException> {
                Transfer.restore(
                    id = transfer.id,
                    idempotencyKey = transfer.idempotencyKey,
                    details = transfer.details,
                    createdAt = transfer.createdAt,
                    status = REJECTED,
                    messageId = null,
                    rejectReason = null,
                )
            }
        }
    }
}
