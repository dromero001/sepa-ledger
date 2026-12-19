package io.github.dromero001.sepaledger.app.ui.common

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome

/**
 * The base of the view models: they turn what the user does into use case calls on the [worker] and keep the state
 * the screens draw. They hold no business rule; the domain and the use cases decide, and the view model reports.
 */
abstract class ViewModel(
    private val worker: Worker,
    protected val notices: Notices,
) {
    /**
     * Runs [action] on the worker. A broken rule comes back from the use cases as an [Outcome]; anything else that
     * goes wrong (a full disk, a locked database) becomes a readable message instead of a stack trace. The command
     * has already been rolled back and recorded in the audit log by then.
     */
    @Suppress("TooGenericExceptionCaught") // Every failure must reach the user as a message, whatever its type.
    protected fun perform(action: () -> Unit) =
        worker.run {
            try {
                action()
            } catch (exception: Exception) {
                logger.log(System.Logger.Level.ERROR, "Operation failed", exception)
                notices.error(failureMessage(exception))
            }
        }

    /** Reports the outcome of a command: [describe] on success, the broken rule's message on failure. */
    protected fun <E : DomainError, T> Outcome<E, T>.report(describe: (T) -> String): T? =
        when (this) {
            is Outcome.Success -> value.also { notices.info(describe(it)) }
            is Outcome.Failure -> null.also { notices.error(error.message) }
        }

    private companion object {
        val logger: System.Logger = System.getLogger("io.github.dromero001.sepaledger.app")
    }
}

/** How an unexpected failure is shown: its message only, never a stack trace. */
fun failureMessage(exception: Exception): String =
    "The operation could not be completed: ${exception.message ?: exception::class.simpleName}"
