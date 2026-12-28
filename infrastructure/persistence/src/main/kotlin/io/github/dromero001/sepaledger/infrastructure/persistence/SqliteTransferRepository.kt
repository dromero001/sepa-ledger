package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class SqliteTransferRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : TransferRepository {
    override fun add(transfer: Transfer) {
        val details = transfer.details
        transactions.connection().update(
            """
            INSERT INTO transfer (id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, currency,
                                  end_to_end_id, remittance_information, requested_execution_date, created_at,
                                  status, message_id, reject_reason, return_reason)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            transfer.id.toString(),
            transfer.idempotencyKey.value,
            details.debtorAccountId.toString(),
            details.creditorId.toString(),
            details.amount.toMinorUnits(),
            details.amount.currency.currencyCode,
            details.endToEndId.value,
            details.remittanceInformation?.value,
            details.requestedExecutionDate.toString(),
            transfer.createdAt.toString(),
            transfer.status.name,
            transfer.messageId?.value,
            transfer.rejectReason?.code,
            transfer.returnReason?.code,
        )
    }

    /** Only the life-cycle fields change; what the payer asked for is never rewritten. */
    override fun update(transfer: Transfer) {
        val updated =
            transactions.connection().update(
                "UPDATE transfer SET status = ?, message_id = ?, reject_reason = ?, return_reason = ? WHERE id = ?",
                transfer.status.name,
                transfer.messageId?.value,
                transfer.rejectReason?.code,
                transfer.returnReason?.code,
                transfer.id.toString(),
            )
        check(updated == 1) { "Unknown transfer ${transfer.id}" }
    }

    override fun findById(id: TransferId): Transfer? =
        transactions.connection().queryOne("$SELECT WHERE id = ?", id.toString(), mapper = ::toTransfer)

    override fun findByIdempotencyKey(key: IdempotencyKey): Transfer? =
        transactions.connection().queryOne("$SELECT WHERE idempotency_key = ?", key.value, mapper = ::toTransfer)

    override fun findAll(): List<Transfer> =
        transactions.connection().query("$SELECT ORDER BY rowid", mapper = ::toTransfer)

    private fun toTransfer(row: ResultSet): Transfer =
        Transfer.restore(
            id = TransferId(UUID.fromString(row.getString("id"))),
            idempotencyKey = IdempotencyKey.parse(row.getString("idempotency_key")).orCorrupt("idempotency_key"),
            details =
                TransferDetails(
                    debtorAccountId = AccountId(UUID.fromString(row.getString("debtor_account_id"))),
                    creditorId = CounterpartyId(UUID.fromString(row.getString("counterparty_id"))),
                    amount = row.money("amount_minor", "currency"),
                    endToEndId = EndToEndId.parse(row.getString("end_to_end_id")).orCorrupt("end_to_end_id"),
                    remittanceInformation =
                        row.getString("remittance_information")?.let {
                            RemittanceInformation.parse(it).orCorrupt("remittance_information")
                        },
                    requestedExecutionDate = LocalDate.parse(row.getString("requested_execution_date")),
                ),
            createdAt = Instant.parse(row.getString("created_at")),
            status = TransferStatus.valueOf(row.getString("status")),
            messageId = row.getString("message_id")?.let { MessageId.parse(it).orCorrupt("message_id") },
            rejectReason = row.getString("reject_reason")?.let { RejectReason.fromCode(it).orCorrupt("reject_reason") },
            returnReason = row.getString("return_reason")?.let { RejectReason.fromCode(it).orCorrupt("return_reason") },
        )

    private companion object {
        const val SELECT =
            "SELECT id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, currency, end_to_end_id, " +
                "remittance_information, requested_execution_date, created_at, status, message_id, reject_reason, " +
                "return_reason " +
                "FROM transfer"
    }
}
