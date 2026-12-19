package io.github.dromero001.sepaledger.app.assets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap

/**
 * The application icon: a ledger page on a navy tile. Debits (navy) on the left, credits (teal) on the right, and the
 * accountant's double rule under the totals, because every entry balances.
 */
@Composable
fun AppIcon() {
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension
        val navy = Color(0xFF1D4E89)
        val teal = Color(0xFF00898B)
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFF2F6DB5), Color(0xFF0C2A50)), Offset.Zero, Offset(s, s)),
            topLeft = Offset(s * 0.04f, s * 0.04f),
            size = Size(s * 0.92f, s * 0.92f),
            cornerRadius = CornerRadius(s * 0.21f),
        )
        val left = s * 0.24f
        val top = s * 0.19f
        val width = s * 0.52f
        val height = s * 0.62f
        drawRoundRect(Color.White, Offset(left, top), Size(width, height), CornerRadius(s * 0.05f))
        val stroke = s * 0.045f
        val middle = left + width / 2
        drawLine(
            Color(0xFFD5DCE6),
            Offset(middle, top + height * 0.12f),
            Offset(middle, top + height * 0.70f),
            s * 0.012f,
        )
        listOf(0.20f, 0.36f, 0.52f).forEachIndexed { row, y ->
            val lineY = top + height * y
            if (row % 2 == 0) {
                drawLine(
                    navy,
                    Offset(left + width * 0.12f, lineY),
                    Offset(middle - width * 0.08f, lineY),
                    stroke,
                    StrokeCap.Round,
                )
            } else {
                drawLine(
                    teal,
                    Offset(middle + width * 0.08f, lineY),
                    Offset(left + width * 0.88f, lineY),
                    stroke,
                    StrokeCap.Round,
                )
            }
        }
        listOf(0.78f, 0.88f).forEach { y ->
            val lineY = top + height * y
            drawLine(
                navy,
                Offset(left + width * 0.12f, lineY),
                Offset(left + width * 0.88f, lineY),
                s * 0.03f,
                StrokeCap.Round,
            )
        }
    }
}
