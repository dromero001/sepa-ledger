package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

// Parsers for the arguments that are not domain values of their own: ids, statuses and dates.

/** An argument that should be one of the ids the other tools return, and is not. */
data class NotAnId(
    val text: String,
) : DomainError {
    override val message = "'$text' is not an id"
}

private val canonicalUuid = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** Only the canonical form, so that an id is never read from something that merely resembles one. */
private fun uuid(text: String): Outcome<NotAnId, UUID> =
    if (canonicalUuid.matches(text)) success(UUID.fromString(text)) else failure(NotAnId(text))

internal fun accountId(text: String): Outcome<NotAnId, AccountId> = uuid(text).map(::AccountId)

internal fun counterpartyId(text: String): Outcome<NotAnId, CounterpartyId> = uuid(text).map(::CounterpartyId)

internal fun transferId(text: String): Outcome<NotAnId, TransferId> = uuid(text).map(::TransferId)

/** A status argument that names no status. */
data class UnknownStatus(
    val text: String,
) : DomainError {
    override val message = "'$text' is not one of ${TransferStatus.entries.joinToString()}"
}

internal fun transferStatus(text: String): Outcome<UnknownStatus, TransferStatus> =
    TransferStatus.entries.firstOrNull { it.name == text }?.let(::success) ?: failure(UnknownStatus(text))

/** A date argument that is not an ISO date. */
data class NotADate(
    val text: String,
) : DomainError {
    override val message = "'$text' is not a date written as YYYY-MM-DD"
}

internal fun isoDate(text: String): Outcome<NotADate, LocalDate> =
    try {
        success(LocalDate.parse(text))
    } catch (_: DateTimeParseException) {
        failure(NotADate(text))
    }
