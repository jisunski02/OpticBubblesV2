package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets.Shot
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScanImagesTest {
    @Test fun theStoredPageAndNameLineHaveTheRightSizes() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val page = layout.pages[0]
        val frame = SyntheticSheets.photograph(SyntheticSheets.render(layout, page, SyntheticSheets.randomMarks(page, 4, 3)), Shot(rotate = 12.0, tilt = 0.1, blur = 5))
        val r = SheetReader.read(frame, layout, page) as SheetReading.Success

        val stored = ScanImages.page(r.flattened, layout)
        assertEquals((210 * ScanImages.STORED_PX_PER_MM), stored.width)
        assertEquals((297 * ScanImages.STORED_PX_PER_MM), stored.height)
        val name = ScanImages.nameLine(r.flattened)!!
        assertEquals((SheetLayout.NAME_WIDTH * SheetReader.PX_PER_MM).roundToInt(), name.width)
        assertEquals((SheetLayout.NAME_HEIGHT * SheetReader.PX_PER_MM).roundToInt(), name.height)
        // Paper, evened out, is bright.
        assertTrue(name.pixels.count { (it.toInt() and 0xFF) > 200 } > name.pixels.size * 0.9)
    }

    @Test fun aPictureThatDoesNotReachTheNameLineGivesNothing() {
        assertEquals(null, ScanImages.nameLine(GrayImage(100, 100)))
    }
}
