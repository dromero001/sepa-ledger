package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.PaymentDocument
import io.github.dromero001.sepaledger.application.PaymentMessage
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

class SqlitePaymentMessageRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : PaymentMessageRepository {
    override fun add(message: PaymentMessage) {
        transactions.connection().update(
            """
            INSERT INTO payment_message (message_id, debtor_account_id, created_at, number_of_transactions,
                                         control_sum_minor, currency, document, delivered_to, delivered_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            message.messageId.value,
            message.debtorAccountId.toString(),
            message.createdAt.toString(),
            message.numberOfTransactions,
            message.controlSum.toMinorUnits(),
            message.controlSum.currency.currencyCode,
            message.document.bytes,
            message.deliveredTo,
            message.deliveredAt?.toString(),
        )
    }

    override fun findById(messageId: MessageId): PaymentMessage? =
        transactions.connection().queryOne(
            """
            SELECT message_id, debtor_account_id, created_at, number_of_transactions, control_sum_minor, currency,
                   document, delivered_to, delivered_at
            FROM payment_message WHERE message_id = ?
            """,
            messageId.value,
            mapper = ::toMessage,
        )

    override fun findAll(): List<PaymentMessage> =
        transactions.connection().query(
            """
            SELECT message_id, debtor_account_id, created_at, number_of_transactions, control_sum_minor, currency,
                   document, delivered_to, delivered_at
            FROM payment_message ORDER BY rowid
            """,
            mapper = ::toMessage,
        )

    override fun findExportTimes(): Map<MessageId, Instant> =
        transactions
            .connection()
            .query("SELECT message_id, created_at FROM payment_message") { row ->
                MessageId.parse(row.getString("message_id")).orCorrupt("message_id") to
                    Instant.parse(row.getString("created_at"))
            }.toMap()

    override fun recordDelivery(
        messageId: MessageId,
        destination: String,
        deliveredAt: Instant,
    ) {
        val updated =
            transactions.connection().update(
                "UPDATE payment_message SET delivered_to = ?, delivered_at = ? WHERE message_id = ?",
                destination,
                deliveredAt.toString(),
                messageId.value,
            )
        check(updated == 1) { "Unknown message $messageId" }
    }

    private fun toMessage(row: ResultSet) =
        PaymentMessage(
            messageId = MessageId.parse(row.getString("message_id")).orCorrupt("message_id"),
            debtorAccountId = AccountId(UUID.fromString(row.getString("debtor_account_id"))),
            createdAt = Instant.parse(row.getString("created_at")),
            numberOfTransactions = row.getInt("number_of_transactions"),
            controlSum = row.money("control_sum_minor", "currency"),
            document = PaymentDocument(row.getBytes("document")),
            deliveredTo = row.getString("delivered_to"),
            deliveredAt = row.getString("delivered_at")?.let(Instant::parse),
        )
}
