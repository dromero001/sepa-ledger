package io.github.dromero001.sepaledger.domain.reconciliation

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.success
import java.time.Instant
import java.time.LocalDate

/** The bank's identification of a statement (camt.053 `Stmt/Id`), unique for the account it reports on. */
@ConsistentCopyVisibility
data class BankStatementId private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH = 35

        private const val SUBJECT = "Statement id"

        fun parse(text: String): Outcome<TextError, BankStatementId> =
            when {
                text.isBlank() -> failure(TextError.Blank(SUBJECT))
                text.length > MAX_LENGTH -> failure(TextError.TooLong(SUBJECT, MAX_LENGTH, text.length))
                else -> success(BankStatementId(text))
            }
    }
}

/**
 * One bank entry of an imported statement: the statement and the entry's number in it, from 1, in the order the
 * statement lists them (an entry booked for several transfers counts once per transfer). Unambiguous within an
 * account, since a statement id is unique per account; it is what a settlement records as its evidence.
 */
data class BankEntryReference(
    val statementId: BankStatementId,
    val entryNumber: Int,
) {
    init {
        require(entryNumber >= 1) { "Entries are numbered from 1: $entryNumber" }
    }

    override fun toString(): String = "statement $statementId, entry $entryNumber"
}

/** Whether a bank entry took money out of the account or brought it in (camt.053 `CdtDbtInd`). */
enum class EntryDirection { DEBIT, CREDIT }

/**
 * One movement a bank statement reports on our account: an entry (camt.053 `Ntry`), or one transaction of an entry
 * the bank booked for several transfers together (a batch booking). Text fields are as the bank wrote them.
 */
data class BankEntry(
    /** The bank's own reference for the entry (`AcctSvcrRef`), when it gives one. */
    val reference: String?,
    val direction: EntryDirection,
    /** Never negative (the schema allows zero); [direction] says which way it went. */
    val amount: Money,
    /** Booked (status `BOOK`), as opposed to pending or for information only. */
    val booked: Boolean,
    val bookingDate: LocalDate?,
    val endToEndId: String?,
    /** The IBAN of the creditor's account, when the bank reports it. */
    val creditorAccount: String?,
    val creditorName: String?,
    val remittanceInformation: String?,
    /** The entry undoes an earlier one (`RvslInd`): it is never the execution of a transfer. */
    val reversal: Boolean = false,
    /** `AcctSvcrRef` alone: the same in every statement that repeats the entry, unlike a number within a statement. */
    val servicerReference: String? = null,
    /** The entry gives back a payment made earlier (camt.053 `RtrInf`), and why. */
    val returned: BankReturn? = null,
) {
    init {
        require(!amount.isNegative) { "A bank entry's amount is never negative: $amount" }
    }
}

/** That a bank entry is a return, with the reason code the bank gives (`RtrInf/Rsn/Cd`), if it gives one. */
data class BankReturn(
    val reasonCode: String?,
)

/** A bank-to-customer statement (camt.053) of one of our accounts, as the bank sent it. */
data class BankStatement(
    val id: BankStatementId,
    /** The identification of the message that carried the statement (`GrpHdr/MsgId`). */
    val messageId: String,
    val createdAt: Instant,
    val accountIban: Iban,
    /** In the order of the statement. */
    val entries: List<BankEntry>,
)
