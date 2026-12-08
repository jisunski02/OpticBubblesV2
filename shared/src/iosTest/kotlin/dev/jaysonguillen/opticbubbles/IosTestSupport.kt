@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.scan.GrayImage
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.Foundation.CFBridgingRetain
import platform.CoreFoundation.CFURLRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetGrayFillColor
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGPDFDocumentCreateWithURL
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.kCGPDFMediaBox
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL

/** Opens PDF bytes the way any PDF viewer would, so tests check what a printer or another app would see. */
object PdfInspector {
    class Info(val pages: Int, val width: Double, val height: Double)

    fun inspect(pdf: NSData): Info {
        val doc = open(pdf)
        val page = CGPDFDocumentGetPage(doc, 1u)
        val box = CGPDFPageGetBoxRect(page, kCGPDFMediaBox)
        return box.useContents { Info(CGPDFDocumentGetNumberOfPages(doc).toInt(), size.width, size.height) }
    }

    /** Page 1 drawn at [pxPerMm] pixels per millimetre on white, as the grayscale picture a flat scan would give. */
    fun render(pdf: NSData, layout: SheetLayout, pxPerMm: Double = 8.0): GrayImage {
        val doc = open(pdf)
        val page = CGPDFDocumentGetPage(doc, 1u)
        val box = CGPDFPageGetBoxRect(page, kCGPDFMediaBox)
        val w = (layout.pageWidth * pxPerMm).toInt(); val h = (layout.pageHeight * pxPerMm).toInt()
        val pixels = ByteArray(w * h)
        pixels.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(pinned.addressOf(0), w.toULong(), h.toULong(), 8u, w.toULong(), CGColorSpaceCreateDeviceGray(), CGImageAlphaInfo.kCGImageAlphaNone.value)
            CGContextSetGrayFillColor(ctx, 1.0, 1.0)
            CGContextFillRect(ctx, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()))
            box.useContents { CGContextScaleCTM(ctx, w / size.width, h / size.height) }
            CGContextDrawPDFPage(ctx, page)
        }
        return GrayImage(w, h, pixels)
    }

    private fun open(pdf: NSData): platform.CoreGraphics.CGPDFDocumentRef {
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + "inspect-${pdf.length}.pdf")
        check(writeFile(pdf.toByteArray(), url))
        return CGPDFDocumentCreateWithURL(CFBridgingRetain(url) as CFURLRef?) ?: error("not a PDF")
    }
}
