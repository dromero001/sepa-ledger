package io.github.dromero001.sepaledger.domain

import kotlinx.coroutines.runBlocking

/**
 * Runs kotest's property checks (which are suspending functions) from a JUnit test. It returns Unit on purpose:
 * JUnit silently skips test methods that return a value, which `= runBlocking { checkAll(...) }` would do.
 */
fun propertyTest(checks: suspend () -> Unit) = runBlocking { checks() }
