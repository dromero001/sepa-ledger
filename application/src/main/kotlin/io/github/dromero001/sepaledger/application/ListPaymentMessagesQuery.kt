package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner

/** Lists the exported payment messages, the newest first, so that the undelivered ones can be delivered. */
class ListPaymentMessagesQuery(
    private val transactions: TransactionRunner,
    private val paymentMessages: PaymentMessageRepository,
) {
    fun execute(): List<PaymentMessage> = transactions.inTransaction { paymentMessages.findAll().asReversed() }
}
