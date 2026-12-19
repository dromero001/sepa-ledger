package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.junit.jupiter.api.Test

class RejectionGuideTest {
    @Test
    fun `explains a closed account in plain words and suggests what to do next`() {
        val explanation = RejectionGuide.explain(RejectReason.CLOSED_ACCOUNT_NUMBER)

        explanation.meaning shouldBe "The counterparty's bank says the account with this IBAN has been closed."
        explanation.nextStep shouldBe
            "Ask the counterparty for their new account details, update the counterparty and create a new transfer."
    }

    @Test
    fun `has an explanation and a next step for every reject reason, so it works without any assistant`() {
        RejectReason.entries.forEach { reason ->
            val explanation = RejectionGuide.explain(reason)
            explanation.meaning.shouldNotBeBlank()
            explanation.nextStep.shouldNotBeBlank()
        }
    }
}
