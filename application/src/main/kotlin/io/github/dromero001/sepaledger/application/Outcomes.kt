package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.getOrElse

/**
 * The value of an outcome whose failure is impossible because the caller has already checked the rule; a failure here
 * is a bug, so it throws.
 */
internal fun <E : DomainError, T> Outcome<E, T>.getOrThrow(): T =
    getOrElse { error("A rule that was already checked failed: ${it.message}") }
