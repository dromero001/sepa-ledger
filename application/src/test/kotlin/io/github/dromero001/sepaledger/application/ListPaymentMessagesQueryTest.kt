package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Path

class ListPaymentMessagesQueryTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `lists the exported messages newest first, with where they were delivered`() {
        app.givenSentTransfer(debtor, creditor, amount = eur("10.00"))
        app.givenSentTransfer(debtor, creditor, amount = eur("20.00"))
        val first = app.listPaymentMessages.execute().last()
        app.deliverPaymentFile.execute(DeliverPaymentFile(first.messageId, Path.of("out/MSG-1.xml"))).shouldSucceed()

        app.listPaymentMessages.execute().map { Triple(it.messageId.value, it.controlSum, it.deliveredTo) } shouldBe
            listOf(
                Triple("MSG-2", eur("20.00"), null),
                Triple("MSG-1", eur("10.00"), Path.of("out/MSG-1.xml").toString()),
            )
    }
}
