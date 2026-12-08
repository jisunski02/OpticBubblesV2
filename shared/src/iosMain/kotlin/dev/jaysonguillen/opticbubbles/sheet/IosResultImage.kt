@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.sheet

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.toNSData
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.drawInRect

/** Marks a scanned sheet green and red on the phone, the iPhone's counterpart of the Android marked image. */
object IosResultImage {
    /** A database row has to stay small. */
    private const val MAX_BYTES = 900_000

    /** [pages] are JPEGs of the straightened pages, in order; the marked page comes back as a JPEG. Null if a page can't be read. */
    fun render(layout: SheetLayout, pages: List<ByteArray>, key: AnswerKey, answers: String, doubtful: List<Int> = emptyList()): ByteArray? {
        require(pages.size == layout.pages.size) { "expected ${layout.pages.size} page images, got ${pages.size}" }
        val base = UIImage.imageWithData(pages[0].toNSData() as NSData) ?: return null
        val (w, h) = base.size.useContents { width to height }
        val marked = IosSheetRendering.bitmap(w, h) { ctx ->
            base.drawInRect(CGRectMake(0.0, 0.0, w, h))
            ResultMarks.draw(UiKitPainter(UIGraphicsGetCurrentContext() ?: ctx, w / layout.pageWidth), layout, layout.pages[0], key, answers, doubtful)
        }
        return IosSheetRendering.jpeg(marked, MAX_BYTES)
    }
}
