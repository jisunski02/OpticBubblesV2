package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.scan.MarkKind

private val LiveGreen = Color(0xFF35E07F)
private val LiveRed = Color(0xFFFF4F4F)
private val LiveAmber = Color(0xFFFFB020)

/** A solid dot inside a dotted ring for a shaded bubble, or just the dotted ring for where an answer should have been. */
fun DrawScope.drawLiveMark(kind: MarkKind, centre: Offset, r: Float) {
    val colour = when (kind) { MarkKind.RightDot, MarkKind.RightRing -> LiveGreen; MarkKind.PartialRing -> LiveAmber; else -> LiveRed }
    val width = maxOf(1.5.dp.toPx(), r * 0.16f)
    val dotted = Stroke(width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(width * 0.1f, width * 2.2f)))
    if (kind == MarkKind.RightDot || kind == MarkKind.WrongDot) drawCircle(colour.copy(alpha = 0.9f), r * 0.55f, centre)
    drawCircle(colour, r * 1.25f, centre, style = dotted)
}
