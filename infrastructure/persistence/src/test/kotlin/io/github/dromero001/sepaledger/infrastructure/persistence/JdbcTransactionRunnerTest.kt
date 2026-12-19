package io.github.dromero001.sepaledger.infrastructure.persistence

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

class JdbcTransactionRunnerTest {
    /** A connection whose rollback fails, as it would if the database file disappeared mid-transaction. */
    private val connection =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Connection::class.java)) { _, method, _ ->
            if (method.name == "rollback") throw SQLException("Rollback failed")
            null
        } as Connection

    private val dataSource =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DataSource::class.java)) { _, method, _ ->
            if (method.name == "getConnection") connection else null
        } as DataSource

    @Test
    fun `keeps the exception that ended the transaction when the rollback fails too`() {
        val thrown =
            shouldThrow<IllegalStateException> {
                JdbcTransactionRunner(dataSource).inTransaction { error("Something went wrong") }
            }

        thrown.message shouldBe "Something went wrong"
        thrown.suppressed.map { it.message } shouldBe listOf("Rollback failed")
    }
}
