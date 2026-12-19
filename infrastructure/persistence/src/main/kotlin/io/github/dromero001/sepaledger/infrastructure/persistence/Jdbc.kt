package io.github.dromero001.sepaledger.infrastructure.persistence

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet

// A few helpers over plain JDBC, so that the repositories read as SQL plus mapping.

internal fun Connection.update(
    sql: String,
    vararg parameters: Any?,
): Int = prepareStatement(sql).use { statement -> statement.bind(parameters).executeUpdate() }

internal fun <T> Connection.query(
    sql: String,
    vararg parameters: Any?,
    mapper: (ResultSet) -> T,
): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(parameters).executeQuery().use { rows ->
            buildList { while (rows.next()) add(mapper(rows)) }
        }
    }

internal fun <T> Connection.queryOne(
    sql: String,
    vararg parameters: Any?,
    mapper: (ResultSet) -> T,
): T? = query(sql, *parameters, mapper = mapper).singleOrNull()

private fun PreparedStatement.bind(parameters: Array<out Any?>): PreparedStatement =
    apply { parameters.forEachIndexed { index, value -> setObject(index + 1, value) } }
