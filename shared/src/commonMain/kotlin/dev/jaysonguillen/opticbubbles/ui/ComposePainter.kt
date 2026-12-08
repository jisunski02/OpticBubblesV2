package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import dev.jaysonguillen.opticbubbles.sheet.Painter
import dev.jaysonguillen.opticbubbles.sheet.TextAlign

/** Draws the shared sheet artwork onto a Compose canvas; [pxPerMm] converts the sheet's millimetres to pixels. */
internal class ComposePainter(private val scope: DrawScope, private val pxPerMm: Float, private val measurer: TextMeasurer) : Painter {
    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) =
        scope.drawRect(Color(color), Offset(x * pxPerMm, y * pxPerMm), Size(w * pxPerMm, h * pxPerMm))

    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) =
        scope.drawCircle(Color(color), r * pxPerMm, Offset(cx * pxPerMm, cy * pxPerMm))

    override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) =
        scope.drawCircle(Color(color), r * pxPerMm, Offset(cx * pxPerMm, cy * pxPerMm), style = Stroke(width * pxPerMm))

    override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) =
        scope.drawLine(Color(color), Offset(x1 * pxPerMm, y1 * pxPerMm), Offset(x2 * pxPerMm, y2 * pxPerMm), width * pxPerMm, androidx.compose.ui.graphics.StrokeCap.Round)

    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) =
        scope.drawRoundRect(
            Color(color), Offset(x * pxPerMm, y * pxPerMm), Size(w * pxPerMm, h * pxPerMm),
            CornerRadius(radius * pxPerMm), Stroke(width * pxPerMm),
        )

    override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
        val px = size * pxPerMm
        if (px < 2f) return
        val style = TextStyle(color = Color(color), fontSize = with(scope) { px.toSp() }, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        val laid = measurer.measure(text, style, softWrap = false)
        val left = when (align) {
            TextAlign.LEFT -> x * pxPerMm
            TextAlign.CENTER -> x * pxPerMm - laid.size.width / 2f
            TextAlign.RIGHT -> x * pxPerMm - laid.size.width
        }
        scope.drawText(laid, topLeft = Offset(left, y * pxPerMm - laid.firstBaseline))
    }
}

