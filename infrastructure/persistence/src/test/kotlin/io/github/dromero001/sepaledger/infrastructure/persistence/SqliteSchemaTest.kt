package io.github.dromero001.sepaledger.infrastructure.persistence

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/**
 * The schema defends the ledger on its own, even against SQL that bypasses the application: these tests write to the
 * database through a raw JDBC connection.
 */
class SqliteSchemaTest {
    private val directory = Files.createTempDirectory("sepa-ledger-test")
    private val file = directory.resolve("ledger.db")

    init {
        SqlitePersistence.open(file)
        sql(
            "INSERT INTO own_account (id, name, iban, bic) " +
                "VALUES ('a1', 'Acme', 'ES9121000418450200051332', 'CAIXESBBXXX')",
            "INSERT INTO counterparty (id, name, iban, bic) VALUES ('c1', 'Northwind', 'DE89370400440532013000', NULL)",
            """
            INSERT INTO transfer (id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, currency,
                                  end_to_end_id, remittance_information, requested_execution_date, created_at, status)
            VALUES ('t1', 'k1', 'a1', 'c1', 10000, 'EUR', 'E2E-1', NULL, '2026-12-21', '2026-12-19T10:00:00Z', 'DRAFT')
            """,
            entry("e1", "OWN:a1" to 10000, "OPENING_BALANCE_EQUITY" to -10000),
            """
            INSERT INTO payment_message (message_id, debtor_account_id, created_at, number_of_transactions,
                                         control_sum_minor, currency, document)
            VALUES ('M1', 'a1', '2026-12-19T10:00:00Z', 1, 10000, 'EUR', X'3C446F63756D656E742F3E')
            """,
            """
            INSERT INTO bank_statement (account_id, statement_id, message_id, created_at, imported_at, file_name,
                                        number_of_entries, document)
            VALUES ('a1', 'S1', 'M-S1', '2026-12-19T18:00:00Z', '2026-12-20T08:00:00Z', 'S1.xml', 2,
                    X'3C446F63756D656E742F3E')
            """,
        )
    }

    @OptIn(ExperimentalPathApi::class)
    @AfterEach
    fun deleteDatabase() {
        directory.deleteRecursively()
    }

    /** Runs the statements in one transaction, rolling it back if one fails. */
    private fun sql(vararg statements: String) {
        DriverManager.getConnection("jdbc:sqlite:$file?foreign_keys=true").use { connection ->
            connection.autoCommit = false
            try {
                connection.createStatement().use { statement -> statements.forEach(statement::executeUpdate) }
                connection.commit()
            } catch (failure: SQLException) {
                connection.rollback()
                throw failure
            }
        }
    }

    /** The postings first and the header last, the order in which the repository books an entry. */
    private fun entry(
        id: String,
        vararg postings: Pair<String, Long>,
    ): String =
        postings
            .mapIndexed { line, (account, minor) ->
                "INSERT INTO posting (entry_id, line, ledger_account, amount_minor, currency) " +
                    "VALUES ('$id', $line, '$account', $minor, 'EUR');"
            }.joinToString("\n") +
            "\nINSERT INTO journal_entry (id, booked_at, description) VALUES ('$id', '2026-12-19T10:00:00Z', 'Test');"

    private fun refused(vararg statements: String): String =
        shouldThrow<SQLException> { sql(*statements) }.message.orEmpty()

    @Test
    fun `refuses a journal entry whose postings do not sum to zero`() {
        val entry = entry("e2", "OWN:a1" to -100, "SEPA_CLEARING" to 99)

        refused(*entry.lines().toTypedArray()) shouldContain "journal entries must balance"
    }

    @Test
    fun `refuses a journal entry with fewer than two postings`() {
        refused(*entry("e2", "OWN:a1" to 0).lines().toTypedArray()) shouldContain "amount_minor"
        refused(
            "INSERT INTO journal_entry (id, booked_at, description) VALUES ('e3', '2026-12-19T10:00:00Z', 'Empty')",
        ) shouldContain "journal entries must balance"
    }

    @Test
    fun `refuses postings added to an entry that is already booked`() {
        refused(
            "INSERT INTO posting (entry_id, line, ledger_account, amount_minor, currency) " +
                "VALUES ('e1', 2, 'SEPA_CLEARING', 1, 'EUR')",
        ) shouldContain "already booked"
    }

    @Test
    fun `refuses postings for an entry that never gets booked`() {
        refused(
            "INSERT INTO posting (entry_id, line, ledger_account, amount_minor, currency) " +
                "VALUES ('ghost', 0, 'SEPA_CLEARING', 1, 'EUR')",
        ) shouldContain "FOREIGN KEY"
    }

    @Test
    fun `accepts only euros`() {
        val inDollars = entry("e2", "OWN:a1" to -100, "SEPA_CLEARING" to 100).replace("'EUR'", "'USD'")

        refused(*inDollars.lines().toTypedArray()) shouldContain "currency"
    }

