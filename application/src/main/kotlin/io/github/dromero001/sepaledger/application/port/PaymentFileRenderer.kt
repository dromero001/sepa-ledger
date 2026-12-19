package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.application.PaymentBatch

/** Renders a payment batch in the bank's file format. It throws if the result would not be a valid document. */
fun interface PaymentFileRenderer {
    fun render(batch: PaymentBatch): ByteArray
}
