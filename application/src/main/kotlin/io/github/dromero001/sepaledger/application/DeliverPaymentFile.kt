package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.PaymentFileWriter
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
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

    data class TransferRejected(
        val messageId: MessageId,
        val transferId: TransferId,
    ) : DeliverPaymentFileError {
        override val message =
            "Transfer $transferId of message $messageId was rejected, and a bank that received the file would still " +
                "pay it. Reject the message's other transfers too, and create again the ones that must be paid"
    }
}

/**
 * Writes an exported payment message as a file for the bank. It can be repeated, after a failure or to make another
 * copy: the file is always the stored document, with the same message id, and an existing different file is never
 * overwritten. A message with a rejected transfer is no longer delivered: its funds are back in the account, perhaps
 * already sent in another message, and the bank would pay both.
 */
class DeliverPaymentFileUseCase(
    private val paymentMessages: PaymentMessageRepository,
    private val transfers: TransferRepository,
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
        transfers.findAll().firstOrNull { it.messageId == messageId && it.status == TransferStatus.REJECTED }?.let {
            return failure(DeliverPaymentFileError.TransferRejected(messageId, it.id))
        }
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
