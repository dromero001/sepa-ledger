package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.OPENING_BALANCE_EQUITY
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.Currency
import java.util.UUID

class JournalEntryTest {
    private val id = JournalEntryId(UUID.fromString("00000000-0000-0000-0000-000000000001"))
    private val at = Instant.parse("2026-12-19T10:00:00Z")
    private val checking = LedgerAccount.Own(AccountId(UUID.fromString("00000000-0000-0000-0000-00000000000a")))

    @Test
    fun `is created from postings that sum to zero`() {
        val postings = listOf(Posting(checking, eur("100.00")), Posting(OPENING_BALANCE_EQUITY, eur("-100.00")))

        val entry = JournalEntry.create(id, at, "Opening balance", postings).shouldSucceed()

        entry.postings shouldBe postings
        entry.bookedAt shouldBe at
    }

    @Test
    fun `cannot be created when its postings do not balance`() {
        val postings = listOf(Posting(checking, eur("100.00")), Posting(OPENING_BALANCE_EQUITY, eur("-99.99")))

        JournalEntry.create(id, at, "Typo", postings).shouldFail() shouldBe JournalEntryError.Unbalanced(eur("0.01"))
    }

    @Test
    fun `needs at least two postings`() {
        JournalEntry.create(id, at, "Alone", listOf(Posting(checking, eur("0.00")))).shouldFail() shouldBe
            JournalEntryError.TooFewPostings(1)
    }

    @Test
    fun `rejects postings of zero, which move nothing`() {
        val postings = listOf(Posting(checking, eur("0.00")), Posting(SEPA_CLEARING, eur("0.00")))

        JournalEntry.create(id, at, "Nothing", postings).shouldFail() shouldBe JournalEntryError.ZeroPosting(checking)
    }

    @Test
    fun `rejects postings in different currencies`() {
        val dollars = Money.parse("-100.00", Currency.getInstance("USD")).shouldSucceed()
        val postings = listOf(Posting(checking, eur("100.00")), Posting(SEPA_CLEARING, dollars))

        JournalEntry.create(id, at, "Mixed", postings).shouldFail() shouldBe JournalEntryError.MixedCurrencies
    }

    @Test
    fun `moves an amount from one account to another`() {
        val entry = JournalEntry.move(id, at, "Reserve funds", from = checking, to = SEPA_CLEARING, eur("25.00"))

        entry.shouldSucceed().postings shouldBe
            listOf(Posting(checking, eur("-25.00")), Posting(SEPA_CLEARING, eur("25.00")))
    }

    @Test
    fun `moves only positive amounts`() {
        JournalEntry.move(id, at, "Backwards", from = checking, to = SEPA_CLEARING, eur("-25.00")).shouldFail() shouldBe
            JournalEntryError.AmountNotPositive(eur("-25.00"))
    }

    @Test
    fun `is corrected by a reversal that undoes every posting and points back to it`() {
        val entry = JournalEntry.move(id, at, "Reserve funds", from = checking, to = SEPA_CLEARING, eur("25.00"))
        val reversalId = JournalEntryId(UUID.fromString("00000000-0000-0000-0000-000000000002"))
        val later = at.plusSeconds(60)

        val reversal = entry.shouldSucceed().reversal(reversalId, later, "Transfer rejected")

        reversal.postings shouldBe listOf(Posting(checking, eur("25.00")), Posting(SEPA_CLEARING, eur("-25.00")))
        reversal.reverses shouldBe id
        reversal.bookedAt shouldBe later
    }

    @Test
    fun `records the transfer it belongs to, and so does its reversal`() {
        val transferId = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000f1"))
        val reversalId = JournalEntryId(UUID.fromString("00000000-0000-0000-0000-000000000002"))

        val entry =
            JournalEntry
                .move(id, at, "Reserve funds", checking, SEPA_CLEARING, eur("25.00"), transferId = transferId)
                .shouldSucceed()

        entry.transferId shouldBe transferId
        entry.reversal(reversalId, at, "Transfer rejected").transferId shouldBe transferId
    }
}
