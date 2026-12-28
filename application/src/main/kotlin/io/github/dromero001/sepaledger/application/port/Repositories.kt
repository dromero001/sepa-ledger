package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.application.BankStatementSummary
import io.github.dromero001.sepaledger.application.PaymentMessage
import io.github.dromero001.sepaledger.application.StoredBankStatement
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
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

    /** When each message was exported, without reading the documents. */
    fun findExportTimes(): Map<MessageId, Instant>

    fun recordDelivery(
        messageId: MessageId,
        destination: String,
        deliveredAt: Instant,
    )
}

/** The imported bank statements, kept as the bank sent them; never changed or removed. */
interface BankStatementRepository {
    /** Stores a new statement. Its account and statement id must be unique: storing a second one fails. */
    fun add(statement: StoredBankStatement)

    fun find(
        accountId: AccountId,
        statementId: BankStatementId,
    ): StoredBankStatement?

    /** Every statement, in the order they were imported, without the documents, which a list does not need. */
    fun findAll(): List<BankStatementSummary>
}

/**
 * Which bank entry each settlement came from, when a person settled a transfer from an imported bank statement
 * (ADR 13). Append-only: one entry settles at most one transfer, and a transfer is settled from at most one entry.
 */
interface SettlementRepository {
    fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        /** The bank's own reference for the entry, which other statements repeat. */
        bankReference: String? = null,
    )

    /** Every transfer settled from a bank entry, with that entry. */
    fun findAll(): Map<TransferId, BankEntryReference>

    /** The bank's own reference for the entry of each settlement that has one. */
    fun findBankReferences(): Map<TransferId, String>

    /** The transfer settled from [entry] of a statement of [accountId], if any. */
    fun transferSettledFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId?
}

/** Which bank entry each return was recorded from (ADR 13), with the same rules as [SettlementRepository]. */
interface ReturnRepository {
    fun add(
        transferId: TransferId,
        accountId: AccountId,
        entry: BankEntryReference,
        /** The bank's own reference for the entry, which other statements repeat. */
        bankReference: String? = null,
    )

    /** Every transfer whose return was recorded from a bank entry, with that entry. */
    fun findAll(): Map<TransferId, BankEntryReference>

    /** The bank's own reference for the entry of each return that has one. */
    fun findBankReferences(): Map<TransferId, String>

    /** The transfer returned by [entry] of a statement of [accountId], if any. */
    fun transferReturnedFrom(
        accountId: AccountId,
        entry: BankEntryReference,
    ): TransferId?
}
