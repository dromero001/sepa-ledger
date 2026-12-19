package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.TransactionRunner
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

/**
 * One JDBC connection and transaction per unit of work, bound to the calling thread so that every repository used
 * inside the block takes part in the same transaction. Commits when the block returns, rolls back when it throws.
 */
class JdbcTransactionRunner(
    private val dataSource: DataSource,
) : TransactionRunner {
    private val current = ThreadLocal<Connection>()

    override fun <T> inTransaction(block: () -> T): T {
        check(current.get() == null) { "Transactions cannot be nested: a use case runs in exactly one" }
        return dataSource.connection.use { connection ->
            connection.autoCommit = false
            current.set(connection)
            try {
                block().also { connection.commit() }
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Throwable,
            ) {
                rollBack(connection, failure)
                throw failure
            } finally {
                current.remove()
            }
        }
    }

    /** Rolls back, keeping [cause] as the error to report if the rollback fails too. */
    private fun rollBack(
        connection: Connection,
        cause: Throwable,
    ) {
        try {
            connection.rollback()
        } catch (rollbackFailure: SQLException) {
            cause.addSuppressed(rollbackFailure)
        }
    }

    /** The connection of the transaction in progress on this thread. */
    internal fun connection(): Connection =
        current.get() ?: error("Repositories can only be used inside TransactionRunner.inTransaction")
}
