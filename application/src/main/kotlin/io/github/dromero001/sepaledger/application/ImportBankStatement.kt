package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.success
import java.time.Clock

/** A bank statement file to import: its name, for the record, and its bytes. */
class ImportBankStatement(
    val fileName: String,
    document: ByteArray,
) {
    private val content = document.copyOf()

    val document: ByteArray get() = content.copyOf()

    /** What the audit log records: the file, never its content. */
    override fun toString(): String = "ImportBankStatement(file $fileName, ${content.size} bytes)"
}

/** A stored bank statement, the account it reports on, and what reconciliation proposes for each of its entries. */
data class BankStatementReconciliation(
    val statement: BankStatementSummary,
    val account: OwnAccount,
    val proposals: List<ReconciliationProposal>,
    /** The statement had been imported before, from the same file: nothing was stored this time. */
    val alreadyImported: Boolean = false,
)

sealed interface ImportBankStatementError : DomainError

/** The file is not a bank statement the application can read; [reason] says why. */
data class UnreadableBankStatement(
    val reason: String,
) : ImportBankStatementError {
    override val message = "The file is not a valid camt.053.001.08 bank statement: $reason"
}

data class BankStatementOfUnknownAccount(
    val iban: Iban,
) : ImportBankStatementError {
    override val message = "The statement is of account ${iban.formatted()}, which is not one of our accounts"
}

data class BankStatementAlreadyImported(
    val statementId: BankStatementId,
    val iban: Iban,
) : ImportBankStatementError {
    override val message =
        "Statement $statementId of ${iban.formatted()} was already imported from a different file; " +
            "the bank must give a corrected statement a new id"
}

/**
 * Imports a bank statement (ADR 13): reads it, stores it once, and reconciles it with the transfers. It only
 * proposes; nothing is settled or booked.
 */
class ImportBankStatementUseCase(
    private val reader: BankStatementReader,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val statements: BankStatementRepository,
    private val settlements: SettlementRepository,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    /**
     * The file is read and checked against the schema before the command's transaction starts, so a large file never
     * holds the ledger's write lock; a file that cannot be read is still refused, and a reader that crashes still
     * recorded as a failure, in the audit log like any other command.
     */
    @Suppress("TooGenericExceptionCaught") // Rethrown inside the executor, which records it and throws it again.
    fun execute(command: ImportBankStatement): Outcome<ImportBankStatementError, BankStatementReconciliation> {
        val document = command.document
        val read =
            try {
                reader.read(document)
            } catch (crash: Exception) {
                return commands.execute(command, describe = ::describe) { throw crash }
            }
        return commands.execute(command, describe = ::describe) { read.flatMap { import(command, document, it) } }
    }

    private fun import(
        command: ImportBankStatement,
        document: ByteArray,
        statement: BankStatement,
    ): Outcome<ImportBankStatementError, BankStatementReconciliation> {
        val account =
            accounts.findByIban(statement.accountIban)
                ?: return failure(BankStatementOfUnknownAccount(statement.accountIban))
        val earlier = statements.find(account.id, statement.id)
        return when {
            earlier == null -> {
                val stored =
                    StoredBankStatement(
                        accountId = account.id,
                        statementId = statement.id,
                        messageId = statement.messageId,
                        createdAt = statement.createdAt,
                        importedAt = clock.instant(),
                        fileName = command.fileName,
                        numberOfEntries = statement.entries.size,
                        document = BankStatementDocument(document),
                    )
                statements.add(stored)
                success(
                    reconciliationOf(
                        statement,
                        stored,
                        account,
                        transfers.findAll(),
                        counterparties.findAll(),
                        settlements.findAll(),
                    ),
                )
            }

            earlier.document == BankStatementDocument(document) -> {
                success(
                    reconciliationOf(
                        statement,
                        earlier,
                        account,
                        transfers.findAll(),
                        counterparties.findAll(),
                        settlements.findAll(),
                        alreadyImported = true,
                    ),
                )
            }

            else -> {
                failure(BankStatementAlreadyImported(statement.id, account.iban))
            }
        }
    }

    private fun describe(result: BankStatementReconciliation): String {
        val statement = "Statement ${result.statement.statementId} of ${result.account.iban.formatted()}"
        if (result.alreadyImported) {
            return "$statement was already imported on ${result.statement.importedAt}; nothing changed"
        }
        val proposals = result.proposals
        return "Imported ${statement.replaceFirstChar(Char::lowercaseChar)}: " +
            "${proposals.count { it is ReconciliationProposal.Match }} to settle, " +
            "${proposals.count { it is ReconciliationProposal.AlreadySettled }} already settled, " +
            "${proposals.count { it is ReconciliationProposal.Mismatch }} mismatches, " +
            "${proposals.count { it is ReconciliationProposal.Unmatched }} unmatched"
    }
}
