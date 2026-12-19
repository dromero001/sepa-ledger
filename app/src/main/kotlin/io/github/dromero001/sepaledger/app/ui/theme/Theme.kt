package io.github.dromero001.sepaledger.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// A restrained palette: deep navy for actions, teal for money coming in, warm red for money going out.

private val LightColors: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF1D4E89),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD6E3FF),
        onPrimaryContainer = Color(0xFF001B3E),
        secondary = Color(0xFF00696B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFB5F0F0),
        onSecondaryContainer = Color(0xFF002020),
        tertiary = Color(0xFF8A5100),
        tertiaryContainer = Color(0xFFFFDDB8),
        onTertiaryContainer = Color(0xFF2C1600),
        background = Color(0xFFF7F9FC),
        surface = Color(0xFFF7F9FC),
        surfaceVariant = Color(0xFFE0E2EC),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF1F3F8),
        surfaceContainer = Color(0xFFEBEEF4),
        outlineVariant = Color(0xFFC4C6D0),
    )

private val DarkColors: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFA8C8FF),
        onPrimary = Color(0xFF003063),
        primaryContainer = Color(0xFF00468C),
        onPrimaryContainer = Color(0xFFD6E3FF),
        secondary = Color(0xFF80D4D5),
        onSecondary = Color(0xFF003738),
        secondaryContainer = Color(0xFF004F51),
        onSecondaryContainer = Color(0xFFB5F0F0),
        tertiary = Color(0xFFFFB960),
        tertiaryContainer = Color(0xFF693C00),
        onTertiaryContainer = Color(0xFFFFDDB8),
        background = Color(0xFF111418),
        surface = Color(0xFF111418),
        surfaceVariant = Color(0xFF43474E),
        surfaceContainerLowest = Color(0xFF0C0E12),
        surfaceContainerLow = Color(0xFF191C20),
        surfaceContainer = Color(0xFF1D2024),
        outlineVariant = Color(0xFF43474E),
    )

/** Colours for amounts, which Material does not name: money in, money out. */
@Immutable
data class MoneyColors(
    val credit: Color,
    val debit: Color,
)

val LocalMoneyColors =
    staticCompositionLocalOf { MoneyColors(credit = Color(0xFF00696B), debit = Color(0xFFB3261E)) }

@Composable
fun SepaLedgerTheme(
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val moneyColors =
        if (dark) {
            MoneyColors(credit = Color(0xFF80D4D5), debit = Color(0xFFFFB4AB))
        } else {
            MoneyColors(credit = Color(0xFF00696B), debit = Color(0xFFB3261E))
        }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
        CompositionLocalProvider(LocalMoneyColors provides moneyColors, content = content)
    }
}
