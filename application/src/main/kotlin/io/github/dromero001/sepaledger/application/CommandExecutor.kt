package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditLog
import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.github.dromero001.sepaledger.application.port.CurrentUser
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import java.time.Clock

/**
 * Runs every command the same way: in one transaction, recording its outcome in the audit log.
 *
 * - Success: the result is recorded within the command's own transaction, which then commits.
 * - Refused by a business rule: the command's transaction is rolled back, so a rule checked after a first write
 *   cannot leave half a change behind, and the refusal is recorded in a new transaction.
 * - Crash: the transaction is rolled back and the failure is recorded in a new one, so that the audit log also shows
 *   the attempts that went wrong. The original exception is rethrown, even if recording it fails too.
 */
class CommandExecutor(
    private val transactions: TransactionRunner,
    private val auditLog: AuditLog,
    private val clock: Clock,
    private val currentUser: CurrentUser,
) {
    /**
     * Runs [block] for [command], whose class name and `toString()` are what the audit log records as the command and
     * its details; [describe] summarizes a successful result for the log.
     */
    @Suppress("TooGenericExceptionCaught") // Whatever the exception is, it is recorded and then rethrown.
    fun <E : DomainError, T> execute(
        command: Any,
        describe: (T) -> String,
        block: () -> Outcome<E, T>,
    ): Outcome<E, T> {
        var refusal: Outcome.Failure<E>? = null
        try {
            return transactions.inTransaction {
                when (val outcome = block()) {
                    is Outcome.Success -> {
                        outcome.also { record(command, AuditResult.SUCCEEDED, describe(it.value)) }
                    }

                    is Outcome.Failure -> {
                        refusal = outcome
                        throw RefusedCommand()
                    }
                }
            }
        } catch (_: RefusedCommand) {
            val refused = checkNotNull(refusal)
            transactions.inTransaction { record(command, AuditResult.REJECTED, refused.error.auditMessage) }
            return refused
        } catch (exception: Exception) {
            try {
                transactions.inTransaction {
                    record(command, AuditResult.FAILED, exception.message ?: exception::class.java.name)
                }
            } catch (auditFailure: Exception) {
                exception.addSuppressed(auditFailure)
            }
            throw exception
        }
    }

    /** Thrown only to roll back the transaction of a refused command; it never leaves this class. */
    private class RefusedCommand : RuntimeException(null, null, false, false)

    private fun record(
        command: Any,
        result: AuditResult,
        message: String,
    ) = auditLog.record(
        AuditRecord(
            occurredAt = clock.instant(),
            user = currentUser.name(),
            command = command::class.java.simpleName,
            details = command.toString(),
            result = result,
            message = message,
        ),
    )
}
