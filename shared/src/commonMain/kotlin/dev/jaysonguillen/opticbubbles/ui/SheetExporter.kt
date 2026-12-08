package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** Platform hook that turns a [SheetSpec] into a printable/shareable PDF. */
fun interface SheetExporter {
    fun export(spec: SheetSpec, fileName: String, header: SheetHeader)
}
