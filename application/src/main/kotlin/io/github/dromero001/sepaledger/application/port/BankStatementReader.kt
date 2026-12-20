package io.github.dromero001.sepaledger.application.port

import io.github.dromero001.sepaledger.application.UnreadableBankStatement
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement

/** Reads a bank statement file in the bank's format, refusing anything that is not a valid statement. */
fun interface BankStatementReader {
    fun read(document: ByteArray): Outcome<UnreadableBankStatement, BankStatement>
}
