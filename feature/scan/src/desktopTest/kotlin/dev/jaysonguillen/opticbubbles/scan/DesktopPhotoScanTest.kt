package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets.Shot
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class DesktopPhotoScanTest {
    private val spec = SheetSpec(20, 4)
    private val layout = SheetLayout.build(spec)
    private val page = layout.pages[0]
    private val marks = SyntheticSheets.randomMarks(page, spec.choices, seed = 7)
    private val expected = SyntheticSheets.expected(page, marks)

    /** A phone-like photo of a filled-in sheet. */
    private fun photo(shot: Shot = Shot(rotate = 3.0, tilt = 0.05)): GrayImage =
        SyntheticSheets.photograph(SyntheticSheets.render(layout, page, marks), shot)

    @Test
    fun readsAJpegPhotoOfASheetAndGetsEveryAnswer() {
        val bytes = assertNotNull(GrayPictures.jpeg(photo(), 90))

        val outcome = DesktopPhotoScan.read(bytes, layout)

        assertIs<DesktopPhotoScan.Outcome.Read>(outcome)
        assertEquals(expected, outcome.capture.answers)
        assertEquals(1, outcome.capture.pages.size)
        assertNotNull(GrayPictures.fromEncoded(outcome.capture.pages.single()), "the kept page picture is a real image")
    }

    @Test
    fun aPhotoStoredSidewaysWithARotationNoteIsTurnedUpright() {
        val upright = photo()
        // Stored the way a phone held sideways stores it: rotated, with a note (EXIF orientation 6) saying to turn it back.
        val storedWidth = upright.height
        val storedHeight = upright.width
        val stored = GrayImage(storedWidth, storedHeight)
        // stored(x, y) = upright(x' = storedHeight - 1 - y, y' = x), the inverse of the orientation-6 mapping.
        for (y in 0 until storedHeight) for (x in 0 until storedWidth) stored[x, y] = upright[storedHeight - 1 - y, x]
        val bytes = withExifOrientation(assertNotNull(GrayPictures.jpeg(stored, 90)), orientation = 6)

        val outcome = DesktopPhotoScan.read(bytes, layout)

        assertIs<DesktopPhotoScan.Outcome.Read>(outcome)
        assertEquals(expected, outcome.capture.answers)
    }

    @Test
    fun aSheetForAnotherKeyIsNotAccepted() {
        val bytes = assertNotNull(GrayPictures.jpeg(photo(), 90))
        val otherKey = SheetLayout.build(SheetSpec(40, 4))

        val outcome = DesktopPhotoScan.read(bytes, otherKey)

        assertIs<DesktopPhotoScan.Outcome.WrongSheet>(outcome)
    }

    @Test
    fun aPictureWithNoSheetInItFindsNoSheet() {
        val blank = GrayImage(1200, 1600).also { it.pixels.fill(200.toByte()) }

        val outcome = DesktopPhotoScan.read(assertNotNull(GrayPictures.jpeg(blank, 90)), layout)

        assertIs<DesktopPhotoScan.Outcome.NoSheet>(outcome)
    }

    @Test
    fun bytesThatAreNotAPictureAreUnreadable() {
        val outcome = DesktopPhotoScan.read("this is not an image".encodeToByteArray(), layout)

        assertIs<DesktopPhotoScan.Outcome.Unreadable>(outcome)
    }

    /** Inserts a minimal EXIF block that carries only the orientation note, right after the JPEG's start marker. */
    private fun withExifOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
        val tiff = byteArrayOf(
            'I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00,     // little-endian header, first directory at 8
            0x01, 0x00,                                                                     // one entry
            0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, orientation.toByte(), 0x00, 0x00, 0x00, // tag 0x0112, SHORT, count 1, value
            0x00, 0x00, 0x00, 0x00,                                                         // no next directory
        )
        val body = "Exif".encodeToByteArray() + byteArrayOf(0, 0) + tiff
        val length = body.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + body
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }
}
