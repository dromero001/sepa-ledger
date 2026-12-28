package io.github.dromero001.sepaledger.domain

/** A broken business rule, with a message that can be shown to the user as it is. */
interface DomainError {
    val message: String

    /** What the audit log keeps for ever: the message, unless part of it came from outside the application. */
    val auditMessage: String get() = message
}
