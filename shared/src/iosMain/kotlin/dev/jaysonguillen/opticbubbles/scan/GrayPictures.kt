@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.IosSheetRendering
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.drawInRect
import kotlinx.cinterop.useContents
import dev.jaysonguillen.opticbubbles.toByteArray
import kotlin.math.max
import kotlin.math.roundToInt

/** Moving grayscale pictures in and out of UIKit. */
object GrayPictures {
    /** [image] as a grayscale picture no longer than [maxSide] pixels on its longest side, turned the right way up. */
    fun fromImage(image: UIImage, maxSide: Int = 2800): GrayImage {
        val (iw, ih) = image.size.useContents { width to height }
        val scale = if (max(iw, ih) > maxSide) maxSide / max(iw, ih) else 1.0
        val w = max(1, (iw * scale).roundToInt()); val h = max(1, (ih * scale).roundToInt())
        // Drawing it through UIKit applies the photo's orientation, so a phone held sideways still comes out upright.
        val upright = IosSheetRendering.bitmap(w.toDouble(), h.toDouble()) { image.drawInRect(CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble())) }
        val pixels = ByteArray(w * h)
        pixels.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(pinned.addressOf(0), w.toULong(), h.toULong(), 8u, w.toULong(), CGColorSpaceCreateDeviceGray(), CGImageAlphaInfo.kCGImageAlphaNone.value)
            CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), upright.CGImage)
        }
        return GrayImage(w, h, pixels)
    }

    /** [gray] as a JPEG. */
    fun jpeg(gray: GrayImage, quality: Double): ByteArray? {
        val copy = gray.pixels.copyOf()
        val image = copy.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(pinned.addressOf(0), gray.width.toULong(), gray.height.toULong(), 8u, gray.width.toULong(), CGColorSpaceCreateDeviceGray(), CGImageAlphaInfo.kCGImageAlphaNone.value)
            CGBitmapContextCreateImage(ctx)
        } ?: return null
        return UIImageJPEGRepresentation(UIImage.imageWithCGImage(image), quality)?.toByteArray()
    }
}
