package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.ui.ScanCapture

/** Reads a sheet from a picture file instead of a live camera: the shared reader, run once on one picture. */
object DesktopPhotoScan {
    sealed interface Outcome {
        class Read(val capture: ScanCapture) : Outcome

        /** The four corner squares couldn't be found: not a sheet, or part of it was cut off. */
        data object NoSheet : Outcome

        /** A sheet, but not the one the chosen key is for; [found] is what it says it is, when that could be read. */
        class WrongSheet(val found: SheetSpec?) : Outcome

        /** The file isn't a picture that could be opened. */
        data object Unreadable : Outcome
    }

    /** Blocking: call it off the UI thread. */
    fun read(bytes: ByteArray, layout: SheetLayout): Outcome {
        val gray = GrayPictures.fromEncoded(bytes) ?: return Outcome.Unreadable
        return when (val reading = SheetReader.read(gray, layout, layout.pages[0])) {
            is SheetReading.NotFound -> Outcome.NoSheet
            is SheetReading.WrongSheet -> Outcome.WrongSheet(reading.found)
            is SheetReading.Success -> {
                val flattened = reading.flattened
                val doubtful = reading.fills.indices.filter { AnswerReader.isDoubtful(reading.fills[it]) }
                val page = ScanImages.pageJpeg(ScanImages.page(flattened, layout), layout) { GrayPictures.jpeg(it, 85) } ?: return Outcome.Unreadable
                val nameLine = ScanImages.nameLine(flattened)?.let { GrayPictures.jpeg(it, 80) }
                Outcome.Read(ScanCapture(reading.answers, listOf(page), nameLine, doubtful, ScanSource.Upload))
            }
        }
    }
}
