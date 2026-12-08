package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.graphics.ImageBitmap
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** Platform hook that draws the sheet exactly as it will print, one image per page. Empty if it can't. */
fun interface SheetPreviewer {
    fun render(spec: SheetSpec, header: SheetHeader): List<ImageBitmap>
}
