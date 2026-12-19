package io.github.dromero001.sepaledger.domain

import io.kotest.assertions.fail

/** Returns the value of a [Outcome.Success], failing the test with the error's message otherwise. */
fun <E, T> Outcome<E, T>.shouldSucceed(): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> fail("Expected success but was failure: ${describe(error)}")
    }

/** Returns the error of a [Outcome.Failure], failing the test otherwise. */
fun <E, T> Outcome<E, T>.shouldFail(): E =
    when (this) {
        is Outcome.Success -> fail("Expected failure but was success: $value")
        is Outcome.Failure -> error
    }

private fun describe(error: Any?): String = if (error is DomainError) "$error (${error.message})" else "$error"
