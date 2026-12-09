package dev.jaysonguillen.opticbubbles

import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class AndroidSheetPreviewerTest {
    private val previewer = AndroidSheetPreviewer(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun luminance(c: Int) = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3

    @Test
    fun drawsTheRealSheetOnOnePage() {
        for (spec in listOf(SheetSpec(20, 4), SheetSpec(150, 5), SheetSpec(20, 3))) {
            val pages = previewer.render(spec, SheetHeader(), emptyMap())
            assertEquals("$spec should be one page", 1, pages.size)
            val bmp = pages[0].asAndroidBitmap()
            assertEquals(1500, bmp.width)
            assertEquals(1500 * 297f / 210f, bmp.height.toFloat(), 2f)

            val px = bmp.width / SheetLayout.PAGE_WIDTH
            fun at(xMm: Float, yMm: Float) = bmp.getPixel((xMm * px).roundToInt(), (yMm * px).roundToInt())
            val m = SheetLayout.build(spec).pages[0].markers
            for (marker in m.take(3)) assertTrue("solid corner marker should be dark", luminance(at(marker.centerX, marker.centerY)) < 40)
            val hollow = m[3]
            assertTrue("the hollow marker's middle should be paper", luminance(at(hollow.centerX, hollow.centerY)) > 215)
            assertTrue("the ring of it should be dark", luminance(at(hollow.x + 1.5f, hollow.centerY)) < 40)
            assertTrue("margins stay white", luminance(at(105f, 291f)) > 235)
        }
    }

    @Test
    fun rendersRepeatedlyWithoutLeavingFilesBehind() {
        repeat(3) { previewer.render(SheetSpec(40, 4), SheetHeader(), emptyMap()) }
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        assertTrue("temporary PDF should be cleaned up", !java.io.File(cache, "preview.pdf").exists())
    }
}
