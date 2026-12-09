@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.sheet

import androidx.compose.ui.graphics.ImageBitmap
import dev.jaysonguillen.opticbubbles.toByteArray
import dev.jaysonguillen.opticbubbles.ui.decodeImage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation

/** The printed answer sheet as the phone draws it: a PDF to print or share, and pictures to preview. */
object IosSheetRendering {
    private const val PT_PER_MM = 72.0 / 25.4

    /**
     * An A4 PDF, one page per [SheetLayout] page, at 1 mm = 72 / 25.4 pt so printing at 100% keeps the geometry.
     * [shaded] (question -> choice indexes) is only for testing the scanner.
     */
    fun pdf(layout: SheetLayout, header: SheetHeader = SheetHeader(), shaded: Map<Int, Set<Int>> = emptyMap()): NSData {
        val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, layout.pageWidth * PT_PER_MM, layout.pageHeight * PT_PER_MM))
        return renderer.PDFDataWithActions { context ->
            for (page in layout.pages) {
                context?.beginPage()
                SheetDrawing.draw(UiKitPainter(UIGraphicsGetCurrentContext(), PT_PER_MM), layout, page, header, shaded)
            }
        }
    }

    /** Each page drawn on white, [widthPx] pixels wide, as a picture. */
    fun previews(layout: SheetLayout, header: SheetHeader = SheetHeader(), widthPx: Int = 1500, shaded: Map<Int, Set<Int>> = emptyMap()): List<ImageBitmap> {
        val unit = widthPx / layout.pageWidth.toDouble()
        return layout.pages.mapNotNull { page ->
            val image = bitmap(widthPx.toDouble(), layout.pageHeight * unit) { ctx ->
                UIColor.whiteColor.setFill()
                platform.CoreGraphics.CGContextFillRect(ctx, CGRectMake(0.0, 0.0, widthPx.toDouble(), layout.pageHeight * unit))
                SheetDrawing.draw(UiKitPainter(ctx, unit), layout, page, header, shaded)
            }
            UIImagePNGRepresentation(image)?.toByteArray()?.let(::decodeImage)
        }
    }

    /** Draws into a new picture [width] x [height] pixels (not points) and returns it. */
    fun bitmap(width: Double, height: Double, draw: (platform.CoreGraphics.CGContextRef?) -> Unit): UIImage {
        val format = UIGraphicsImageRendererFormat.defaultFormat()
        format.scale = 1.0
        format.opaque = true
        return UIGraphicsImageRenderer(size = CGSizeMake(width, height), format = format).imageWithActions { draw(UIGraphicsGetCurrentContext()) }
    }

    /** JPEG bytes of [image], at the best quality that keeps it under [maxBytes] (a database row has to stay small). */
    fun jpeg(image: UIImage, maxBytes: Int = Int.MAX_VALUE, qualities: List<Double> = listOf(0.85, 0.7, 0.55, 0.4)): ByteArray {
        var last = ByteArray(0)
        for (q in qualities) {
            last = UIImageJPEGRepresentation(image, q)?.toByteArray() ?: ByteArray(0)
            if (last.size <= maxBytes) break
        }
        return last
    }
}
