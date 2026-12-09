@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.sheet.IosResultImage
import dev.jaysonguillen.opticbubbles.sheet.IosSheetRendering
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL

/** Creates the answer-sheet PDF and shares it, so it can be printed or sent. */
val IosSheetExporter = SheetExporter { spec, fileName, header ->
    val folder = NSTemporaryDirectory() + "sheets"
    NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
    val safe = fileName.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "answer-sheet" }
    val url = NSURL.fileURLWithPath("$folder/$safe.pdf")
    writeFile(IosSheetRendering.pdf(SheetLayout.build(spec), header).toByteArray(), url)
    presentShareSheet(listOf(url))
}

/** The sheet as it will print, one picture per page. */
val IosSheetPreviewer = SheetPreviewer { spec, header, shaded -> IosSheetRendering.previews(SheetLayout.build(spec), header, shaded = shaded) }

/** The green and red marks on a scanned sheet. */
val IosResultAnnotator = ResultAnnotator { key, answers, pages, doubtful -> IosResultImage.render(SheetLayout.build(key.spec), pages, key, answers, doubtful) }
