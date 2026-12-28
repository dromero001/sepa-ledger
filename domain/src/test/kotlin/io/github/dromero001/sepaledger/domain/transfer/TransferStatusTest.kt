package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.DISCARDED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.DRAFT
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.REJECTED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.RETURNED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SENT
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SETTLED
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus.SUBMITTED
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TransferStatusTest {
    private val allowed =
        setOf(
            DRAFT to SUBMITTED,
            SUBMITTED to SENT,
            SUBMITTED to REJECTED,
            SENT to SETTLED,
            SENT to REJECTED,
            DRAFT to DISCARDED,
            SETTLED to RETURNED,
        )

    @Test
    fun `allows only the steps of its life cycle, with a rejection, a discard and a return as the other endings`() {
        for (from in TransferStatus.entries) {
            for (to in TransferStatus.entries) {
                withClue("$from -> $to") { from.canBecome(to) shouldBe ((from to to) in allowed) }
            }
        }
    }

    @Test
    fun `holds reserved funds only while submitted or sent`() {
        TransferStatus.entries.filter { it.holdsReservedFunds } shouldBe listOf(SUBMITTED, SENT)
    }

    @Test
    fun `is final once rejected, discarded or returned, but not once settled`() {
        TransferStatus.entries.filter { it.isFinal } shouldBe listOf(REJECTED, DISCARDED, RETURNED)
        TransferStatus.entries.filter { it.wasSettled } shouldBe listOf(SETTLED, RETURNED)
    }
}
