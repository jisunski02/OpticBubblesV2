package dev.jaysonguillen.opticbubbles.sheet

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D

/** Draws the shared sheet artwork onto a Java2D [Graphics2D]; [unit] is how many pixels make a millimetre. */
class Java2DPainter(private val graphics: Graphics2D, private val unit: Float) : Painter {
    init {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    }

    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {
        graphics.color = Color(color, true)
        graphics.fill(Rectangle2D.Float(x * unit, y * unit, w * unit, h * unit))
    }

    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) {
        graphics.color = Color(color, true)
        graphics.fill(Ellipse2D.Float((cx - r) * unit, (cy - r) * unit, 2 * r * unit, 2 * r * unit))
    }

    override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) {
        graphics.color = Color(color, true)
        graphics.stroke = BasicStroke(width * unit)
        graphics.draw(Ellipse2D.Float((cx - r) * unit, (cy - r) * unit, 2 * r * unit, 2 * r * unit))
    }

    override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {
        graphics.color = Color(color, true)
        graphics.stroke = BasicStroke(width * unit, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        graphics.draw(Line2D.Float(x1 * unit, y1 * unit, x2 * unit, y2 * unit))
    }

    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) {
        graphics.color = Color(color, true)
        graphics.stroke = BasicStroke(width * unit)
        graphics.draw(RoundRectangle2D.Float(x * unit, y * unit, w * unit, h * unit, 2 * radius * unit, 2 * radius * unit))
    }

    override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
        graphics.color = Color(color, true)
        graphics.font = Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(size * unit)
        val width = graphics.fontMetrics.stringWidth(text)
        val left = when (align) {
            TextAlign.LEFT -> x * unit
            TextAlign.CENTER -> x * unit - width / 2f
            TextAlign.RIGHT -> x * unit - width
        }
        graphics.drawString(text, left, y * unit)
    }
}
