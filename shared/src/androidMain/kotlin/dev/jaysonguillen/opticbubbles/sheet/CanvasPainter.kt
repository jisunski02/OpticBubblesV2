package dev.jaysonguillen.opticbubbles.sheet

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/** Draws the shared sheet artwork onto an Android [Canvas]; [unit] is how many canvas units make a millimetre. */
internal class CanvasPainter(private val canvas: Canvas, private val unit: Float) : Painter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {
        paint.style = Paint.Style.FILL; paint.color = color
        canvas.drawRect(x * unit, y * unit, (x + w) * unit, (y + h) * unit, paint)
    }

    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) {
        paint.style = Paint.Style.FILL; paint.color = color
        canvas.drawCircle(cx * unit, cy * unit, r * unit, paint)
    }

    override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) {
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth = width * unit
        canvas.drawCircle(cx * unit, cy * unit, r * unit, paint)
    }

    override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth = width * unit; paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x1 * unit, y1 * unit, x2 * unit, y2 * unit, paint)
        paint.strokeCap = Paint.Cap.BUTT
    }

    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) {
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth = width * unit
        canvas.drawRoundRect(x * unit, y * unit, (x + w) * unit, (y + h) * unit, radius * unit, radius * unit, paint)
    }

    override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
        paint.style = Paint.Style.FILL; paint.color = color
        paint.textSize = size * unit
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textAlign = when (align) { TextAlign.LEFT -> Paint.Align.LEFT; TextAlign.CENTER -> Paint.Align.CENTER; TextAlign.RIGHT -> Paint.Align.RIGHT }
        canvas.drawText(text, x * unit, y * unit, paint)
    }
}
