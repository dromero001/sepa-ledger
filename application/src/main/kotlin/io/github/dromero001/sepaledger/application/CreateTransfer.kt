package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.mapError
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock
import java.time.LocalDate

data class CreateTransfer(
    val idempotencyKey: IdempotencyKey,
    val debtorAccountId: AccountId,
    val creditorId: CounterpartyId,
    val amount: Money,
    /** The payer's reference; when absent, the transfer carries NOTPROVIDED. */
    val endToEndId: EndToEndId?,
    val remittanceInformation: RemittanceInformation?,
    /** When absent, today; a request repeated later still means the day it was first made. */
    val requestedExecutionDate: LocalDate?,
    /** Whether the user filled in the form from an assistant's suggestion, which the audit log records. */
    val suggestedByAssistant: Boolean = false,
) {
    /** What is asked for, to be executed on [date] if the command names none. */
    fun detailsOn(date: LocalDate): TransferDetails =
        TransferDetails(
            debtorAccountId = debtorAccountId,
            creditorId = creditorId,
            amount = amount,
            endToEndId = endToEndId ?: EndToEndId.NOT_PROVIDED,
            remittanceInformation = remittanceInformation,
            requestedExecutionDate = requestedExecutionDate ?: date,
        )
}

sealed interface CreateTransferError : DomainError {
    data class DebtorAccountNotFound(
        val id: AccountId,
    ) : CreateTransferError {
        override val message = "There is no own account $id"
    }

    data class CounterpartyNotFound(
        val id: CounterpartyId,
    ) : CreateTransferError {
        override val message = "There is no counterparty $id"
    }

    data object DebtorAddressRequired : CreateTransferError {
        override val message =
            "A transfer involving a bank outside the EEA needs the account holder's postal address (EU 2023/1113)"
    }

    data object CreditorAddressRequired : CreateTransferError {
        override val message =
            "A transfer involving a bank outside the EEA needs the counterparty's postal address (EU 2023/1113)"
    }

    data class IdempotencyKeyReused(
        val key: IdempotencyKey,
    ) : CreateTransferError {
        override val message = "The idempotency key $key was already used for a different transfer"
    }

    data class InvalidTransfer(
        val cause: TransferError,
    ) : CreateTransferError {
        override val message = cause.message
    }
}

/**
 * Creates a draft transfer, idempotently: a request repeated with the same idempotency key returns the transfer the
 * first one created, and a different request with a used key is refused. The repository's unique constraint on the
 * key backs this up should two requests race.
 */
class CreateTransferUseCase(
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    private data class Created(
        val transfer: Transfer,
        val replayed: Boolean,
    )

    fun execute(command: CreateTransfer): Outcome<CreateTransferError, Transfer> =
        commands
            .execute(command, describe = { summary(it, command.suggestedByAssistant) }) {
                val existing = transfers.findByIdempotencyKey(command.idempotencyKey)
                when {
                    existing == null -> {
                        create(command)
                    }

                    existing.details == command.detailsOn(existing.details.requestedExecutionDate) -> {
                        success(Created(existing, replayed = true))
                    }

                    else -> {
                        failure(CreateTransferError.IdempotencyKeyReused(command.idempotencyKey))
                    }
                }
            }.map { it.transfer }

    private fun create(command: CreateTransfer): Outcome<CreateTransferError, Created> {
        val debtorId = command.debtorAccountId
        val creditorId = command.creditorId
        val debtor = accounts.findById(debtorId) ?: return failure(CreateTransferError.DebtorAccountNotFound(debtorId))
        val creditor =
            counterparties.findById(creditorId) ?: return failure(CreateTransferError.CounterpartyNotFound(creditorId))
        // EPC rulebooks and EU Regulation 2023/1113: the parties' addresses travel with transfers that leave the EEA.
        val addressesRequired = !debtor.iban.isInEea || !creditor.iban.isInEea
        return when {
            addressesRequired && debtor.address == null -> failure(CreateTransferError.DebtorAddressRequired)
            addressesRequired && creditor.address == null -> failure(CreateTransferError.CreditorAddressRequired)
            else -> draft(command).map { Created(it, replayed = false) }
        }
    }

    private fun draft(command: CreateTransfer): Outcome<CreateTransferError, Transfer> =
        Transfer
            .draft(
                id = TransferId(ids.newId()),
                idempotencyKey = command.idempotencyKey,
                details = command.detailsOn(LocalDate.now(clock)),
                createdAt = clock.instant(),
                today = LocalDate.now(clock),
            ).mapError(CreateTransferError::InvalidTransfer)
            .map { transfer -> transfer.also(transfers::add) }

    private fun summary(
        created: Created,
        suggestedByAssistant: Boolean,
    ): String =
        when {
            created.replayed -> "Transfer ${created.transfer.id} already created with this key"
            suggestedByAssistant -> "${createdSummary(created)}, filled in from the assistant's suggestion"
            else -> createdSummary(created)
        }

    private fun createdSummary(created: Created) =
        "Created transfer ${created.transfer.id} of ${created.transfer.details.amount}"
}
