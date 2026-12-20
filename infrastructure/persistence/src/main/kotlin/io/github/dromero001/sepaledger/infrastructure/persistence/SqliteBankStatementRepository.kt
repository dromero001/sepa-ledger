package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.BankStatementDocument
import io.github.dromero001.sepaledger.application.BankStatementSummary
import io.github.dromero001.sepaledger.application.StoredBankStatement
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

class SqliteBankStatementRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : BankStatementRepository {
    override fun add(statement: StoredBankStatement) {
        transactions.connection().update(
            """
            INSERT INTO bank_statement (account_id, statement_id, message_id, created_at, imported_at, file_name,
                                        number_of_entries, document)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """,
            statement.accountId.toString(),
            statement.statementId.value,
            statement.messageId,
            statement.createdAt.toString(),
            statement.importedAt.toString(),
            statement.fileName,
            statement.numberOfEntries,
            statement.document.bytes,
        )
    }

    override fun find(
        accountId: AccountId,
        statementId: BankStatementId,
    ): StoredBankStatement? =
        transactions.connection().queryOne(
            "$SELECT WHERE account_id = ? AND statement_id = ?",
            accountId.toString(),
            statementId.value,
            mapper = ::toStatement,
        )

    override fun findAll(): List<BankStatementSummary> =
        transactions.connection().query(
            "SELECT account_id, statement_id, message_id, created_at, imported_at, file_name, number_of_entries " +
                "FROM bank_statement ORDER BY sequence",
            mapper = ::toSummary,
        )

    private fun toSummary(row: ResultSet) =
        BankStatementSummary(
            accountId = AccountId(UUID.fromString(row.getString("account_id"))),
            statementId = BankStatementId.parse(row.getString("statement_id")).orCorrupt("statement_id"),
            messageId = row.getString("message_id"),
            createdAt = Instant.parse(row.getString("created_at")),
            importedAt = Instant.parse(row.getString("imported_at")),
            fileName = row.getString("file_name"),
            numberOfEntries = row.getInt("number_of_entries"),
        )

    private fun toStatement(row: ResultSet): StoredBankStatement {
        val summary = toSummary(row)
        return StoredBankStatement(
            accountId = summary.accountId,
            statementId = summary.statementId,
            messageId = summary.messageId,
            createdAt = summary.createdAt,
            importedAt = summary.importedAt,
            fileName = summary.fileName,
            numberOfEntries = summary.numberOfEntries,
            document = BankStatementDocument(row.getBytes("document")),
        )
    }

    private companion object {
        const val SELECT =
            "SELECT account_id, statement_id, message_id, created_at, imported_at, file_name, number_of_entries, " +
                "document FROM bank_statement"
    }
}