    @Test
    fun `refuses to change what a transfer asked for`() {
        refused("UPDATE transfer SET amount_minor = 99999 WHERE id = 't1'") shouldContain "cannot change"
        refused("UPDATE transfer SET counterparty_id = 'c1', end_to_end_id = 'OTHER' WHERE id = 't1'") shouldContain
            "cannot change"
    }

    @Test
    fun `refuses status changes that the state machine does not allow`() {
        refused("UPDATE transfer SET status = 'SETTLED', message_id = 'M' WHERE id = 't1'") shouldContain
            "not allowed"
        sql("UPDATE transfer SET status = 'SUBMITTED' WHERE id = 't1'")
    }

    @Test
    fun `refuses to delete a transfer`() {
        refused("DELETE FROM transfer WHERE id = 't1'") shouldContain "cannot be deleted"
    }

    @Test
    fun `keeps an exported payment message as it was, except for its delivery`() {
        refused("UPDATE payment_message SET document = X'00' WHERE message_id = 'M1'") shouldContain "cannot change"
        refused("UPDATE payment_message SET control_sum_minor = 1 WHERE message_id = 'M1'") shouldContain
            "cannot change"
        refused("DELETE FROM payment_message") shouldContain "cannot be deleted"
        sql("UPDATE payment_message SET delivered_to = 'batch.xml', delivered_at = '2026-12-19T11:00:00Z'")
    }

    @Test
    fun `keeps an imported bank statement as it was, for ever`() {
        refused("UPDATE bank_statement SET document = X'00'") shouldContain "bank statements are append-only"
        refused("UPDATE bank_statement SET file_name = 'other.xml'") shouldContain "bank statements are append-only"
        refused("DELETE FROM bank_statement") shouldContain "bank statements are append-only"
    }

    @Test
    fun `keeps the bank entry a transfer was settled from, for ever, and each entry for one transfer only`() {
        sql(
            "INSERT INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number) " +
                "VALUES ('t1', 'a1', 'S1', 1)",
        )

        refused("UPDATE transfer_settlement SET entry_number = 2") shouldContain "settlements are append-only"
        refused("DELETE FROM transfer_settlement") shouldContain "settlements are append-only"
        refused(
            "INSERT INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number) " +
                "VALUES ('t1', 'a1', 'S1', 2)",
        ) shouldContain "already exists"
        sql(
            """
            INSERT INTO transfer (id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, currency,
                                  end_to_end_id, remittance_information, requested_execution_date, created_at, status)
            VALUES ('t2', 'k2', 'a1', 'c1', 10000, 'EUR', 'E2E-2', NULL, '2026-12-21', '2026-12-19T10:00:00Z', 'DRAFT')
            """,
        )
        refused(
            "INSERT INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number) " +
                "VALUES ('t2', 'a1', 'NOT-IMPORTED', 1)",
        ) shouldContain "FOREIGN KEY"
    }

    @Test
    fun `refuses to replace a row, which would delete the old one without its trigger noticing`() {
        sql(
            "INSERT INTO audit_record (occurred_at, user_name, command, details, result, message) " +
                "VALUES ('2026-12-19T10:00:00Z', 'ana', 'OpenAccount', 'd', 'SUCCEEDED', 'm')",
            "INSERT INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number) " +
                "VALUES ('t1', 'a1', 'S1', 1)",
        )
        val transfer =
            "INSERT OR REPLACE INTO transfer (id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, " +
                "currency, end_to_end_id, requested_execution_date, created_at, status) VALUES "
        val transferRest = "'a1', 'c1', 999900, 'EUR', 'E2E-1', '2026-12-21', '2026-12-19T10:00:00Z', 'DRAFT')"
        listOf(
            "INSERT OR REPLACE INTO audit_record (sequence, occurred_at, user_name, command, details, result, " +
                "message) VALUES (1, '2026-12-19T10:00:00Z', 'eve', 'OpenAccount', 'd', 'SUCCEEDED', 'm')",
            "INSERT OR REPLACE INTO journal_entry (id, booked_at, description) " +
                "VALUES ('e1', '2026-12-19T10:00:00Z', 'Changed')",
            "INSERT OR REPLACE INTO journal_entry (rowid, id, booked_at, description) " +
                "VALUES (1, 'e9', '2026-12-19T10:00:00Z', 'Changed')",
            transfer + "('t1', 'k1', " + transferRest,
            transfer + "('t9', 'k1', " + transferRest,
            "INSERT OR REPLACE INTO payment_message (message_id, debtor_account_id, created_at, " +
                "number_of_transactions, control_sum_minor, currency, document) " +
                "VALUES ('M1', 'a1', '2026-12-19T10:00:00Z', 1, 1, 'EUR', X'00')",
            "INSERT OR REPLACE INTO bank_statement (account_id, statement_id, message_id, created_at, imported_at, " +
                "file_name, number_of_entries, document) " +
                "VALUES ('a1', 'S1', 'M', '2026-12-19T18:00:00Z', '2026-12-20T08:00:00Z', 'x.xml', 2, X'00')",
            "INSERT OR REPLACE INTO transfer_settlement (transfer_id, account_id, statement_id, entry_number) " +
                "VALUES ('t1', 'a1', 'S1', 2)",
        ).forEach { statement -> refused(statement) shouldContain "already exists" }
    }

