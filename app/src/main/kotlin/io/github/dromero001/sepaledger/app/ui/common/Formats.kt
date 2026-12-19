package io.github.dromero001.sepaledger.app.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.dromero001.sepaledger.domain.money.Money
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The time zone the screens show times in: the computer's, or a fixed one in tests and screenshots. */
val LocalZone = staticCompositionLocalOf<ZoneId> { ZoneId.systemDefault() }

// DecimalFormat is not thread-safe, so each call makes its own.
private fun amountFormat() = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.UK))

private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** An amount as a statement shows it: `1,250.00 EUR`, `-100.00 EUR`. */
fun Money.display(): String = "${amountFormat().format(amount)} ${currency.currencyCode}"

/** A moment in the given time zone, to the minute: `2026-12-19 10:15`. */
fun Instant.display(zone: ZoneId): String = timeFormat.format(atZone(zone))
