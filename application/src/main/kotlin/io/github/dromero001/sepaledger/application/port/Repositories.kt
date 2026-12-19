package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.application.PaymentMessage
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Instant
import java.util.Currency

// Every repository method must be called inside TransactionRunner.inTransaction.

interface AccountRepository {
    fun add(account: OwnAccount)

    fun findById(id: AccountId): OwnAccount?

    fun findByIban(iban: Iban): OwnAccount?

    fun findAll(): List<OwnAccount>
}

interface CounterpartyRepository {
    fun add(counterparty: Counterparty)

    fun findById(id: CounterpartyId): Counterparty?

    fun findByIban(iban: Iban): Counterparty?

    fun findAll(): List<Counterparty>
}

interface TransferRepository {
    /** Stores a new transfer. Its idempotency key must be unique: storing a second transfer with it fails. */
    fun add(transfer: Transfer)

    /** Stores the new status of an existing transfer. */
    fun update(transfer: Transfer)

    fun findById(id: TransferId): Transfer?

    fun findByIdempotencyKey(key: IdempotencyKey): Transfer?

    fun findAll(): List<Transfer>
}

/** The append-only journal: entries can be added and read, never changed or removed. */
interface LedgerRepository {
    fun append(entry: JournalEntry)

    fun entriesFor(transferId: TransferId): List<JournalEntry>

    fun entriesFor(account: LedgerAccount): List<JournalEntry>

    fun allEntries(): List<JournalEntry>

    /** The sum of the account's postings in the currency; derived on every call, never stored. */
    fun balanceOf(
        account: LedgerAccount,
        currency: Currency,
    ): Money
}

/** The exported payment messages, kept for delivery and for the record; only their delivery is ever updated. */
interface PaymentMessageRepository {
    fun add(message: PaymentMessage)

    fun findById(messageId: MessageId): PaymentMessage?

    /** Every message, in the order they were exported. */
    fun findAll(): List<PaymentMessage>

    fun recordDelivery(
        messageId: MessageId,
        destination: String,
        deliveredAt: Instant,
    )
}