    @Test
    fun `discards only drafts and returns only settled transfers, with a reason exactly when returned`() {
        refused("UPDATE transfer SET status = 'RETURNED', return_reason = 'AC04' WHERE id = 't1'") shouldContain
            "not allowed"
        sql("UPDATE transfer SET status = 'SUBMITTED' WHERE id = 't1'")
        refused("UPDATE transfer SET status = 'DISCARDED' WHERE id = 't1'") shouldContain "not allowed"
        sql("UPDATE transfer SET status = 'SENT', message_id = 'M1' WHERE id = 't1'")
        sql("UPDATE transfer SET status = 'SETTLED' WHERE id = 't1'")
        refused("UPDATE transfer SET status = 'RETURNED' WHERE id = 't1'") shouldContain "CHECK"
        refused("UPDATE transfer SET return_reason = 'AC04' WHERE id = 't1'") shouldContain "not allowed"
        refused("UPDATE transfer SET status = 'RETURNED', return_reason = 'AC04', message_id = NULL WHERE id = 't1'")
            .shouldContain("CHECK")
        sql("UPDATE transfer SET status = 'RETURNED', return_reason = 'AC04' WHERE id = 't1'")
        refused("UPDATE transfer SET status = 'SETTLED', return_reason = NULL WHERE id = 't1'") shouldContain
            "not allowed"
    }

    @Test
    fun `keeps the bank entry a return came from, for ever`() {
        val insert = "INTO transfer_return (transfer_id, account_id, statement_id, entry_number) VALUES "
        sql("INSERT $insert ('t1', 'a1', 'S1', 1)")

        refused("UPDATE transfer_return SET entry_number = 2") shouldContain "returns are append-only"
        refused("DELETE FROM transfer_return") shouldContain "returns are append-only"
        refused("INSERT OR REPLACE $insert ('t1', 'a1', 'S1', 2)") shouldContain "already exists"
    }

    @Test
    fun `a ledger of version 1_3 keeps its data and its rules, and gains the new endings`() {
        val old = directory.resolve("old.db")
        val url = "jdbc:sqlite:$old?foreign_keys=true"
        Flyway
            .configure()
            .dataSource(url, null, null)
            .locations("classpath:db/migration")
            .target("4")
            .load()
            .migrate()
        val transfer =
            "INSERT INTO transfer (id, idempotency_key, debtor_account_id, counterparty_id, amount_minor, currency, " +
                "end_to_end_id, requested_execution_date, created_at, status, message_id, reject_reason) VALUES "
        val same = "'a1', 'c1', 100, 'EUR', 'E2E', '2026-12-21', '2026-12-19T10:00:00Z'"
        DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { statement ->
                listOf(
                    "INSERT INTO own_account (id, name, iban, bic) VALUES ('a1', 'Acme', 'ES91', 'B')",
                    "INSERT INTO counterparty (id, name, iban) VALUES ('c1', 'Northwind', 'DE89')",
                    "$transfer ('d', 'kd', $same, 'DRAFT', NULL, NULL)",
                    "$transfer ('s', 'ks', $same, 'SETTLED', 'M1', NULL)",
                    "$transfer ('r', 'kr', $same, 'REJECTED', NULL, 'AC04')",
                ).forEach(statement::executeUpdate)
            }
        }
        // a second program that already has the old ledger open, as the MCP server can
        DriverManager.getConnection(url).use { other ->
            fun value(query: String) =
                other.createStatement().use {
                    it.executeQuery(query).use { row ->
                        row.next().let { row.getString(1) }
                    }
                }
            value("SELECT count(*) FROM transfer") shouldBe "3"

            SqlitePersistence.open(old)

            value("PRAGMA integrity_check") shouldBe "ok"
            value("SELECT group_concat(id || ':' || status) FROM (SELECT * FROM transfer ORDER BY id)") shouldBe
                "d:DRAFT,r:REJECTED,s:SETTLED"
            other.createStatement().use { it.executeUpdate("UPDATE transfer SET status = 'DISCARDED' WHERE id = 'd'") }
            other.createStatement().use {
                it.executeUpdate("UPDATE transfer SET status = 'RETURNED', return_reason = 'AC04' WHERE id = 's'")
            }
            shouldThrow<SQLException> {
                other.createStatement().use { it.executeUpdate("$transfer ('x', 'kx', $same, 'LOST', NULL, NULL)") }
            }.message.orEmpty() shouldContain "CHECK"
        }
    }
}
