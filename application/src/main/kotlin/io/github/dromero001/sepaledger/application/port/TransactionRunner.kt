package io.github.dromero001.sepaledger.application.port

/**
 * Runs a unit of work in one database transaction: it commits when [block] returns and rolls everything back when it
 * throws. Every use case runs in exactly one transaction.
 */
interface TransactionRunner {
    fun <T> inTransaction(block: () -> T): T
}
