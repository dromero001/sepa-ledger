package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.Posting
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.sql.ResultSet
import java.time.Instant
import java.util.Currency
import java.util.UUID

/** The journal in two append-only tables, journal_entry and posting, guarded by triggers against updates. */
class SqliteLedgerRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : LedgerRepository {
    override fun append(entry: JournalEntry) {
        val connection = transactions.connection()
        entry.postings.forEachIndexed { line, posting ->
            connection.update(
                "INSERT INTO posting (entry_id, line, ledger_account, amount_minor, currency) VALUES (?, ?, ?, ?, ?)",
                entry.id.toString(),
                line,
                posting.account.code,
                posting.amount.toMinorUnits(),
                posting.amount.currency.currencyCode,
            )
        }
        // The header goes last: its trigger checks that the postings above balance.
        connection.update(
            "INSERT INTO journal_entry (id, booked_at, description, transfer_id, reverses) VALUES (?, ?, ?, ?, ?)",
            entry.id.toString(),
            entry.bookedAt.toString(),
            entry.description,
            entry.transferId?.toString(),
            entry.reverses?.toString(),
        )
    }

    override fun entriesFor(transferId: TransferId): List<JournalEntry> =
        entries("WHERE e.transfer_id = ?", transferId.toString())

    override fun entriesFor(account: LedgerAccount): List<JournalEntry> =
        entries("WHERE e.id IN (SELECT entry_id FROM posting WHERE ledger_account = ?)", account.code)

    override fun allEntries(): List<JournalEntry> = entries("")

    override fun balanceOf(
        account: LedgerAccount,
        currency: Currency,
    ): Money {
        val minorUnits =
            transactions.connection().queryOne(
                "SELECT COALESCE(SUM(amount_minor), 0) FROM posting WHERE ledger_account = ? AND currency = ?",
                account.code,
                currency.currencyCode,
            ) { it.getLong(1) }
        return Money.ofMinorUnits(checkNotNull(minorUnits), currency)
    }

    private fun entries(
        filter: String,
        vararg parameters: Any?,
    ): List<JournalEntry> {
        val rows =
            transactions.connection().query(
                """
                SELECT e.id, e.booked_at, e.description, e.transfer_id, e.reverses,
                       p.ledger_account, p.amount_minor, p.currency
                FROM journal_entry e JOIN posting p ON p.entry_id = e.id
                $filter
                ORDER BY e.rowid, p.line
                """,
                *parameters,
                mapper = ::toRow,
            )
        return rows.groupBy { it.id }.values.map { postingsOfOneEntry -> toEntry(postingsOfOneEntry) }
    }

    private class Row(
        val id: String,
        val bookedAt: String,
        val description: String,
        val transferId: String?,
        val reverses: String?,
        val posting: Posting,
    )

    private fun toRow(row: ResultSet) =
        Row(
            id = row.getString("id"),
            bookedAt = row.getString("booked_at"),
            description = row.getString("description"),
            transferId = row.getString("transfer_id"),
            reverses = row.getString("reverses"),
            posting =
                Posting(
                    account = ledgerAccount(row.getString("ledger_account")),
                    amount = row.money("amount_minor", "currency"),
                ),
        )

    private fun toEntry(rows: List<Row>): JournalEntry {
        val first = rows.first()
        return JournalEntry
            .create(
                id = JournalEntryId(UUID.fromString(first.id)),
                bookedAt = Instant.parse(first.bookedAt),
                description = first.description,
                postings = rows.map { it.posting },
                transferId = first.transferId?.let { TransferId(UUID.fromString(it)) },
                reverses = first.reverses?.let { JournalEntryId(UUID.fromString(it)) },
            ).orCorrupt("posting")
    }

    private companion object {
        const val OWN_PREFIX = "OWN:"

        val LedgerAccount.code: String
            get() =
                when (this) {
                    is LedgerAccount.Own -> OWN_PREFIX + accountId
                    is LedgerAccount.Internal -> name
                }

        fun ledgerAccount(code: String): LedgerAccount =
            if (code.startsWith(OWN_PREFIX)) {
                LedgerAccount.Own(AccountId(UUID.fromString(code.removePrefix(OWN_PREFIX))))
            } else {
                LedgerAccount.Internal.valueOf(code)
            }
    }
}
