@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.sheet

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGContextFillEllipseInRect
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextSetFillColorWithColor
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetStrokeColorWithColor
import platform.CoreGraphics.CGContextStrokeEllipseInRect
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes

/** Draws the shared sheet artwork with UIKit/CoreGraphics; [unit] is how many points make a millimetre. */
class UiKitPainter(private val ctx: CGContextRef?, private val unit: Double) : Painter {
    private fun color(argb: Int): UIColor = UIColor.colorWithRed(
        red = ((argb shr 16) and 0xFF) / 255.0, green = ((argb shr 8) and 0xFF) / 255.0, blue = (argb and 0xFF) / 255.0,
        alpha = ((argb ushr 24) and 0xFF) / 255.0,
    )

    private fun rect(x: Float, y: Float, w: Float, h: Float): CValue<CGRect> = CGRectMake(x * unit, y * unit, w * unit, h * unit)

    override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {
        CGContextSetFillColorWithColor(ctx, color(color).CGColor)
        CGContextFillRect(ctx, rect(x, y, w, h))
    }

    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) {
        CGContextSetFillColorWithColor(ctx, color(color).CGColor)
        CGContextFillEllipseInRect(ctx, rect(cx - r, cy - r, 2 * r, 2 * r))
    }

    override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) {
        CGContextSetStrokeColorWithColor(ctx, color(color).CGColor)
        CGContextSetLineWidth(ctx, width * unit)
        CGContextStrokeEllipseInRect(ctx, rect(cx - r, cy - r, 2 * r, 2 * r))
    }

    override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {
        val path = UIBezierPath()
        path.moveToPoint(CGPointMake(x1 * unit, y1 * unit))
        path.addLineToPoint(CGPointMake(x2 * unit, y2 * unit))
        path.lineWidth = width * unit
        path.lineCapStyle = platform.CoreGraphics.CGLineCap.kCGLineCapRound
        color(color).setStroke()
        path.stroke()
    }

    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) {
        val path = UIBezierPath.bezierPathWithRoundedRect(rect(x, y, w, h), cornerRadius = radius * unit)
        path.lineWidth = width * unit
        color(color).setStroke()
        path.stroke()
    }

    override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
        val font = if (bold) UIFont.boldSystemFontOfSize(size * unit) else UIFont.systemFontOfSize(size * unit)
        val attributes = mapOf<Any?, Any?>(NSFontAttributeName to font, NSForegroundColorAttributeName to color(color))
        val string = NSString.create(string = text)
        val width = string.sizeWithAttributes(attributes).useContents { width }
        val left = when (align) { TextAlign.LEFT -> x * unit; TextAlign.CENTER -> x * unit - width / 2; TextAlign.RIGHT -> x * unit - width }
        // UIKit places text by its top edge; the sheet gives the baseline.
        string.drawAtPoint(CGPointMake(left, y * unit - font.ascender), withAttributes = attributes)
    }
}
