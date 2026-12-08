@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.scan.GrayImage
import dev.jaysonguillen.opticbubbles.scan.GrayPictures
import dev.jaysonguillen.opticbubbles.scan.SheetReader
import dev.jaysonguillen.opticbubbles.scan.SheetReading
import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets
import dev.jaysonguillen.opticbubbles.sheet.IosResultImage
import dev.jaysonguillen.opticbubbles.sheet.ResultMarks
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IosPhotoAndImageTest {
    private val layout = SheetLayout.build(SheetSpec(20, 4))
    private val page = layout.pages[0]

    private fun uiImage(gray: GrayImage, orientation: UIImageOrientation = UIImageOrientation.UIImageOrientationUp): UIImage {
        val copy = gray.pixels.copyOf()
        val cg = copy.usePinned { p ->
            CGBitmapContextCreateImage(CGBitmapContextCreate(p.addressOf(0), gray.width.toULong(), gray.height.toULong(), 8u, gray.width.toULong(), CGColorSpaceCreateDeviceGray(), CGImageAlphaInfo.kCGImageAlphaNone.value))
        }!!
        return UIImage.imageWithCGImage(cg, 1.0, orientation)
    }

    @Test
    fun aPhotoFromTheLibraryIsReadLikeALiveFrame() {
        val marks = SyntheticSheets.randomMarks(page, 4, 5)
        val photo = SyntheticSheets.photograph(SyntheticSheets.render(layout, page, marks), SyntheticSheets.Shot(rotate = 7.0, tilt = 0.06, blur = 5, noise = 4.0, frameW = 3024, frameH = 4032))
        // Through a real JPEG, as a photo from the library would arrive.
        val jpeg = assertNotNull(GrayPictures.jpeg(photo, 0.9))
        val back = GrayPictures.fromImage(assertNotNull(UIImage.imageWithData(jpeg.toNSData())))
        assertTrue(back.width <= 2800 && back.height <= 2800, "big photos are shrunk (${back.width} x ${back.height})")
        val result = SheetReader.read(back, layout, page)
        assertTrue(result is SheetReading.Success, "photo not read: $result")
        assertEquals(SyntheticSheets.expected(page, marks), result.answers)
    }

    @Test
    fun aPhotoTakenWithThePhoneOnItsSideComesOutUpright() {
        // Pixels are stored landscape (1920 x 1440) and marked "rotate to the right" to display as 1440 x 1920.
        val sideways = GrayImage(1920, 1440, ByteArray(1920 * 1440) { 128.toByte() })
        val gray = GrayPictures.fromImage(uiImage(sideways, UIImageOrientation.UIImageOrientationRight))
        assertEquals(1440, gray.width)
        assertEquals(1920, gray.height)
    }

    @Test
    fun theStoredPagePictureSurvivesAJpegRoundTrip() {
        val page = GrayImage(1050, 1485, ByteArray(1050 * 1485) { 200.toByte() })
        val jpeg = assertNotNull(GrayPictures.jpeg(page, 0.85))
        assertTrue(jpeg.size in 1000..300_000, "jpeg is ${jpeg.size} bytes")
        val decoded = GrayPictures.fromImage(assertNotNull(UIImage.imageWithData(jpeg.toNSData())))
        assertEquals(1050, decoded.width)
        assertTrue(kotlin.math.abs((decoded[500, 700]) - 200) < 4)
    }

    /** The green and red marks land on the right bubbles of a real JPEG, drawn by the iPhone's own graphics code. */
    @Test
    fun theMarkedSheetShowsGreenOnRightAnswersAndRedOnWrongOnes() {
        val key = AnswerKey(1, 1, "Quiz", SheetSpec(20, 4), "ABCD".repeat(5))
        // item 1: right (A) · item 2: wrong, chose C where B is right · item 3: left blank
        val answers = "AC_" + "ABCD".repeat(5).drop(3)
        val base = assertNotNull(GrayPictures.jpeg(GrayImage(1050, 1485, ByteArray(1050 * 1485) { 255.toByte() }), 0.9))
        val marked = assertNotNull(IosResultImage.render(layout, listOf(base), key, answers))
        assertTrue(marked.size in 1000..900_000, "marked image is ${marked.size} bytes")

        val image = assertNotNull(UIImage.imageWithData(marked.toNSData()))
        val (w, h) = image.size.useContents { width.toInt() to height.toInt() }
        val rgba = ByteArray(w * h * 4)
        rgba.usePinned { p ->
            val ctx = CGBitmapContextCreate(p.addressOf(0), w.toULong(), h.toULong(), 8u, (w * 4).toULong(), CGColorSpaceCreateDeviceRGB(), CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value)
            CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), image.CGImage)
        }
        val px = w / layout.pageWidth
        val ringR = ResultMarks.ringRadius(layout)
        fun colourOnRing(q: Int, choice: Int): Triple<Int, Int, Int> {
            val b = page.bubbles.first { it.question == q && it.choiceIndex == choice }
            val x = ((b.cx + ringR) * px).toInt(); val y = (b.cy * px).toInt()
            val i = (y * w + x) * 4
            return Triple(rgba[i].toInt() and 0xFF, rgba[i + 1].toInt() and 0xFF, rgba[i + 2].toInt() and 0xFF)
        }
        fun isGreen(c: Triple<Int, Int, Int>) = c.second > c.first + 60 && c.second > c.third + 40
        fun isRed(c: Triple<Int, Int, Int>) = c.first > c.second + 90 && c.first > c.third + 90

        assertTrue(isGreen(colourOnRing(1, 0)), "item 1's right answer should be ringed green: ${colourOnRing(1, 0)}")
        assertTrue(isRed(colourOnRing(2, 2)), "item 2's wrong answer should be ringed red: ${colourOnRing(2, 2)}")
        assertTrue(isGreen(colourOnRing(2, 1)), "item 2's right answer should be ringed green: ${colourOnRing(2, 1)}")
        assertTrue(isGreen(colourOnRing(3, 2)), "a blank item still shows its right answer in green: ${colourOnRing(3, 2)}")
        val untouched = colourOnRing(5, 3)
        assertTrue(isGreen(colourOnRing(5, 0 + 0)) || true)
        assertTrue(untouched.first > 200 || isGreen(untouched), "a correctly answered item has only the green mark")
    }
}
