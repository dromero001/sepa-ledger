package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.PaymentBatch
import io.github.dromero001.sepaledger.application.port.PaymentFileRenderer

/** Renders payment batches as pain.001.001.09 documents and checks each one against the official schema. */
class Pain001Renderer(
    private val schema: Pain001Schema,
    private val render: (PaymentBatch) -> ByteArray = Pain001Document::render,
) : PaymentFileRenderer {
    override fun render(batch: PaymentBatch): ByteArray {
        val document = render.invoke(batch)
        val problems = schema.validate(document)
        if (problems.isNotEmpty()) {
            throw InvalidPaymentFileException(
                "Message ${batch.messageId} is not valid against pain.001.001.09: ${problems.joinToString("; ")}",
            )
        }
        return document
    }
}

/** A generated payment file broke the schema: a bug, since the domain only lets valid values through. */
class InvalidPaymentFileException(
    message: String,
) : IllegalStateException(message)
