package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.scan.SheetReader
import dev.jaysonguillen.opticbubbles.scan.SheetReading
import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.measureTime

class IosScanSpeedTest {
    /** One camera picture the size the phone delivers (1080 x 1920): how long does reading it take on Apple hardware? */
    @Test
    fun readingOneCameraFrameIsFastEnoughForLiveScanning() {
        for (spec in listOf(SheetSpec(20, 4), SheetSpec(150, 5))) {
            val layout = SheetLayout.build(spec)
            val page = layout.pages[0]
            val frame = SyntheticSheets.photograph(
                SyntheticSheets.render(layout, page, SyntheticSheets.randomMarks(page, spec.choices, 3)),
                SyntheticSheets.Shot(rotate = 4.0, tilt = 0.05, blur = 5, frameW = 1080, frameH = 1920),
            )
            SheetReader.read(frame, layout, page)   // warm up
            val times = (1..5).map { measureTime { check(SheetReader.read(frame, layout, page) is SheetReading.Success) }.inWholeMilliseconds }
            println("READ-SPEED ${spec.summary}: ${times.joinToString(" ")} ms (median ${times.sorted()[2]} ms)")
            assertTrue(times.sorted()[2] < 1500, "reading a frame took ${times.sorted()[2]} ms")
        }
    }
}
