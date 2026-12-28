package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import java.time.LocalDate

/** Reads the statements a test registered for some bytes; any other bytes are unreadable. */
class FakeBankStatementReader : BankStatementReader {
    private val statements = mutableMapOf<String, BankStatement>()

    /** Runs on every read, so that a test can see when the application reads. */
    var onRead: () -> Unit = {}

    fun willRead(
        document: ByteArray,
        statement: BankStatement,
    ) {
        statements[String(document)] = statement
    }

    override fun read(document: ByteArray): Outcome<UnreadableBankStatement, BankStatement> {
        onRead()
        return statements[String(document)]?.let(::success) ?: failure(UnreadableBankStatement(UNREADABLE))
    }

    companion object {
        const val UNREADABLE = "Line 1, column 1: not a test statement"
    }
}

/** The booked debit with which a bank reports that it executed [transfer], to [creditor], on its execution date. */
fun bankEntry(
    transfer: Transfer,
    creditor: Counterparty,
    bookingDate: LocalDate = transfer.details.requestedExecutionDate,
) = BankEntry(
    reference = "BANK-${transfer.details.endToEndId}",
    direction = EntryDirection.DEBIT,
    amount = transfer.details.amount,
    booked = true,
    bookingDate = bookingDate,
    endToEndId = transfer.details.endToEndId.value,
    creditorAccount = creditor.iban.value,
    creditorName = creditor.name.value,
    remittanceInformation = transfer.details.remittanceInformation?.value,
    servicerReference = "BANK-${transfer.details.endToEndId}",
)
