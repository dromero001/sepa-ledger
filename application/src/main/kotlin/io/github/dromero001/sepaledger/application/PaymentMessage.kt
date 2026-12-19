package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import java.time.Instant

/**
 * A payment message as it was exported: the rendered document is stored in the same transaction that marks its
 * transfers SENT, and delivered as a file afterwards. Delivering it again always gives the same file, with the same
 * message id, so a bank that receives it twice recognises the duplicate instead of paying twice.
 */
data class PaymentMessage(
    val messageId: MessageId,
    val debtorAccountId: AccountId,
    val createdAt: Instant,
    val numberOfTransactions: Int,
    val controlSum: Money,
    val document: PaymentDocument,
    /** Where the file was last delivered, if it has been. */
    val deliveredTo: String? = null,
    val deliveredAt: Instant? = null,
)

/** The bytes of a rendered payment file, compared by content. */
class PaymentDocument(
    bytes: ByteArray,
) {
    private val content = bytes.copyOf()

    val bytes: ByteArray get() = content.copyOf()

    val size: Int get() = content.size

    override fun equals(other: Any?): Boolean = other is PaymentDocument && content.contentEquals(other.content)

    override fun hashCode(): Int = content.contentHashCode()

    override fun toString(): String = "PaymentDocument(${content.size} bytes)"
}
