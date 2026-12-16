package dev.jaysonguillen.opticbubbles.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.media.ExifInterface
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.math.max

/** Reads a sheet from a photo in the gallery instead of the live camera: the same reader, run once on one picture. */
object PhotoScan {
    sealed interface Outcome {
        class Read(val capture: ScanCapture) : Outcome

        /** The four corner squares couldn't be found: not a sheet, or part of it was cut off. */
        data object NoSheet : Outcome

        /** A sheet, but not the one the chosen key is for; [found] is what it says it is, when that could be read. */
        class WrongSheet(val found: SheetSpec?) : Outcome

        /** The picture couldn't be opened. */
        data object Unreadable : Outcome
    }

    /** Long side of the picture handed to the reader: plenty for the bubbles, small enough to stay quick. */
    private const val MAX_SIDE = 3000

    /** Blocking: call it off the main thread. */
    fun read(context: Context, uri: Uri, layout: SheetLayout): Outcome {
        val bitmap = decode(context, uri) ?: return Outcome.Unreadable
        if (!SheetScanner.ensureLoaded()) return Outcome.Unreadable
        val rgba = Mat()
        val gray = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            return when (val r = SheetScanner.scan(gray, layout, layout.pages[0])) {
                is SheetScanner.Result.NotFound -> Outcome.NoSheet
                is SheetScanner.Result.WrongSheet -> Outcome.WrongSheet(r.found)
                is SheetScanner.Result.Success -> try {
                    val doubtful = r.fills.indices.filter { AnswerReader.isDoubtful(r.fills[it]) }
                    Outcome.Read(ScanCapture(r.answers, listOf(SheetScanner.encodePage(r.flattened, layout)), SheetScanner.encodeNameLine(r.flattened), doubtful, ScanSource.Upload))
                } finally {
                    r.flattened.release()
                }
            }
        } finally {
            rgba.release(); gray.release(); bitmap.recycle()
        }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            // The decoder applies the photo's rotation itself.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val side = max(info.size.width, info.size.height)
                if (side > MAX_SIDE) decoder.setTargetSize(info.size.width * MAX_SIDE / side, info.size.height * MAX_SIDE / side)
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching null
            val turn = context.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            if (turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
        }
    }.getOrNull()
}
