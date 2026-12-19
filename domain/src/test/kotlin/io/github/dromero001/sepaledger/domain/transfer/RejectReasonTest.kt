package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class RejectReasonTest {
    @Test
    fun `is identified by its ISO 20022 status reason code`() {
        RejectReason.fromCode("AC04").shouldSucceed() shouldBe RejectReason.CLOSED_ACCOUNT_NUMBER
        RejectReason.CLOSED_ACCOUNT_NUMBER.code shouldBe "AC04"
    }

    @Test
    fun `ignores the case and surrounding spaces of the code`() {
        RejectReason.fromCode(" am04 ").shouldSucceed() shouldBe RejectReason.INSUFFICIENT_FUNDS
    }

    @Test
    fun `rejects codes that are not SEPA credit transfer reasons`() {
        RejectReason.fromCode("ZZ99").shouldFail() shouldBe UnknownRejectReason("ZZ99")
    }

    @Test
    fun `has a unique code for every reason`() {
        RejectReason.entries
            .map { it.code }
            .toSet()
            .size shouldBe RejectReason.entries.size
    }
}
