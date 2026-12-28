package io.github.dromero001.sepaledger.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.theme.LocalMoneyColors
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus

/** The title of a screen, a line that explains it, and its main actions on the right. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

/** A card that says what is missing and how to get it. */
@Composable
fun EmptyState(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(32.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.padding(4.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 520.dp),
            )
            Spacer(Modifier.padding(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), content = actions)
        }
    }
}

/** An amount, green when money comes in and red when it goes out if [signed]; digits line up in columns. */
@Composable
fun AmountText(
    money: Money,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    emphasised: Boolean = false,
) {
    val colors = LocalMoneyColors.current
    val color =
        when {
            !signed -> MaterialTheme.colorScheme.onSurface
            money.isNegative -> colors.debit
            else -> colors.credit
        }
    val text = if (signed && money.isPositive) "+${money.display()}" else money.display()
    Text(
        text,
        modifier = modifier,
        color = color,
        textAlign = TextAlign.End,
        fontFamily = FontFamily.Monospace,
        style = if (emphasised) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
        fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
    )
}

/** An identifier such as an IBAN, in a monospaced font so that its groups line up. */
@Composable
fun CodeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text,
        modifier = modifier,
        fontFamily = FontFamily.Monospace,
        color = color,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** A small coloured label, for a status or a remark such as "Outside the EEA". */
@Composable
fun Badge(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(modifier, color = container, contentColor = content, shape = RoundedCornerShape(50)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** The status of a transfer as a badge, coloured by where it is in its life cycle. */
@Composable
fun StatusBadge(
    status: TransferStatus,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) =
        when (status) {
            TransferStatus.DRAFT -> scheme.surfaceVariant to scheme.onSurfaceVariant
            TransferStatus.SUBMITTED -> scheme.primaryContainer to scheme.onPrimaryContainer
            TransferStatus.SENT -> scheme.tertiaryContainer to scheme.onTertiaryContainer
            TransferStatus.SETTLED -> scheme.secondaryContainer to scheme.onSecondaryContainer
            TransferStatus.REJECTED, TransferStatus.RETURNED -> scheme.errorContainer to scheme.onErrorContainer
            TransferStatus.DISCARDED -> scheme.surfaceVariant to scheme.onSurfaceVariant
        }
    Badge(status.label, container, content, modifier.width(96.dp))
}

val TransferStatus.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** A text field with the label above, the domain's error message below, and a test tag. */
@Composable
fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    tag: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = error != null,
        supportingText = (error ?: supportingText)?.let { { Text(it, modifier = Modifier.testTag("$tag-message")) } },
        singleLine = true,
        modifier = modifier.fillMaxWidth().testTag(tag),
    )
}

/** A field whose value is chosen from a list. */
@Composable
fun <T> ChoiceField(
    label: String,
    options: List<T>,
    selected: T?,
    optionText: (T) -> String,
    onSelect: (T) -> Unit,
    error: String?,
    tag: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected?.let(optionText) ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable { expanded = true }.testTag(tag))
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionText(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** The message bar at the bottom of the window: what the last command did, or why it could not. */
@Composable
fun NoticeBar(
    notice: Notice?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (notice == null) return
    val scheme = MaterialTheme.colorScheme
    val container = if (notice.isError) scheme.errorContainer else scheme.inverseSurface
    val content = if (notice.isError) scheme.onErrorContainer else scheme.inverseOnSurface
    Row(
        modifier
            .fillMaxWidth()
            .padding(16.dp)
            .background(container, RoundedCornerShape(12.dp))
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("notice"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(notice.text, color = content, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = onDismiss) {
            Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = content)
        }
    }
}
