package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.PaymentFileWriter
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import java.nio.file.Path
import java.time.Clock

data class DeliverPaymentFile(
    val messageId: MessageId,
    val destination: Path,
)

data class DeliveredFile(
    val messageId: MessageId,
    val destination: Path,
)

sealed interface DeliverPaymentFileError : DomainError {
    data class MessageNotFound(
        val messageId: MessageId,
    ) : DeliverPaymentFileError {
        override val message = "There is no exported message $messageId"
    }

    data class DestinationTaken(
        val destination: Path,
    ) : DeliverPaymentFileError {
        override val message = "$destination already exists and holds another file; choose another name"
    }
}

/**
 * Writes an exported payment message as a file for the bank. It can be repeated, after a failure or to make another
 * copy: the file is always the stored document, with the same message id, and an existing different file is never
 * overwritten.
 */
class DeliverPaymentFileUseCase(
    private val paymentMessages: PaymentMessageRepository,
    private val files: PaymentFileWriter,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: DeliverPaymentFile): Outcome<DeliverPaymentFileError, DeliveredFile> =
        commands.execute(command, describe = { "Delivered message ${it.messageId} to ${it.destination}" }) {
            deliver(command.messageId, command.destination)
        }

    private fun deliver(
        messageId: MessageId,
        destination: Path,
    ): Outcome<DeliverPaymentFileError, DeliveredFile> {
        val message =
            paymentMessages.findById(messageId) ?: return failure(DeliverPaymentFileError.MessageNotFound(messageId))
        return when (files.write(message.document, destination)) {
            PaymentFileWriter.Result.DESTINATION_TAKEN -> {
                failure(DeliverPaymentFileError.DestinationTaken(destination))
            }

            PaymentFileWriter.Result.WRITTEN, PaymentFileWriter.Result.ALREADY_WRITTEN -> {
                paymentMessages.recordDelivery(messageId, destination.toString(), clock.instant())
                success(DeliveredFile(messageId, destination))
            }
        }
    }
}
