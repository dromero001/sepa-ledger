package io.github.dromero001.sepaledger.domain.account

/** Whether this is shaped like an ISO 3166 alpha-2 country code: two upper-case letters. */
internal fun String.isCountryCode(): Boolean = length == 2 && all { it in 'A'..'Z' }

internal fun Char.isAsciiLetterOrDigit(): Boolean = this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9'
