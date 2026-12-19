package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.application.PaymentBatch
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class Pain001RendererTest {
    private val schema = Pain001Schema.load()

    /** A real batch, produced by the export use case from submitted transfers. */
    private fun batch(): PaymentBatch {
        val app = TestApplication()
        val debtor = app.givenAccount(openingBalance = eur("5000.00"))
        val transfers =
            listOf("100.00", "250.50").map { app.givenSubmittedTransfer(debtor, app.givenCounterparty(), eur(it)) }
        app.exportBatch.execute(ExportPain001Batch(transfers.map { it.id })).shouldSucceed()
        return app.paymentFileRenderer.rendered.single()
    }

    @Test
    fun `renders a document that is valid against the schema and whose totals match its transactions`() {
        val document = Pain001Renderer(schema).render(batch())

        schema.validate(document).shouldBeEmpty()
        val xml = Pain001Xml(document)
        xml.text("/p:Document/p:CstmrCdtTrfInitn/p:GrpHdr/p:NbOfTxs") shouldBe "2"
        xml.text("/p:Document/p:CstmrCdtTrfInitn/p:GrpHdr/p:CtrlSum") shouldBe "350.50"
        xml.texts("//p:InstdAmt").sumOf { it.toBigDecimal() } shouldBe "350.50".toBigDecimal()
    }

    @Test
    fun `refuses a document that the schema rejects`() {
        val broken = Pain001Renderer(schema) { "<Document xmlns=\"${Pain001Schema.NAMESPACE}\"/>".toByteArray() }

        shouldThrow<InvalidPaymentFileException> { broken.render(batch()) }.message shouldContain
            "is not valid against pain.001.001.09"
    }
}
