package io.github.dromero001.sepaledger.domain

/** A broken business rule, with a message that can be shown to the user as it is. */
interface DomainError {
    val message: String
}
